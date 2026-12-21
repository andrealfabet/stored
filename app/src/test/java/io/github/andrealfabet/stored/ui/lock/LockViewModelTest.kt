package io.github.andrealfabet.stored.ui.lock

import io.github.andrealfabet.stored.security.UnlockResult
import io.github.andrealfabet.stored.ui.lock.LockUiState.Status
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

/** Task 12.2: the lock screen's logic (REQ-3.2 to REQ-3.4, REQ-3.12) against a fake session. */
@OptIn(ExperimentalCoroutinesApi::class)
class LockViewModelTest {
    private var storedLength: Int? = 8
    private var result: UnlockResult = UnlockResult.Success
    private var failWith: Exception? = null
    private var gate: CompletableDeferred<Unit>? = null
    private val received = mutableListOf<CharArray>()
    private val receivedCopies = mutableListOf<String>()

    @Before
    fun setUp() = Dispatchers.setMain(UnconfinedTestDispatcher())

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
    fun cooldownIsReported() {
        result = UnlockResult.Cooldown(remainingMillis = 30_000)
        val vm = newVm()
        vm.type("11111111")
        assertEquals(Status.Cooldown, vm.state.value.status)
        assertEquals(30_000, vm.state.value.cooldownRemainingMillis)
        assertEquals(1, vm.state.value.rejections)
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
}
