package io.github.andrealfabet.stored.ui.vault

import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.compose.material3.Text
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.isDialog
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.LifecycleRegistry
import androidx.test.ext.junit.runners.AndroidJUnit4
import io.github.andrealfabet.stored.security.SessionState
import io.github.andrealfabet.stored.ui.StoredRoot
import io.github.andrealfabet.stored.ui.a11y.storedAndroidComposeRule
import io.github.andrealfabet.stored.ui.designsystem.StoredTheme
import io.github.andrealfabet.stored.ui.secureDialogWindows
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/** Task 21.4: the "Lihat password" popup (REQ-15.2 to REQ-15.9, REQ-NF.9). */
@RunWith(AndroidJUnit4::class)
class RevealPasswordDialogTest {
    @get:Rule
    val compose = storedAndroidComposeRule<ComponentActivity>()

    private val row =
        EntryListRow("1", "GitHub", "dev.budi · github.com", username = "dev.budi", initial = "G", tint = 2)

    /** Every array handed to the popup, to check it was wiped. */
    private val handedOut = mutableListOf<CharArray>()
    private var open by mutableStateOf(true)
    private var copies = 0

    private val appLifecycle =
        object : LifecycleOwner {
            val registry = LifecycleRegistry.createUnsafe(this)
            override val lifecycle: Lifecycle get() = registry
        }

    private fun read(): CharArray = PASSWORD.toCharArray().also { handedOut += it }

    private fun show() {
        compose.runOnUiThread { appLifecycle.registry.currentState = Lifecycle.State.RESUMED }
        compose.setContent {
            StoredTheme {
                if (open) {
                    RevealPasswordDialog(
                        row,
                        read = ::read,
                        onCopy = { copies++ },
                        onClose = { open = false },
                        appLifecycle = appLifecycle.registry,
                    )
                }
            }
        }
        compose.onNodeWithTag(REVEAL_TAG).assertExists()
    }

    private fun wiped() = handedOut.isNotEmpty() && handedOut.all { chars -> chars.all { it == '\u0000' } }

    private fun keepsScreenOn(): Boolean {
        var on = false
        compose.runOnUiThread {
            on = compose.activity.window.attributes.flags and WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON != 0
        }
        return on
    }

    @Test
    fun showsTitleLengthGroupsAndLegend() {
        show()
        compose.onNodeWithText("GitHub").assertExists()
        compose.onNodeWithText("dev.budi · 12 karakter").assertExists()
        listOf("1–4", "5–8", "9–12").forEach { compose.onNodeWithText(it).assertExists() }
        listOf("Huruf besar", "huruf kecil", "Angka", "Simbol").forEach { compose.onNodeWithText(it).assertExists() }
        compose.onNodeWithText("Tertutup otomatis dalam 1:00 · layar tetap menyala").assertExists()
        compose.onNodeWithContentDescription("Password").assertExists()
    }

    @Test
    fun withoutUsernameShowsOnlyTheLength() {
        open = true
        compose.setContent {
            StoredTheme {
                RevealPasswordDialog(row.copy(username = null), read = ::read, onCopy = {}, onClose = {})
            }
        }
        compose.onNodeWithText("12 karakter").assertExists()
    }

    @Test
    fun opensInASecureWindowWithoutLiveRegions() {
        show()
        assertEquals(1, secureDialogWindows(filteringTouches = false))
        compose
            .onAllNodes(SemanticsMatcher.keyIsDefined(SemanticsProperties.LiveRegion), useUnmergedTree = true)
            .assertCountEquals(0)
        compose.onNode(isDialog()).assertExists()
    }

    @Test
    fun copyAndCloseButtons() {
        show()
        compose.onNodeWithText("Salin").performClick()
        compose.runOnIdle { assertEquals(1, copies) }
        compose.onNodeWithText("Tutup").performClick()
        compose.onNodeWithTag(REVEAL_TAG).assertDoesNotExist()
        assertTrue(wiped())
    }

    @Test
    fun closesAfter60SecondsWithAVisibleCountdown() {
        show()
        compose.mainClock.autoAdvance = false
        compose.mainClock.advanceTimeBy(6_000)
        compose.onNodeWithText("Tertutup otomatis dalam 0:54 · layar tetap menyala").assertExists()
        compose.mainClock.advanceTimeBy(53_000)
        compose.onNodeWithTag(REVEAL_TAG).assertExists()

        compose.mainClock.advanceTimeBy(1_100)
        compose.mainClock.autoAdvance = true
        compose.onNodeWithTag(REVEAL_TAG).assertDoesNotExist()
        assertTrue(wiped())
    }

    @Test
    fun closesWhenTheAppGoesToTheBackground() {
        show()
        compose.runOnUiThread { appLifecycle.registry.handleLifecycleEvent(Lifecycle.Event.ON_STOP) }
        compose.onNodeWithTag(REVEAL_TAG).assertDoesNotExist()
        assertTrue(wiped())
    }

    @Test
    fun keepsTheScreenOnOnlyWhileOpen() {
        show()
        assertTrue(keepsScreenOn())
        compose.onNodeWithText("Tutup").performClick()
        compose.waitForIdle()
        assertFalse(keepsScreenOn())
    }

    @Test
    fun lockClosesAndWipes() {
        var session by mutableStateOf<SessionState>(SessionState.Unlocked)
        compose.setContent {
            StoredTheme {
                StoredRoot(
                    state = session,
                    onboarding = {},
                    locked = { Text("Stored terkunci") },
                    unlocked = { RevealPasswordDialog(row, read = ::read, onCopy = {}, onClose = {}) },
                )
            }
        }
        compose.onNodeWithTag(REVEAL_TAG).assertExists()
        assertFalse(wiped())

        session = SessionState.Locked
        compose.onNodeWithText("Stored terkunci").assertExists()
        compose.onNodeWithTag(REVEAL_TAG).assertDoesNotExist()
        assertTrue(wiped())
        assertFalse(keepsScreenOn())
    }

    private companion object {
        const val PASSWORD = "k7#Qm2vX!pL9"
    }
}
