package io.github.andrealfabet.stored.ui.lock

import android.os.SystemClock
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import io.github.andrealfabet.stored.security.SessionManager

/**
 * The locked branch of the root. A new [LockViewModel] comes with every lock (the root scopes ViewModels to
 * the branch), so the PIN length and any running cooldown are read again on every lock. [now] must be the
 * limiter's clock (elapsedRealtime); tests pass their fake clock.
 */
@Composable
fun LockFlow(
    session: SessionManager,
    now: () -> Long = SystemClock::elapsedRealtime,
) {
    val vm =
        viewModel {
            LockViewModel(
                pinLength = session::pinLength,
                unlock = session::unlockWithPin,
                attemptStatus = session::attemptStatus,
                now = now,
            )
        }
    val state by vm.state.collectAsStateWithLifecycle()
    LockScreen(state, vm::onDigit, vm::onDelete)
}
