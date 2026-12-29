package io.github.andrealfabet.stored.ui.settings

import androidx.activity.compose.LocalActivity
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.res.stringResource
import androidx.fragment.app.FragmentActivity
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import io.github.andrealfabet.stored.R
import io.github.andrealfabet.stored.data.SecurityPrefs
import io.github.andrealfabet.stored.security.BiometricGate
import io.github.andrealfabet.stored.security.BiometricPromptText
import io.github.andrealfabet.stored.security.BiometricResult
import io.github.andrealfabet.stored.security.SessionManager

/**
 * Settings, Security section, inside the vault graph. Fingerprint enrolment needs a FragmentActivity for
 * BiometricPrompt (ADR-9); without one the switch can only turn fingerprint unlock off.
 */
@Composable
fun SecuritySettingsRoute(
    session: SessionManager,
    gate: BiometricGate,
    prefs: SecurityPrefs,
    onBack: () -> Unit,
    onChangePin: () -> Unit,
    data: DataActions? = null,
    onAbout: (() -> Unit)? = null,
) {
    val activity = LocalActivity.current as? FragmentActivity
    val text =
        BiometricPromptText(
            title = stringResource(R.string.biometric_prompt_enable_title),
            negativeButton = stringResource(R.string.action_cancel),
        )
    val vm =
        viewModel {
            SecuritySettingsViewModel(
                settings = prefs.settings,
                update = { transform -> prefs.update(transform) },
                biometricAvailable = activity != null && gate.isAvailable(),
                enrollBiometric = {
                    val host = checkNotNull(activity)
                    // Same steps as onboarding (REQ-2.3, REQ-2.4): a fresh key, the prompt, then seal or drop it.
                    val result = gate.authenticate(host, session.biometricEnrollCipher(), text)
                    if (result is BiometricResult.Success) {
                        session.enableBiometric(result.cipher)
                    } else {
                        session.disableBiometric()
                    }
                },
                disableBiometric = session::disableBiometric,
            )
        }
    val state by vm.state.collectAsStateWithLifecycle()
    SecuritySettingsScreen(state, vm, onBack, onChangePin, data, onAbout)
}
