package io.github.andrealfabet.stored.ui.onboarding

import io.github.andrealfabet.stored.ui.onboarding.CreatePinUiState.Step
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import java.io.IOException

@OptIn(ExperimentalCoroutinesApi::class)
class CreatePinViewModelTest {
    private var received: CharArray? = null
    private var receivedCopy: CharArray? = null
    private var created = 0
    private var gate: CompletableDeferred<Unit>? = null
    private var failWith: Exception? = null

    private val vm =
        CreatePinViewModel(
            createVault = { pin ->
                received = pin
                receivedCopy = pin.copyOf()
                gate?.await()
                failWith?.let { throw it }
            },
            onCreated = { created++ },
        )

    @Before
    fun setUp() = Dispatchers.setMain(UnconfinedTestDispatcher())

    @After
    fun tearDown() = Dispatchers.resetMain()

    private fun type(digits: String) = digits.forEach(vm::onDigit)

    @Test
    fun continueIsOffBelowSixDigits() {
        type("48291")
        assertFalse(vm.state.value.canContinue)
        vm.onContinue()
        assertEquals(Step.Create, vm.state.value.step)
        type("3")
        assertTrue(vm.state.value.canContinue)
    }

    @Test
    fun atMostSixteenDigits() {
        type("12345678901234567")
        assertEquals(16, vm.state.value.digitCount)
        assertTrue(vm.state.value.atMaxLength)
    }

    @Test
    fun continueAsksForTheSamePinAgain() {
        type("482913")
        vm.onContinue()
        assertEquals(Step.Confirm, vm.state.value.step)
        assertEquals(0, vm.state.value.digitCount)
        assertFalse(vm.state.value.canContinue)
    }

    @Test
    fun mismatchClearsAndGoesBackToStepOne() {
        type("482913")
        vm.onContinue()
        type("482914")
        vm.onContinue()
        val s = vm.state.value
        assertEquals(Step.Create, s.step)
        assertTrue(s.mismatch)
        assertEquals(0, s.digitCount)
        assertNull(received)
        type("1")
        assertFalse(vm.state.value.mismatch)
    }

    @Test
    fun matchCreatesVaultWithThePinAndWipesIt() {
        type("4829137")
        vm.onContinue()
        type("4829137")
        vm.onContinue()
        assertArrayEquals("4829137".toCharArray(), receivedCopy)
        assertTrue("copy handed over is wiped afterwards", received!!.all { it == '\u0000' })
        assertEquals(1, created)
    }

    @Test
    fun keypadIsIgnoredWhileCreating() {
        gate = CompletableDeferred()
        type("482913")
        vm.onContinue()
        type("482913")
        vm.onContinue()
        assertEquals(Step.Creating, vm.state.value.step)
        assertFalse(vm.state.value.keypadEnabled)
        assertFalse(vm.state.value.canContinue)
        type("9")
        vm.onDelete()
        assertEquals(0, vm.state.value.digitCount)
        gate!!.complete(Unit)
        assertEquals(1, created)
    }

    @Test
    fun failedCreationStartsOver() {
        failWith = IOException("disk full")
        type("482913")
        vm.onContinue()
        type("482913")
        vm.onContinue()
        val s = vm.state.value
        assertEquals(Step.Create, s.step)
        assertTrue(s.failed)
        assertEquals(0, created)
    }
}
