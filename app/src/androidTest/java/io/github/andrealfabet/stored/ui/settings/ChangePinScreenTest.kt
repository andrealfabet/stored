package io.github.andrealfabet.stored.ui.settings

import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.ext.junit.runners.AndroidJUnit4
import io.github.andrealfabet.stored.data.KeyBlobRead
import io.github.andrealfabet.stored.security.SessionState
import io.github.andrealfabet.stored.security.TestVault
import io.github.andrealfabet.stored.security.UnlockResult
import io.github.andrealfabet.stored.ui.a11y.storedComposeRule
import io.github.andrealfabet.stored.ui.designsystem.StoredTheme
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith

/** Task 13.2: Ganti PIN over a real SessionManager with the fake Keystore (REQ-9.2, REQ-9.3). */
@RunWith(AndroidJUnit4::class)
class ChangePinScreenTest {
    @get:Rule(order = 0)
    val tmp = TemporaryFolder()

    @get:Rule(order = 1)
    val compose = storedComposeRule()

    private lateinit var vault: TestVault
    private var finished = 0

    private fun show() {
        vault = TestVault(tmp.newFolder("vault"))
        runBlocking {
            vault.session.start()
            vault.session.createVault("482913".toCharArray())
        }
        compose.setContent {
            StoredTheme {
                ChangePinRoute(
                    vault.session,
                    onBack = {},
                    onFinished = { finished++ },
                    now = vault.clock::elapsedRealtime,
                )
            }
        }
    }

    private fun type(digits: String) = digits.forEach { compose.onNodeWithTag("pin_key_$it").performClick() }

    private fun waitForText(text: String) =
        compose.waitUntil(5_000) {
            compose.onAllNodesWithText(text).fetchSemanticsNodes().isNotEmpty()
        }

    @Test
    fun changesThePinEndToEnd() {
        show()
        compose.onNodeWithText("PIN lama").assertExists()
        type("482913")
        waitForText("PIN baru")
        type("90817263")
        compose.onNodeWithText("Lanjut").performClick()
        compose.onNodeWithText("Ulangi PIN baru").assertExists()
        type("90817263")
        compose.onNodeWithText("Lanjut").performClick()
        compose.waitUntil(10_000) { finished == 1 }

        assertEquals(8, (vault.blobs.read() as KeyBlobRead.Present).blob.pin.length)
        vault.session.lock()
        assertTrue(runBlocking { vault.session.unlockWithPin("482913".toCharArray()) } is UnlockResult.WrongPin)
        assertEquals(UnlockResult.Success, runBlocking { vault.session.unlockWithPin("90817263".toCharArray()) })
        assertEquals(SessionState.Unlocked, vault.session.state.value)
    }

    @Test
    fun wrongOldPinCountsAndCoolsDown() {
        show()
        type("000000")
        waitForText("PIN salah. 2 percobaan lagi sebelum jeda.")
        assertEquals("REQ-9.3", 1, runBlocking { vault.prefs.current() }.failedAttempts)
        type("000000")
        type("000000")
        waitForText("PIN salah 3 kali. Coba lagi dalam 0:30")
        compose.onNodeWithTag("pin_key_1").assertIsNotEnabled()
    }

    @Test
    fun mismatchShowsMessage() {
        show()
        type("482913")
        waitForText("PIN baru")
        type("90817263")
        compose.onNodeWithText("Lanjut").performClick()
        type("11111111")
        compose.onNodeWithText("Lanjut").performClick()
        waitForText("PIN tidak sama, coba lagi")
        compose.onNodeWithText("PIN baru").assertExists()
    }
}
