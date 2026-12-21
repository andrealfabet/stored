package io.github.andrealfabet.stored.ui.lock

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import io.github.andrealfabet.stored.security.SessionManager

/**
 * The locked branch of the root. A new [LockViewModel] comes with every lock (the root scopes ViewModels to
 * the branch), so the PIN length is read again after a PIN change.
 */
@Composable
fun LockFlow(session: SessionManager) {
    val vm = viewModel { LockViewModel(pinLength = session::pinLength, unlock = session::unlockWithPin) }
    val state by vm.state.collectAsStateWithLifecycle()
    LockScreen(state, vm::onDigit, vm::onDelete)
}
