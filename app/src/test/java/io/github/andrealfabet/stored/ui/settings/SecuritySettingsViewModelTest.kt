package io.github.andrealfabet.stored.ui.settings

import io.github.andrealfabet.stored.data.AutoLockTimeout
import io.github.andrealfabet.stored.data.InMemorySecurityPrefs
import io.github.andrealfabet.stored.data.SecuritySettings
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

/** Task 13.1: the Security section reads and writes SecurityPrefs (REQ-9.1, REQ-9.4, REQ-9.5). */
@OptIn(ExperimentalCoroutinesApi::class)
class SecuritySettingsViewModelTest {
    private val prefs = InMemorySecurityPrefs(SecuritySettings(autoLockTimeout = AutoLockTimeout.MINUTE_1))
    private var enrolls = 0
    private var disables = 0
    private var enrollGate: CompletableDeferred<Unit>? = null
    private var enrollFails = false

    @Before
    fun setUp() = Dispatchers.setMain(UnconfinedTestDispatcher())

    @After
    fun tearDown() = Dispatchers.resetMain()

    private fun current() = runBlocking { prefs.current() }

    private fun newVm(available: Boolean = true) =
        SecuritySettingsViewModel(
            settings = prefs.settings,
            update = { prefs.update(it) },
            biometricAvailable = available,
            enrollBiometric = {
                enrolls++
                enrollGate?.await()
                if (enrollFails) error("prompt failed")
                prefs.update { it.copy(biometricEnabled = true) }
            },
            disableBiometric = {
                disables++
                prefs.update { it.copy(biometricEnabled = false) }
            },
        )

    @Test
    fun showsStoredValues() {
        runBlocking { prefs.update { it.copy(biometricEnabled = true, wipeAfterTenEnabled = true) } }
        val s = newVm().state.value
        assertTrue(s.loaded)
        assertTrue(s.biometricEnabled)
        assertTrue(s.wipeAfterTenEnabled)
        assertEquals(AutoLockTimeout.MINUTE_1, s.autoLockTimeout)
    }

    @Test
    fun autoLockChoiceIsSavedAtOnce() {
        val vm = newVm()
        vm.onAutoLockClick()
        assertTrue(vm.state.value.autoLockSheetOpen)
        vm.onAutoLockChosen(AutoLockTimeout.IMMEDIATE)
        assertFalse(vm.state.value.autoLockSheetOpen)
        assertEquals(AutoLockTimeout.IMMEDIATE, current().autoLockTimeout)
        assertEquals(AutoLockTimeout.IMMEDIATE, vm.state.value.autoLockTimeout)
    }

    @Test
    fun fingerprintOnRunsEnrolmentAndOffDeletes() {
        val vm = newVm()
        vm.onBiometricChange(true)
        assertEquals(1, enrolls)
        assertTrue(vm.state.value.biometricEnabled)
        vm.onBiometricChange(false)
        assertEquals(1, disables)
        assertFalse(current().biometricEnabled)
    }

    @Test
    fun switchIsBusyWhileThePromptIsOpen() {
        enrollGate = CompletableDeferred()
        val vm = newVm()
        vm.onBiometricChange(true)
        assertTrue(vm.state.value.biometricBusy)
        assertFalse(vm.state.value.biometricSwitchEnabled)
        vm.onBiometricChange(true)
        assertEquals("no second prompt", 1, enrolls)
        enrollGate!!.complete(Unit)
        assertFalse(vm.state.value.biometricBusy)
    }

    @Test
    fun failedEnrolmentLeavesFingerprintOff() {
        enrollFails = true
        val vm = newVm()
        vm.onBiometricChange(true)
        assertFalse(vm.state.value.biometricEnabled)
        assertFalse(vm.state.value.biometricBusy)
    }

    @Test
    fun withoutFingerprintsTheSwitchOnlyTurnsOff() {
        val off = newVm(available = false)
        off.onBiometricChange(true)
        assertEquals(0, enrolls)
        assertFalse(off.state.value.biometricSwitchEnabled)

        runBlocking { prefs.update { it.copy(biometricEnabled = true) } }
        val on = newVm(available = false)
        assertTrue(on.state.value.biometricSwitchEnabled)
        on.onBiometricChange(false)
        assertEquals(1, disables)
    }

    @Test
    fun wipeOptionOnWaitsForConfirmationOffSavesAtOnce() {
        val vm = newVm()
        vm.onWipeAfterTenChange(true)
        assertTrue(vm.state.value.wipeConfirmationPending)
        assertFalse("REQ-9.5: not saved before confirmation", current().wipeAfterTenEnabled)

        runBlocking { prefs.update { it.copy(wipeAfterTenEnabled = true) } }
        vm.onWipeAfterTenChange(false)
        assertFalse(current().wipeAfterTenEnabled)
    }

    // Task 13.3: the wipe option is saved only after confirmation (REQ-9.5).

    @Test
    fun confirmSavesTheWipeOption() {
        val vm = newVm()
        vm.onWipeAfterTenChange(true)
        vm.onWipeAfterTenConfirm()
        assertFalse(vm.state.value.wipeConfirmationPending)
        assertTrue(current().wipeAfterTenEnabled)
        assertTrue(vm.state.value.wipeAfterTenEnabled)
    }

    @Test
    fun cancelLeavesTheWipeOptionOff() {
        val vm = newVm()
        vm.onWipeAfterTenChange(true)
        vm.onWipeAfterTenCancel()
        assertFalse(vm.state.value.wipeConfirmationPending)
        assertFalse(current().wipeAfterTenEnabled)
        vm.onWipeAfterTenConfirm()
        assertFalse("confirm without a pending dialog does nothing", current().wipeAfterTenEnabled)
    }
}
