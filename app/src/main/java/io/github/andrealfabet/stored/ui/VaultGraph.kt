package io.github.andrealfabet.stored.ui

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.NavController
import androidx.navigation.NavGraphBuilder
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import io.github.andrealfabet.stored.data.EntryRepository
import io.github.andrealfabet.stored.data.ListPrefs
import io.github.andrealfabet.stored.data.SecurityPrefs
import io.github.andrealfabet.stored.domain.CopyPassword
import io.github.andrealfabet.stored.domain.ReadHistory
import io.github.andrealfabet.stored.domain.RestoreVersion
import io.github.andrealfabet.stored.domain.SecretClipboard
import io.github.andrealfabet.stored.security.AndroidPerfTrace
import io.github.andrealfabet.stored.security.BiometricGate
import io.github.andrealfabet.stored.security.SessionManager
import io.github.andrealfabet.stored.ui.editor.EditorExit
import io.github.andrealfabet.stored.ui.editor.EntryEditorScreen
import io.github.andrealfabet.stored.ui.editor.EntryEditorViewModel
import io.github.andrealfabet.stored.ui.history.HistoryScreen
import io.github.andrealfabet.stored.ui.history.HistoryViewModel
import io.github.andrealfabet.stored.ui.settings.ChangePinRoute
import io.github.andrealfabet.stored.ui.settings.SecuritySettingsRoute
import io.github.andrealfabet.stored.ui.vault.EntryAccess
import io.github.andrealfabet.stored.ui.vault.EntryListRoute
import io.github.andrealfabet.stored.ui.vault.EntryListViewModel
import io.github.andrealfabet.stored.ui.vault.ManualOrderAccess
import io.github.andrealfabet.stored.ui.vault.readForReveal

/** Routes inside an open vault. The whole graph is dropped on lock (StoredRoot). */
private object VaultRoutes {
    const val LIST = "vault"
    const val SETTINGS = "settings"
    const val CHANGE_PIN = "settings/change-pin"
    const val EDITOR_NEW = "editor/new"
    const val ENTRY_ID = "entryId"
    const val EDITOR_EDIT = "editor/{$ENTRY_ID}"
    const val HISTORY = "history/{$ENTRY_ID}"

    fun edit(entryId: String) = "editor/$entryId"

    fun history(entryId: String) = "history/$entryId"
}

/**
 * What the vault graph needs. [openEntries] makes the entry repository over the open database; tests replace it.
 */
class VaultServices(
    val session: SessionManager,
    val gate: BiometricGate,
    val prefs: SecurityPrefs,
    val listPrefs: ListPrefs,
    val clipboard: SecretClipboard,
    val openEntries: () -> EntryRepository = {
        EntryRepository(session.database.entryDao(), session::fieldKeyCopy)
    },
)

/**
 * The vault graph. Its start screen is the first screen after setup and after every unlock (REQ-6.6).
 * The entry repository is made here because the database is open only while this graph exists.
 */
@Composable
fun VaultNavHost(services: VaultServices) {
    val session = services.session
    val gate = services.gate
    val prefs = services.prefs
    val clipboard = services.clipboard
    val nav = rememberNavController()
    val entries = remember { lazy(services.openEntries) }
    NavHost(nav, startDestination = VaultRoutes.LIST) {
        composable(VaultRoutes.LIST) { entry ->
            val vm = viewModel { listViewModel(entries.value, services) }
            DeletedFromEditor(entry.savedStateHandle, vm)
            EntryListRoute(
                vm,
                onAddEntry = { nav.navigate(VaultRoutes.EDITOR_NEW) },
                onSettings = { nav.navigate(VaultRoutes.SETTINGS) },
                onEdit = { nav.navigate(VaultRoutes.edit(it)) },
            )
        }
        composable(VaultRoutes.EDITOR_NEW) {
            val vm = viewModel { EntryEditorViewModel(entryId = null, versions = entries::value, clipboard) }
            EntryEditorScreen(vm, onExit = { nav.leaveEditor(VaultRoutes.EDITOR_NEW, it) })
        }
        editAndHistory(nav, entries, clipboard)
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

/**
 * "Edit entri" and its "Riwayat versi" on top (ADR-22). After a restore the history leaves [HISTORY_RESTORED_KEY]
 * on the form's back stack entry, and the form loads the current version again (REQ-22.4).
 */
private fun NavGraphBuilder.editAndHistory(
    nav: NavController,
    entries: Lazy<EntryRepository>,
    clipboard: SecretClipboard,
) {
    val idArgument = listOf(navArgument(VaultRoutes.ENTRY_ID) { type = NavType.StringType })
    composable(VaultRoutes.EDITOR_EDIT, arguments = idArgument) { entry ->
        val id = checkNotNull(entry.arguments?.getString(VaultRoutes.ENTRY_ID))
        val delete: suspend (String) -> Unit = { entries.value.softDelete(listOf(it)) }
        val vm = viewModel { EntryEditorViewModel(id, entries::value, clipboard, delete) }
        val restored by entry.savedStateHandle
            .getStateFlow(HISTORY_RESTORED_KEY, false)
            .collectAsStateWithLifecycle()
        LaunchedEffect(restored) {
            if (!restored) return@LaunchedEffect
            entry.savedStateHandle[HISTORY_RESTORED_KEY] = false
            vm.reload()
        }
        EntryEditorScreen(
            vm,
            onExit = { nav.leaveEditor(VaultRoutes.EDITOR_EDIT, it) },
            onOpenHistory = { nav.navigate(VaultRoutes.history(it)) },
        )
    }
    composable(VaultRoutes.HISTORY, arguments = idArgument) { entry ->
        val id = checkNotNull(entry.arguments?.getString(VaultRoutes.ENTRY_ID))
        val vm = viewModel { historyViewModel(entries.value, id) }
        HistoryScreen(
            vm,
            onBack = {
                if (vm.restoredAny) nav.previousBackStackEntry?.savedStateHandle?.set(HISTORY_RESTORED_KEY, true)
                nav.popBackStack()
            },
            // The entry was deleted meanwhile (REQ-22.5).
            onGone = { nav.popBackStack(VaultRoutes.LIST, inclusive = false) },
        )
    }
}

/** Key under which the form's back stack entry learns that a version was restored in the history (ADR-22). */
const val HISTORY_RESTORED_KEY = "history_restored"

/** An entry deleted in the form comes back here as an id; the list offers Urungkan for it (task 20.4, REQ-16.2). */
@Composable
private fun DeletedFromEditor(
    handle: SavedStateHandle,
    vm: EntryListViewModel,
) {
    val deleted by handle.getStateFlow<String?>(DELETED_ENTRY_KEY, null).collectAsStateWithLifecycle()
    LaunchedEffect(deleted) {
        val id = deleted ?: return@LaunchedEffect
        handle.remove<String>(DELETED_ENTRY_KEY)
        vm.deletes.deletedElsewhere(id)
    }
}

private fun historyViewModel(
    repository: EntryRepository,
    entryId: String,
) = HistoryViewModel(
    ReadHistory(repository)(entryId),
    restore = { RestoreVersion(repository)(entryId, it) },
    // Opening the history shows in Perfetto as "stored.history" (REQ-NF.10).
    trace = AndroidPerfTrace(),
)

private fun listViewModel(
    repository: EntryRepository,
    services: VaultServices,
) = EntryListViewModel(
    repository.observeRows(),
    services.listPrefs,
    EntryAccess(
        copy = CopyPassword(repository, services.clipboard)::invoke,
        read = repository::readForReveal,
        softDelete = { repository.softDelete(it) },
        restore = { repository.restore(it) },
        purge = { repository.purge(it) },
        order =
            ManualOrderAccess(
                apply = { repository.applyManualOrder(it) },
                snapshot = repository::sortIndexes,
                restore = { repository.restoreSortIndexes(it) },
            ),
    ),
    // Tap-to-copy shows in Perfetto as "stored.copy" (REQ-NF.7).
    trace = AndroidPerfTrace(),
)

/** Key under which the list's back stack entry receives the id of an entry deleted from the form. */
const val DELETED_ENTRY_KEY = "deleted_entry_id"

/** Pops the form at [route]; a delete is handed to the screen below so it can offer Urungkan. */
private fun NavController.leaveEditor(
    route: String,
    exit: EditorExit,
) {
    if (exit is EditorExit.Deleted) previousBackStackEntry?.savedStateHandle?.set(DELETED_ENTRY_KEY, exit.entryId)
    popBackStack(route, inclusive = true)
}
