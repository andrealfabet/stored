package io.github.andrealfabet.stored.ui.onboarding

import androidx.activity.compose.LocalActivity
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.res.stringResource
import androidx.fragment.app.FragmentActivity
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import io.github.andrealfabet.stored.R
import io.github.andrealfabet.stored.security.BiometricGate
import io.github.andrealfabet.stored.security.BiometricPromptText
import io.github.andrealfabet.stored.security.SessionManager

/**
 * Onboarding: Buat PIN, Ulangi PIN, then the fingerprint offer when BIOMETRIC_STRONG is available
 * (REQ-2.1); otherwise straight to the vault (REQ-2.2). [onFinished] hands over to the vault screens.
 */
@Composable
fun OnboardingFlow(
    session: SessionManager,
    gate: BiometricGate,
    onFinished: () -> Unit,
) {
    var pinDone by rememberSaveable { mutableStateOf(false) }
    if (!pinDone) {
        val vm =
            viewModel {
                CreatePinViewModel(createVault = session::createVault, onCreated = { pinDone = true })
            }
        val state by vm.state.collectAsStateWithLifecycle()
        CreatePinScreen(state, vm::onDigit, vm::onDelete, vm::onContinue)
        return
    }
    if (!gate.isAvailable()) {
        LaunchedEffect(Unit) { onFinished() }
        return
    }
    val vm = viewModel { BiometricOfferViewModel(session) }
    val state by vm.state.collectAsStateWithLifecycle()
    LaunchedEffect(state) { if (state == BiometricOfferState.Finished) onFinished() }
    val activity = LocalActivity.current as FragmentActivity
    val text =
        BiometricPromptText(
            title = stringResource(R.string.biometric_prompt_enable_title),
            negativeButton = stringResource(R.string.action_cancel),
        )
    BiometricOfferScreen(
        state,
        onEnable = { vm.enable { cipher -> gate.authenticate(activity, cipher, text) } },
        onLater = vm::later,
    )
}
