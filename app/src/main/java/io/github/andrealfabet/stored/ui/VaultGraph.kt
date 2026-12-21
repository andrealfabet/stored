package io.github.andrealfabet.stored.ui

import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import io.github.andrealfabet.stored.data.EntryRepository
import io.github.andrealfabet.stored.data.SecurityPrefs
import io.github.andrealfabet.stored.domain.SecretClipboard
import io.github.andrealfabet.stored.security.BiometricGate
import io.github.andrealfabet.stored.security.SessionManager
import io.github.andrealfabet.stored.ui.editor.EntryEditorScreen
import io.github.andrealfabet.stored.ui.editor.EntryEditorViewModel
import io.github.andrealfabet.stored.ui.settings.ChangePinRoute
import io.github.andrealfabet.stored.ui.settings.SecuritySettingsRoute
import io.github.andrealfabet.stored.ui.vault.EmptyVaultScreen

/** Routes inside an open vault. The whole graph is dropped on lock (StoredRoot). */
private object VaultRoutes {
    const val LIST = "vault"
    const val SETTINGS = "settings"
    const val CHANGE_PIN = "settings/change-pin"
    const val EDITOR_NEW = "editor/new"
    const val ENTRY_ID = "entryId"
    const val EDITOR_EDIT = "editor/{$ENTRY_ID}"
}

/**
 * The vault graph. Its start screen is the first screen after setup and after every unlock (REQ-6.6).
 * The entry repository is made here because the database is open only while this graph exists.
 */
@Composable
fun VaultNavHost(
    session: SessionManager,
    gate: BiometricGate,
    prefs: SecurityPrefs,
    clipboard: SecretClipboard,
) {
    val nav = rememberNavController()
    // Lazy: the database is opened on first use, so screens that never touch entries do not need it.
    val entries = remember { lazy { EntryRepository(session.database.entryDao(), session::fieldKeyCopy) } }
    NavHost(nav, startDestination = VaultRoutes.LIST) {
        composable(VaultRoutes.LIST) {
            EmptyVaultScreen(
                onAddEntry = { nav.navigate(VaultRoutes.EDITOR_NEW) },
                onSettings = { nav.navigate(VaultRoutes.SETTINGS) },
            )
        }
        composable(VaultRoutes.EDITOR_NEW) {
            val vm = viewModel { EntryEditorViewModel(entryId = null, versions = entries::value, clipboard) }
            EntryEditorScreen(vm, onClose = { nav.popBackStack(VaultRoutes.EDITOR_NEW, inclusive = true) })
        }
        composable(
            VaultRoutes.EDITOR_EDIT,
            arguments = listOf(navArgument(VaultRoutes.ENTRY_ID) { type = NavType.StringType }),
        ) { entry ->
            val id = checkNotNull(entry.arguments?.getString(VaultRoutes.ENTRY_ID))
            val vm = viewModel { EntryEditorViewModel(entryId = id, versions = entries::value, clipboard) }
            EntryEditorScreen(vm, onClose = { nav.popBackStack(VaultRoutes.EDITOR_EDIT, inclusive = true) })
        }
        composable(VaultRoutes.SETTINGS) {
            SecuritySettingsRoute(
                session,
                gate,
                prefs,
                onBack = { nav.popBackStack() },
                onChangePin = { nav.navigate(VaultRoutes.CHANGE_PIN) },
            )
        }
        composable(VaultRoutes.CHANGE_PIN) {
            ChangePinRoute(session, onBack = { nav.popBackStack() }, onFinished = { nav.popBackStack() })
        }
    }
}
