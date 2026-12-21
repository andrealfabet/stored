package io.github.andrealfabet.stored.ui.onboarding

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import io.github.andrealfabet.stored.security.BiometricGate
import io.github.andrealfabet.stored.security.BiometricResult
import io.github.andrealfabet.stored.security.SessionManager
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import java.security.GeneralSecurityException
import javax.crypto.Cipher

/** ui-02 states (design.md section 7): Offer, Prompting, then finished either way. */
enum class BiometricOfferState { Offer, Prompting, Finished }

/**
 * Step 2 of onboarding (REQ-2.3 to REQ-2.5). The vault is already open. Enabling creates a fresh
 * `stored.bio.wrap` key, asks for a fingerprint through BiometricPrompt with that key's cipher, and stores
 * VK sealed with it. Cancel or error drops the new key, leaving fingerprint unlock off (REQ-2.4).
 */
class BiometricOfferViewModel(
    private val session: SessionManager,
) : ViewModel() {
    private val _state = MutableStateFlow(BiometricOfferState.Offer)
    val state: StateFlow<BiometricOfferState> = _state.asStateFlow()

    /** [authenticate] shows BiometricPrompt for the cipher it gets (see [BiometricGate.authenticate]). */
    @Suppress("SwallowedException") // Errors only mean "fingerprint stays off"; nothing is logged (REQ-8.5).
    fun enable(authenticate: suspend (Cipher) -> BiometricResult) {
        if (_state.value != BiometricOfferState.Offer) return
        _state.value = BiometricOfferState.Prompting
        viewModelScope.launch {
            try {
                val result = authenticate(session.biometricEnrollCipher())
                if (result is BiometricResult.Success) {
                    session.enableBiometric(result.cipher)
                } else {
                    session.disableBiometric()
                }
            } catch (e: GeneralSecurityException) {
                // A Keystore or cipher error leaves fingerprint unlock off; the PIN still works.
                dropKey()
            } catch (e: IllegalStateException) {
                // Locked while the prompt was open.
                dropKey()
            }
            _state.value = BiometricOfferState.Finished
        }
    }

    private suspend fun dropKey() {
        runCatching { session.disableBiometric() }
    }

    fun later() {
        if (_state.value == BiometricOfferState.Offer) _state.value = BiometricOfferState.Finished
    }
}
