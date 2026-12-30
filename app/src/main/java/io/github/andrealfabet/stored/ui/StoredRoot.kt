package io.github.andrealfabet.stored.ui

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import io.github.andrealfabet.stored.security.SessionState

/**
 * Chooses onboarding, the lock screen or the vault from [state] (design.md section 7).
 *
 * Onboarding stays on screen after the vault is created, for step 2 (fingerprint), until [onboarding]
 * calls its finish callback. Locked always wins: the vault branch, with its back stack and ViewModels,
 * leaves composition, so unlocking again starts at the vault's first screen (REQ-6.5, REQ-6.6).
 */
@Composable
fun StoredRoot(
    state: SessionState,
    onboarding: @Composable (onFinished: () -> Unit) -> Unit,
    locked: @Composable () -> Unit,
    unlocked: @Composable () -> Unit,
) {
    var onboardingOpen by rememberSaveable { mutableStateOf(false) }
    LaunchedEffect(state) {
        when (state) {
            SessionState.NoVault -> onboardingOpen = true
            SessionState.Locked -> onboardingOpen = false
            SessionState.Unlocked -> Unit
        }
    }
    when {
        state == SessionState.Locked -> {
            ScopedViewModels { locked() }
        }

        state == SessionState.NoVault || onboardingOpen -> {
            ScopedViewModels { onboarding { onboardingOpen = false } }
        }

        else -> {
            ScopedViewModels { unlocked() }
        }
    }
}
