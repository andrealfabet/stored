package io.github.andrealfabet.stored.ui.settings

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import io.github.andrealfabet.stored.data.AutoLockTimeout
import io.github.andrealfabet.stored.data.ClipboardClear
import io.github.andrealfabet.stored.data.SecuritySettings
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/** The Security section of Settings (ui-11, design.md section 7; spec 2 adds the clipboard row). No secrets. */
data class SecuritySettingsUiState(
    val loaded: Boolean = false,
    /** BIOMETRIC_STRONG with an enrolled fingerprint; without it the switch can only be turned off. */
    val biometricAvailable: Boolean = false,
    val biometricEnabled: Boolean = false,
    /** The fingerprint prompt is open or the key is being made or deleted. */
    val biometricBusy: Boolean = false,
    val autoLockTimeout: AutoLockTimeout = AutoLockTimeout.DEFAULT,
    val autoLockSheetOpen: Boolean = false,
    val clipboardClear: ClipboardClear = ClipboardClear.DEFAULT,
    val clipboardSheetOpen: Boolean = false,
    val wipeAfterTenEnabled: Boolean = false,
    /** Turning the wipe option on shows the confirmation dialog (REQ-9.5); nothing is saved before "Aktifkan". */
    val wipeConfirmationPending: Boolean = false,
) {
    val biometricSwitchEnabled: Boolean get() = !biometricBusy && (biometricAvailable || biometricEnabled)
}

/** What the Security section's rows do; the ViewModel implements it. */
interface SecuritySettingsActions {
    fun onBiometricChange(on: Boolean)

    fun onAutoLockClick()

    fun onAutoLockDismiss()

    fun onAutoLockChosen(timeout: AutoLockTimeout)

    fun onClipboardClearClick()

    fun onClipboardClearDismiss()

    fun onClipboardClearChosen(choice: ClipboardClear)

    fun onWipeAfterTenChange(on: Boolean)

    fun onWipeAfterTenConfirm()

    fun onWipeAfterTenCancel()
}

/**
 * Security settings (REQ-9.1, REQ-9.4). Values come from [settings] and are written through [update], so a new
 * auto-lock timeout applies at once (the observer reads the same flow). Turning fingerprint unlock on runs the
 * enrolment of REQ-2.3 through [enrollBiometric]; turning it off deletes the key and blob (REQ-9.1).
 */
class SecuritySettingsViewModel(
    settings: Flow<SecuritySettings>,
    private val update: suspend ((SecuritySettings) -> SecuritySettings) -> Unit,
    biometricAvailable: Boolean,
    private val enrollBiometric: suspend () -> Unit,
    private val disableBiometric: suspend () -> Unit,
) : ViewModel(),
    SecuritySettingsActions {
    private val _state = MutableStateFlow(SecuritySettingsUiState(biometricAvailable = biometricAvailable))
    val state: StateFlow<SecuritySettingsUiState> = _state.asStateFlow()

    init {
        viewModelScope.launch {
            settings.collect { s ->
                _state.update {
                    it.copy(
                        loaded = true,
                        biometricEnabled = s.biometricEnabled,
                        autoLockTimeout = s.autoLockTimeout,
                        clipboardClear = s.clipboardClear,
                        wipeAfterTenEnabled = s.wipeAfterTenEnabled,
                    )
                }
            }
        }
    }

    override fun onBiometricChange(on: Boolean) {
        val s = _state.value
        if (!s.biometricSwitchEnabled || on == s.biometricEnabled) return
        _state.update { it.copy(biometricBusy = true) }
        viewModelScope.launch {
            try {
                if (on) enrollBiometric() else disableBiometric()
            } catch (e: CancellationException) {
                throw e
            } catch (
                @Suppress("TooGenericExceptionCaught", "SwallowedException") e: Exception,
            ) {
                // The switch shows what the prefs say; a failed enrolment leaves fingerprint unlock off.
            } finally {
                _state.update { it.copy(biometricBusy = false) }
            }
        }
    }

    override fun onAutoLockClick() = _state.update { it.copy(autoLockSheetOpen = true) }

    override fun onAutoLockDismiss() = _state.update { it.copy(autoLockSheetOpen = false) }

    override fun onAutoLockChosen(timeout: AutoLockTimeout) {
        _state.update { it.copy(autoLockSheetOpen = false) }
        viewModelScope.launch { update { it.copy(autoLockTimeout = timeout) } }
    }

    override fun onClipboardClearClick() = _state.update { it.copy(clipboardSheetOpen = true) }

    override fun onClipboardClearDismiss() = _state.update { it.copy(clipboardSheetOpen = false) }

    /** Applies to the next copy: ClipboardGuard reads the setting each time it starts a timer (REQ-19.6). */
    override fun onClipboardClearChosen(choice: ClipboardClear) {
        _state.update { it.copy(clipboardSheetOpen = false) }
        viewModelScope.launch { update { it.copy(clipboardClear = choice) } }
    }

    /** Off is saved at once; on asks for confirmation first (REQ-9.5). */
    override fun onWipeAfterTenChange(on: Boolean) {
        if (on) {
            _state.update { it.copy(wipeConfirmationPending = true) }
        } else {
            viewModelScope.launch { update { it.copy(wipeAfterTenEnabled = false) } }
        }
    }

    override fun onWipeAfterTenConfirm() {
        if (!_state.value.wipeConfirmationPending) return
        _state.update { it.copy(wipeConfirmationPending = false) }
        viewModelScope.launch { update { it.copy(wipeAfterTenEnabled = true) } }
    }

    override fun onWipeAfterTenCancel() = _state.update { it.copy(wipeConfirmationPending = false) }
}
