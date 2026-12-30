package io.github.andrealfabet.stored.ui.settings

import io.github.andrealfabet.stored.security.AttemptStatus
import io.github.andrealfabet.stored.security.UnlockResult
import io.github.andrealfabet.stored.ui.settings.ChangePinUiState.Message
import io.github.andrealfabet.stored.ui.settings.ChangePinUiState.Step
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

/** Task 13.2: the Ganti PIN steps (REQ-9.2, REQ-9.3) against a fake session on a virtual clock. */
@OptIn(ExperimentalCoroutinesApi::class)
class ChangePinViewModelTest {
    private val scheduler = TestCoroutineScheduler()
    private var stored = "482913"
    private var coolUntil = 0L
    private var failed = 0
    private val verified = mutableListOf<String>()
    private val changed = mutableListOf<Pair<String, String>>()
    private val handed = mutableListOf<CharArray>()

    @Before
    fun setUp() = Dispatchers.setMain(UnconfinedTestDispatcher(scheduler))

    @After
    fun tearDown() = Dispatchers.resetMain()

    private fun status(): AttemptStatus {
        val left = coolUntil - scheduler.currentTime
        return if (left > 0) AttemptStatus.Cooldown(left, failed) else AttemptStatus.Ready
    }

    /** Fake limiter rules: wrong PINs count, the third starts a 30 s cooldown, a right one resets. */
    private fun check(typed: String): UnlockResult {
        val cooling = status() as? AttemptStatus.Cooldown
        val result =
            when {
                cooling != null -> {
                    UnlockResult.Cooldown(cooling.remainingMillis, cooling.failedAttempts)
                }

                typed == stored -> {
                    failed = 0
                    UnlockResult.Success
                }

                ++failed >= 3 -> {
                    coolUntil = scheduler.currentTime + 30_000
                    UnlockResult.Cooldown(30_000, failed)
                }

                else -> {
                    UnlockResult.WrongPin(3 - failed)
                }
            }
        return result
    }

    private fun newVm() =
        ChangePinViewModel(
            pinLength = { stored.length },
            attemptStatus = ::status,
            verifyPin = { pin ->
                handed += pin
                String(pin).also { verified += it }.let(::check)
            },
            changePin = { old, new ->
                handed += old
                handed += new
                val result = check(String(old))
                if (result == UnlockResult.Success) {
                    changed += String(old) to String(new)
                    stored = String(new)
                }
                result
            },
            now = { scheduler.currentTime },
        )

    private fun ChangePinViewModel.type(digits: String) = digits.forEach(::onDigit)

    @Test
    fun fullFlowChangesThePin() {
        val vm = newVm()
        assertEquals(Step.OldPin, vm.state.value.step)
        assertEquals(6, vm.state.value.oldPinLength)
        vm.type("482913")
        assertEquals(listOf("482913"), verified)
        assertEquals(Step.NewPin, vm.state.value.step)
        vm.type("90817")
        assertFalse("REQ-1.3: Lanjut off below 6 digits", vm.state.value.canContinue)
        vm.type("263")
        vm.onContinue()
        assertEquals(Step.ConfirmNewPin, vm.state.value.step)
        vm.type("90817263")
        vm.onContinue()
        assertEquals(Step.Done, vm.state.value.step)
        assertEquals(listOf("482913" to "90817263"), changed)
        assertTrue("every PIN handed out is wiped", handed.all { pin -> pin.all { it == '\u0000' } })
    }

    @Test
    fun wrongOldPinIsCountedAndClears() {
        val vm = newVm()
        vm.type("000000")
        with(vm.state.value) {
            assertEquals(Step.OldPin, step)
            assertEquals(Message.WrongPin, message)
            assertEquals(2, attemptsLeftBeforeCooldown)
            assertEquals(1, rejections)
            assertEquals(0, digitCount)
        }
        vm.type("4")
        assertEquals(Message.None, vm.state.value.message)
    }

    @Test
    fun thirdWrongOldPinCoolsDownThenAllowsAgain() {
        val vm = newVm()
        repeat(3) { vm.type("000000") }
        with(vm.state.value) {
            assertEquals(Message.Cooldown, message)
            assertEquals(3, failedAttempts)
            assertFalse(keypadEnabled)
        }
        vm.type("482913")
        assertEquals("digits off during the cooldown", 3, verified.size)
        scheduler.advanceTimeBy(30_000)
        scheduler.runCurrent()
        assertTrue(vm.state.value.keypadEnabled)
        vm.type("482913")
        assertEquals(Step.NewPin, vm.state.value.step)
    }

    @Test
    fun mismatchGoesBackToNewPin() {
        val vm = newVm()
        vm.type("482913")
        vm.type("90817263")
        vm.onContinue()
        vm.type("90817264")
        vm.onContinue()
        assertEquals(Step.NewPin, vm.state.value.step)
        assertEquals(Message.Mismatch, vm.state.value.message)
        assertTrue(changed.isEmpty())
    }

    @Test
    fun cooldownRunningOnOpenIsShown() {
        coolUntil = 60_000
        failed = 4
        val vm = newVm()
        assertEquals(Message.Cooldown, vm.state.value.message)
        assertEquals(4, vm.state.value.failedAttempts)
        assertFalse(vm.state.value.keypadEnabled)
    }

    @Test
    fun unreadableKeysAreReported() {
        val vm =
            ChangePinViewModel(
                pinLength = { null },
                attemptStatus = { AttemptStatus.Ready },
                verifyPin = { UnlockResult.Success },
                changePin = { _, _ -> UnlockResult.Success },
                now = { 0 },
            )
        assertEquals(Step.Unavailable, vm.state.value.step)
        assertFalse(vm.state.value.keypadEnabled)
    }
}
