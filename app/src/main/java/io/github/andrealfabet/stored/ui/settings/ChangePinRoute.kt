package io.github.andrealfabet.stored.ui.settings

import android.os.SystemClock
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import io.github.andrealfabet.stored.security.SessionManager

/** Ganti PIN inside the vault graph; [onFinished] returns to Settings once the new PIN is saved. */
@Composable
fun ChangePinRoute(
    session: SessionManager,
    onBack: () -> Unit,
    onFinished: () -> Unit,
    now: () -> Long = SystemClock::elapsedRealtime,
) {
    val vm =
        viewModel {
            ChangePinViewModel(
                pinLength = session::pinLength,
                attemptStatus = session::attemptStatus,
                verifyPin = session::verifyPin,
                changePin = session::changePin,
                now = now,
            )
        }
    val state by vm.state.collectAsStateWithLifecycle()
    LaunchedEffect(state.step) { if (state.step == ChangePinUiState.Step.Done) onFinished() }
    ChangePinScreen(state, vm::onDigit, vm::onDelete, vm::onContinue, onBack)
}
