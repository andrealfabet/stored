package io.github.andrealfabet.stored.ui.lock

import io.github.andrealfabet.stored.crypto.BiometricKeyInvalidatedException
import io.github.andrealfabet.stored.security.AttemptStatus
import io.github.andrealfabet.stored.security.BiometricResult
import io.github.andrealfabet.stored.security.UnlockResult
import io.github.andrealfabet.stored.ui.lock.LockUiState.Status
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.TestCoroutineScheduler
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import javax.crypto.Cipher

/**
 * Tasks 12.2 and 12.3: the lock screen's logic (REQ-3.2 to REQ-3.4, REQ-3.6, REQ-3.7, REQ-3.12) against a fake
 * session whose limiter runs on the test scheduler's virtual clock.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class LockViewModelTest {
    private var storedLength: Int? = 8
    private var result: UnlockResult = UnlockResult.Success
    private var failWith: Exception? = null
    private var gate: CompletableDeferred<Unit>? = null
    private val received = mutableListOf<CharArray>()
    private val receivedCopies = mutableListOf<String>()
    private val scheduler = TestCoroutineScheduler()

    /** Fake limiter: cooling until [coolUntil] on the virtual clock, after [failed] wrong PINs. */
    private var coolUntil = 0L
    private var failed = 0

    private fun status(): AttemptStatus {
        val left = coolUntil - scheduler.currentTime
        return if (left > 0) AttemptStatus.Cooldown(left, failed) else AttemptStatus.Ready
    }

    private fun coolFor(
        millis: Long,
        failedAttempts: Int,
    ) {
        coolUntil = scheduler.currentTime + millis
        failed = failedAttempts
    }

    private fun advance(millis: Long) {
        scheduler.advanceTimeBy(millis)
        scheduler.runCurrent()
    }

    @Before
    fun setUp() = Dispatchers.setMain(UnconfinedTestDispatcher(scheduler))

    @After
    fun tearDown() = Dispatchers.resetMain()

    private fun newVm() =
        LockViewModel(
            pinLength = { storedLength },
            unlock = { pin ->
                received += pin
                receivedCopies += String(pin)
                gate?.await()
                failWith?.let { throw it }
                result
            },
            attemptStatus = ::status,
            now = { scheduler.currentTime },
        )

    private fun LockViewModel.type(digits: String) = digits.forEach(::onDigit)

    @Test
    fun readsPinLengthForTheDots() {
        val vm = newVm()
        assertEquals(Status.Idle, vm.state.value.status)
        assertEquals(8, vm.state.value.pinLength)
        assertTrue(vm.state.value.keypadEnabled)
    }

    @Test
    fun unreadableKeyFileDisablesTheKeypad() {
        storedLength = null
        val vm = newVm()
        assertEquals(Status.Unavailable, vm.state.value.status)
        assertFalse(vm.state.value.keypadEnabled)
        vm.type("48291375")
        assertTrue(received.isEmpty())
    }

    @Test
    fun verifiesAutomaticallyOnTheLastDigit() {
        val vm = newVm()
        vm.type("4829137")
        assertTrue("no submit before the last digit", received.isEmpty())
        assertEquals(7, vm.state.value.digitCount)
        vm.type("5")
        assertEquals(listOf("48291375"), receivedCopies)
    }

    @Test
    fun deleteRemovesTheLastDigit() {
        val vm = newVm()
        vm.type("4829")
        vm.onDelete()
        assertEquals(3, vm.state.value.digitCount)
        vm.type("91375")
        assertEquals(listOf("48291375"), receivedCopies)
    }

    @Test
    fun keypadIsIgnoredWhileVerifying() {
        gate = CompletableDeferred()
        val vm = newVm()
        vm.type("48291375")
        assertEquals(Status.Verifying, vm.state.value.status)
        assertFalse(vm.state.value.keypadEnabled)
        vm.type("1234")
        vm.onDelete()
        assertEquals(1, received.size)
        gate!!.complete(Unit)
    }

    @Test
    fun pinCopyIsWipedAfterTheTry() {
        val vm = newVm()
        vm.type("48291375")
        assertTrue(received.single().all { it == '\u0000' })
        assertEquals(0, vm.state.value.digitCount)
    }

    @Test
    fun wrongPinClearsDotsAndSignalsOnce() {
        result = UnlockResult.WrongPin(attemptsLeftBeforeCooldown = 2)
        val vm = newVm()
        vm.type("11111111")
        with(vm.state.value) {
            assertEquals(Status.WrongPin, status)
            assertEquals(0, digitCount)
            assertEquals(2, attemptsLeftBeforeCooldown)
            assertEquals(1, rejections)
        }
        vm.type("2")
        assertEquals("message clears on the next digit", Status.Idle, vm.state.value.status)
        vm.type("2222222")
        assertEquals(2, vm.state.value.rejections)
    }

    @Test
    fun thirdWrongPinStartsCountdownAndKeypadComesBack() {
        val vm = newVm()
        coolFor(30_000, 3)
        result = UnlockResult.Cooldown(remainingMillis = 30_000, failedAttempts = 3)
        vm.type("11111111")
        with(vm.state.value) {
            assertEquals(Status.Cooldown, status)
            assertEquals(30_000, cooldownRemainingMillis)
            assertEquals(3, failedAttempts)
            assertEquals(1, rejections)
            assertFalse(keypadEnabled)
        }
        advance(10_000)
        assertEquals(20_000, vm.state.value.cooldownRemainingMillis)
        advance(20_000)
        assertEquals(Status.Idle, vm.state.value.status)
        assertTrue(vm.state.value.keypadEnabled)
    }

    @Test
    fun cooldownRunningOnOpenIsShownAndDigitsAreIgnored() {
        coolFor(60_000, 4)
        val vm = newVm()
        assertEquals(Status.Cooldown, vm.state.value.status)
        assertEquals(4, vm.state.value.failedAttempts)
        assertEquals(60_000, vm.state.value.cooldownRemainingMillis)
        vm.type("48291375")
        vm.onDelete()
        assertTrue("REQ-3.7: digits are off", received.isEmpty())
        assertEquals(0, vm.state.value.digitCount)
        advance(60_000)
        vm.type("48291375")
        assertEquals(listOf("48291375"), receivedCopies)
    }

    @Test
    fun limiterDecidesWhenTheCooldownEnds() {
        coolFor(30_000, 3)
        val vm = newVm()
        // The limiter now says longer (as after a reboot): the screen keeps counting instead of unlocking keys.
        coolFor(90_000, 3)
        advance(30_000)
        assertEquals(Status.Cooldown, vm.state.value.status)
        assertEquals(60_000, vm.state.value.cooldownRemainingMillis)
        advance(60_000)
        assertEquals(Status.Idle, vm.state.value.status)
    }

    @Test
    fun unavailableResultAndErrorsAreNotWrongPins() {
        result = UnlockResult.Unavailable
        val vm = newVm()
        vm.type("48291375")
        assertEquals(Status.Unavailable, vm.state.value.status)
        assertEquals(0, vm.state.value.rejections)

        failWith = IllegalStateException("boom")
        val other = newVm()
        other.type("48291375")
        assertEquals(Status.Unavailable, other.state.value.status)
        assertEquals(0, other.state.value.rejections)
    }

    @Test
    fun successLeavesTheScreenIdle() {
        val vm = newVm()
        vm.type("48291375")
        assertEquals(Status.Idle, vm.state.value.status)
        assertEquals(0, vm.state.value.rejections)
    }

    @Test
    fun countdownTextRoundsUp() {
        assertEquals("0:30", formatMinutesSeconds(30_000))
        assertEquals("0:01", formatMinutesSeconds(1))
        assertEquals("2:00", formatMinutesSeconds(120_000))
        assertEquals("1:01", formatMinutesSeconds(60_500))
    }

    @Test
    fun digitsAreNeverInUiState() {
        val vm = newVm()
        vm.type("4829")
        val text = vm.state.value.toString()
        assertFalse(text.contains("4829"))
    }

    // Task 12.4: fingerprint (REQ-4.1 to REQ-4.5), through a fake prompt.

    private val bioCipher: Cipher = Cipher.getInstance("AES/GCM/NoPadding")
    private var bioOn = true
    private var bioInvalidated = false
    private var bioOutcome: BiometricResult = BiometricResult.Success(bioCipher)
    private var bioUnlockResult: UnlockResult = UnlockResult.Success
    private var prompts = 0
    private var bioUnlocks = 0
    private var disabled = 0

    private fun newBioVm() =
        LockViewModel(
            pinLength = { storedLength },
            unlock = { result },
            attemptStatus = ::status,
            now = { scheduler.currentTime },
            biometrics =
                LockBiometrics(
                    unlockCipher = {
                        if (bioInvalidated) throw BiometricKeyInvalidatedException()
                        bioCipher.takeIf { bioOn }
                    },
                    authenticate = {
                        prompts++
                        bioOutcome
                    },
                    unlock = {
                        bioUnlocks++
                        bioUnlockResult
                    },
                    disable = {
                        disabled++
                        bioOn = false
                    },
                ),
        )

    @Test
    fun promptOpensOnceAfterTheFirstResume() {
        val vm = newBioVm()
        assertTrue(vm.state.value.biometricEnabled)
        assertEquals("not before the screen is resumed", 0, prompts)
        vm.onResumed()
        vm.onResumed()
        assertEquals(1, prompts)
        assertEquals(1, bioUnlocks)
    }

    @Test
    fun cancelKeepsPinReadyAndTheKeyPromptsAgain() {
        bioOutcome = BiometricResult.Cancelled
        val vm = newBioVm()
        vm.onResumed()
        assertEquals(Status.Idle, vm.state.value.status)
        assertTrue(vm.state.value.keypadEnabled)
        assertEquals(LockUiState.Notice.None, vm.state.value.notice)
        vm.onBiometric()
        assertEquals(2, prompts)
        assertEquals(0, bioUnlocks)
    }

    @Test
    fun invalidatedKeyTurnsFingerprintOff() {
        bioInvalidated = true
        val vm = newBioVm()
        vm.onResumed()
        assertEquals(0, prompts)
        assertEquals(1, disabled)
        assertFalse(vm.state.value.biometricEnabled)
        assertEquals(LockUiState.Notice.BiometricChanged, vm.state.value.notice)
        vm.onBiometric()
        assertEquals(0, prompts)
        vm.type("4")
        assertEquals("message clears on the next digit", LockUiState.Notice.None, vm.state.value.notice)
    }

    @Test
    fun failedPromptOrBoxShowsMessageWithoutCounting() {
        bioOutcome = BiometricResult.Failed(7)
        val vm = newBioVm()
        vm.onResumed()
        assertEquals(LockUiState.Notice.BiometricFailed, vm.state.value.notice)
        assertEquals(0, vm.state.value.rejections)

        bioOutcome = BiometricResult.Success(bioCipher)
        bioUnlockResult = UnlockResult.Unavailable
        val other = newBioVm()
        other.onResumed()
        assertEquals(LockUiState.Notice.BiometricFailed, other.state.value.notice)
        assertEquals(0, other.state.value.rejections)
    }

    @Test
    fun fingerprintKeyWorksDuringCooldown() {
        coolFor(30_000, 3)
        bioOutcome = BiometricResult.Cancelled
        val vm = newBioVm()
        vm.onResumed()
        assertEquals(Status.Cooldown, vm.state.value.status)
        bioOutcome = BiometricResult.Success(bioCipher)
        vm.onBiometric()
        assertEquals(2, prompts)
        assertEquals(1, bioUnlocks)
    }

    @Test
    fun fingerprintOffMeansNoKeyAndNoPrompt() {
        bioOn = false
        val vm = newBioVm()
        vm.onResumed()
        vm.onBiometric()
        assertFalse(vm.state.value.biometricEnabled)
        assertEquals(0, prompts)
    }
}
