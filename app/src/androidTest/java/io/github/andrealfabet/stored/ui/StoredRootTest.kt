package io.github.andrealfabet.stored.ui

import androidx.compose.material3.Button
import androidx.compose.material3.Text
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import androidx.test.ext.junit.runners.AndroidJUnit4
import io.github.andrealfabet.stored.security.SessionState
import io.github.andrealfabet.stored.ui.a11y.storedComposeRule
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/** Task 11.1: the root follows SessionState and drops the vault graph on lock (REQ-6.5, REQ-6.6). */
@RunWith(AndroidJUnit4::class)
class StoredRootTest {
    @get:Rule
    val compose = storedComposeRule()

    class VaultScreenModel : ViewModel() {
        override fun onCleared() {
            cleared++
        }

        companion object {
            var cleared = 0
        }
    }

    private var state by mutableStateOf<SessionState>(SessionState.Locked)
    private var onboardingFinished: (() -> Unit)? = null

    private fun setRoot() {
        compose.setContent {
            StoredRoot(
                state = state,
                onboarding = { finish ->
                    onboardingFinished = finish
                    Text("onboarding")
                },
                locked = { Text("locked") },
                unlocked = {
                    val nav = rememberNavController()
                    NavHost(nav, startDestination = "list") {
                        composable("list") {
                            viewModel { VaultScreenModel() }
                            Button(onClick = { nav.navigate("detail") }) { Text("open detail") }
                        }
                        composable("detail") { Text("detail") }
                    }
                },
            )
        }
    }

    @Test
    fun startsLockedAndFollowsState() {
        setRoot()
        compose.onNodeWithText("locked").assertExists()
        state = SessionState.NoVault
        compose.onNodeWithText("onboarding").assertExists()
    }

    @Test
    fun onboardingStaysUntilFinishedEvenAfterVaultIsOpen() {
        setRoot()
        state = SessionState.NoVault
        compose.waitForIdle()
        state = SessionState.Unlocked
        compose.onNodeWithText("onboarding").assertExists()
        compose.runOnIdle { onboardingFinished!!.invoke() }
        compose.onNodeWithText("open detail").assertExists()
    }

    @Test
    fun lockClearsBackStackAndViewModels() {
        VaultScreenModel.cleared = 0
        setRoot()
        state = SessionState.Unlocked
        compose.onNodeWithText("open detail").performClick()
        compose.onNodeWithText("detail").assertExists()

        state = SessionState.Locked
        compose.onNodeWithText("locked").assertExists()
        compose.runOnIdle { assertEquals(1, VaultScreenModel.cleared) }

        state = SessionState.Unlocked
        // Back at the first vault screen, not at the one open before the lock.
        compose.onNodeWithText("open detail").assertExists()
        compose.onNodeWithText("detail").assertDoesNotExist()
    }

    @Test
    fun lockDuringOnboardingEndsOnboarding() {
        setRoot()
        state = SessionState.NoVault
        compose.waitForIdle()
        state = SessionState.Unlocked
        compose.waitForIdle()
        state = SessionState.Locked
        compose.waitForIdle()
        state = SessionState.Unlocked
        compose.onNodeWithText("open detail").assertExists()
    }
}
