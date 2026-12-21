package io.github.andrealfabet.stored.ui.lock

import androidx.compose.runtime.getValue
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.test.ext.junit.runners.AndroidJUnit4
import io.github.andrealfabet.stored.security.SessionState
import io.github.andrealfabet.stored.security.TestVault
import io.github.andrealfabet.stored.security.UnlockResult
import io.github.andrealfabet.stored.ui.designsystem.StoredTheme
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith

/** Task 12.2: ui-03 with a fake session (REQ-3.1 to REQ-3.4, REQ-3.12), plus one run over a real SessionManager. */
@RunWith(AndroidJUnit4::class)
class LockScreenTest {
    @get:Rule(order = 0)
    val tmp = TemporaryFolder()

    @get:Rule(order = 1)
    val compose = createComposeRule()

    private val tried = mutableListOf<String>()

    private fun setScreen(
        length: Int? = 6,
        answer: suspend () -> UnlockResult = { UnlockResult.Success },
    ) {
        val vm =
            LockViewModel(
                pinLength = { length },
                unlock = { pin ->
                    tried += String(pin)
                    answer()
                },
            )
        compose.setContent {
            val state by vm.state.collectAsStateWithLifecycle()
            StoredTheme { LockScreen(state, vm::onDigit, vm::onDelete) }
        }
    }

    private fun type(digits: String) = digits.forEach { compose.onNodeWithTag("pin_key_$it").performClick() }

    private fun dotsSay(text: String) =
        compose
            .onNodeWithTag("pin_dots")
            .assert(SemanticsMatcher.expectValue(SemanticsProperties.ContentDescription, listOf(text)))

    @Test
    fun showsTitleAndEmptyDots() {
        setScreen()
        compose.onNodeWithText("Stored terkunci").assertExists()
        compose.onNodeWithText("Masukkan PIN").assertExists()
        dotsSay("Belum ada digit")
        type("482")
        dotsSay("3 digit dimasukkan")
    }

    @Test
    fun lastDigitSubmitsWithoutAButton() {
        setScreen(length = 8)
        type("4829137")
        compose.runOnIdle { assertEquals(emptyList<String>(), tried) }
        type("5")
        compose.runOnIdle { assertEquals(listOf("48291375"), tried) }
    }

    @Test
    fun verifyingShowsStatusAndIgnoresKeys() {
        val finish = CompletableDeferred<UnlockResult>()
        setScreen(answer = { finish.await() })
        type("482913")
        compose.onNodeWithText("Memeriksa PIN…").assertExists()
        compose.onNodeWithTag("pin_key_1").assertIsNotEnabled()
        finish.complete(UnlockResult.Success)
    }

    @Test
    fun wrongPinShowsMessageAndClearsDots() {
        setScreen(answer = { UnlockResult.WrongPin(attemptsLeftBeforeCooldown = 2) })
        type("111111")
        compose.onNodeWithText("PIN salah. 2 percobaan lagi sebelum jeda.").assertExists()
        dotsSay("Belum ada digit")
    }

    @Test
    fun unreadableKeysShowMessage() {
        setScreen(length = null)
        compose.onNodeWithText("Vault tidak bisa dibuka di perangkat ini.").assertExists()
        compose.onNodeWithTag("pin_key_1").assertIsNotEnabled()
    }

    @Test
    fun correctPinUnlocksRealSession() {
        val vault = TestVault(tmp.newFolder("vault"))
        runBlocking {
            vault.session.start()
            vault.session.createVault("48291375".toCharArray())
        }
        vault.session.lock()
        compose.setContent { StoredTheme { LockFlow(vault.session) } }
        type("48291375")
        compose.waitUntil(5_000) { vault.session.state.value == SessionState.Unlocked }
    }
}
