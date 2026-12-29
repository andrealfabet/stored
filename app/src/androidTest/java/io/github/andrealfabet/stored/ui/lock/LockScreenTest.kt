package io.github.andrealfabet.stored.ui.lock

import androidx.compose.runtime.getValue
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.fragment.app.FragmentActivity
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.test.ext.junit.runners.AndroidJUnit4
import io.github.andrealfabet.stored.data.KeyBlobRead
import io.github.andrealfabet.stored.security.AttemptStatus
import io.github.andrealfabet.stored.security.FakeBiometricGate
import io.github.andrealfabet.stored.security.SessionState
import io.github.andrealfabet.stored.security.TestVault
import io.github.andrealfabet.stored.security.UnlockResult
import io.github.andrealfabet.stored.ui.a11y.storedAndroidComposeRule
import io.github.andrealfabet.stored.ui.designsystem.StoredTheme
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith

/**
 * Tasks 12.2 and 12.3: ui-03 with a fake session (REQ-3.1 to REQ-3.4, REQ-3.12), and ui-04 over a real
 * SessionManager and AttemptLimiter with a fake clock (REQ-3.6, REQ-3.7). Task 12.4: fingerprint unlock with a
 * fake BiometricGate and the fake Keystore's invalidation (REQ-4.1 to REQ-4.6).
 */
@RunWith(AndroidJUnit4::class)
class LockScreenTest {
    @get:Rule(order = 0)
    val tmp = TemporaryFolder()

    @get:Rule(order = 1)
    val compose = storedAndroidComposeRule<FragmentActivity>()

    private val gate = FakeBiometricGate()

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
                attemptStatus = { AttemptStatus.Ready },
                now = { 0L },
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
        compose.setContent { StoredTheme { LockFlow(vault.session, gate, vault.clock::elapsedRealtime) } }
        type("48291375")
        compose.waitUntil(5_000) { vault.session.state.value == SessionState.Unlocked }
    }

    @Test
    fun thirdWrongPinShowsCountdownUntilTheLimiterAllows() {
        val vault = TestVault(tmp.newFolder("vault"))
        runBlocking {
            vault.session.start()
            vault.session.createVault("482913".toCharArray())
        }
        vault.session.lock()
        compose.setContent { StoredTheme { LockFlow(vault.session, gate, vault.clock::elapsedRealtime) } }
        repeat(3) { type("000000") }
        compose.waitUntil(5_000) {
            compose.onAllNodesWithText("PIN salah 3 kali. Coba lagi dalam 0:30").fetchSemanticsNodes().isNotEmpty()
        }
        compose.onNodeWithTag("pin_key_1").assertIsNotEnabled()
        compose.onNodeWithText("Masukkan PIN").assertDoesNotExist()

        vault.clock.advance(10_000)
        compose.waitUntil(5_000) {
            compose.onAllNodesWithText("PIN salah 3 kali. Coba lagi dalam 0:20").fetchSemanticsNodes().isNotEmpty()
        }

        vault.clock.advance(20_000)
        compose.waitUntil(5_000) {
            compose.onAllNodesWithTag("lock_cooldown").fetchSemanticsNodes().isEmpty()
        }
        compose.onNodeWithTag("pin_key_1").assertIsEnabled()
        type("482913")
        compose.waitUntil(5_000) { vault.session.state.value == SessionState.Unlocked }
    }

    @Test
    fun cooldownSurvivesReopeningTheScreen() {
        val vault = TestVault(tmp.newFolder("vault"))
        runBlocking {
            vault.session.start()
            vault.session.createVault("482913".toCharArray())
            vault.session.lock()
            repeat(3) { vault.session.unlockWithPin("000000".toCharArray()) }
        }
        compose.setContent { StoredTheme { LockFlow(vault.session, gate, vault.clock::elapsedRealtime) } }
        compose.waitUntil(5_000) {
            compose.onAllNodesWithText("PIN salah 3 kali. Coba lagi dalam 0:30").fetchSemanticsNodes().isNotEmpty()
        }
        compose.onNodeWithTag("pin_key_1").assertIsNotEnabled()
    }

    /** A locked vault with fingerprint unlock on, as onboarding leaves it after "Aktifkan sidik jari". */
    private fun lockedVaultWithFingerprint(): TestVault {
        val vault = TestVault(tmp.newFolder("vault"))
        runBlocking {
            vault.session.start()
            vault.session.createVault("482913".toCharArray())
            vault.session.enableBiometric(vault.session.biometricEnrollCipher())
        }
        vault.session.lock()
        return vault
    }

    private fun showLockFlow(vault: TestVault) =
        compose.setContent { StoredTheme { LockFlow(vault.session, gate, vault.clock::elapsedRealtime) } }

    @Test
    fun fingerprintPromptOpensOnceAndUnlocks() {
        val vault = lockedVaultWithFingerprint()
        showLockFlow(vault)
        compose.waitUntil(5_000) { vault.session.state.value == SessionState.Unlocked }
        assertEquals("REQ-4.1: one automatic prompt", 1, gate.prompts)
    }

    @Test
    fun cancelledPromptLeavesPinReadyAndKeyPromptsAgain() {
        val vault = lockedVaultWithFingerprint()
        gate.next = FakeBiometricGate.Outcome.Cancelled
        showLockFlow(vault)
        compose.waitUntil(5_000) { gate.prompts == 1 }
        compose.onNodeWithText("Masukkan PIN atau gunakan sidik jari").assertExists()
        compose.onNodeWithTag("pin_key_1").assertIsEnabled()
        assertEquals(SessionState.Locked, vault.session.state.value)

        gate.next = FakeBiometricGate.Outcome.Success
        compose.onNodeWithTag("pin_key_biometric").performClick()
        compose.waitUntil(5_000) { vault.session.state.value == SessionState.Unlocked }
        assertEquals("REQ-4.2", 2, gate.prompts)
    }

    @Test
    fun newEnrollmentTurnsFingerprintOffAndPinStillWorks() {
        val vault = lockedVaultWithFingerprint()
        vault.keystore.invalidateBioKey()
        showLockFlow(vault)
        compose.waitUntil(5_000) {
            compose
                .onAllNodesWithText("Sidik jari di perangkat berubah. Masukkan PIN, lalu aktifkan lagi di Pengaturan.")
                .fetchSemanticsNodes()
                .isNotEmpty()
        }
        assertEquals(0, gate.prompts)
        compose.onNodeWithTag("pin_key_biometric").assertDoesNotExist()
        assertEquals(false, runBlocking { vault.prefs.current() }.biometricEnabled)
        assertEquals(null, (vault.blobs.read() as KeyBlobRead.Present).blob.bio)
        type("482913")
        compose.waitUntil(5_000) { vault.session.state.value == SessionState.Unlocked }
    }

    @Test
    fun fingerprintWorksDuringCooldown() {
        val vault = lockedVaultWithFingerprint()
        gate.next = FakeBiometricGate.Outcome.Cancelled
        runBlocking { repeat(3) { vault.session.unlockWithPin("000000".toCharArray()) } }
        showLockFlow(vault)
        compose.waitUntil(5_000) { compose.onAllNodesWithTag("lock_cooldown").fetchSemanticsNodes().isNotEmpty() }
        compose.onNodeWithTag("pin_key_1").assertIsNotEnabled()
        compose.onNodeWithTag("pin_key_biometric").assertIsEnabled()

        gate.next = FakeBiometricGate.Outcome.Success
        compose.onNodeWithTag("pin_key_biometric").performClick()
        compose.waitUntil(5_000) { vault.session.state.value == SessionState.Unlocked }
        val failed = runBlocking { vault.prefs.current() }.failedAttempts
        assertEquals("REQ-3.9: a fingerprint unlock resets the count", 0, failed)
    }

    @Test
    fun failedPromptShowsMessageAndIsNotAWrongPin() {
        val vault = lockedVaultWithFingerprint()
        gate.next = FakeBiometricGate.Outcome.Failed
        showLockFlow(vault)
        compose.waitUntil(5_000) {
            compose
                .onAllNodesWithText("Sidik jari tidak bisa dipakai saat ini. Masukkan PIN.")
                .fetchSemanticsNodes()
                .isNotEmpty()
        }
        assertEquals("REQ-3.11", 0, runBlocking { vault.prefs.current() }.failedAttempts)
    }
}
