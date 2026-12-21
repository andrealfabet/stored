package io.github.andrealfabet.stored.ui.lock

import android.os.SystemClock
import androidx.activity.compose.LocalActivity
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.res.stringResource
import androidx.fragment.app.FragmentActivity
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import io.github.andrealfabet.stored.R
import io.github.andrealfabet.stored.security.BiometricGate
import io.github.andrealfabet.stored.security.BiometricPromptText
import io.github.andrealfabet.stored.security.SessionManager

/**
 * The locked branch of the root. A new [LockViewModel] comes with every lock (the root scopes ViewModels to
 * the branch), so the PIN length and any running cooldown are read again on every lock. [now] must be the
 * limiter's clock (elapsedRealtime); tests pass their fake clock. The fingerprint prompt needs a
 * FragmentActivity (ADR-9); without one the screen offers the PIN only.
 */
@Composable
fun LockFlow(
    session: SessionManager,
    gate: BiometricGate,
    now: () -> Long = SystemClock::elapsedRealtime,
) {
    val activity = LocalActivity.current as? FragmentActivity
    val text =
        BiometricPromptText(
            title = stringResource(R.string.lock_biometric_prompt_title),
            negativeButton = stringResource(R.string.lock_biometric_prompt_use_pin),
        )
    val vm =
        viewModel {
            LockViewModel(
                pinLength = session::pinLength,
                unlock = session::unlockWithPin,
                attemptStatus = session::attemptStatus,
                now = now,
                biometrics =
                    activity?.let { host ->
                        LockBiometrics(
                            unlockCipher = session::biometricUnlockCipher,
                            authenticate = { cipher -> gate.authenticate(host, cipher, text) },
                            unlock = session::unlockWithBiometric,
                            disable = session::disableBiometric,
                        )
                    },
            )
        }
    // BiometricPrompt may only open on a resumed activity; the ViewModel opens it once (REQ-4.1).
    LifecycleResumeEffect(vm) {
        vm.onResumed()
        onPauseOrDispose { }
    }
    val state by vm.state.collectAsStateWithLifecycle()
    LockScreen(state, vm::onDigit, vm::onDelete, vm::onBiometric)
}
