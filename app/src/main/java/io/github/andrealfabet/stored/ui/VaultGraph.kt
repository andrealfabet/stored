package io.github.andrealfabet.stored.ui

import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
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
import io.github.andrealfabet.stored.R
import io.github.andrealfabet.stored.crypto.BackupKdfCalibrator
import io.github.andrealfabet.stored.data.EntryRepository
import io.github.andrealfabet.stored.data.ListPrefs
import io.github.andrealfabet.stored.data.SecurityPrefs
import io.github.andrealfabet.stored.data.backup.AndroidDocumentAccess
import io.github.andrealfabet.stored.data.backup.DocumentAccess
import io.github.andrealfabet.stored.data.backup.SnapshotStore
import io.github.andrealfabet.stored.domain.CopyPassword
import io.github.andrealfabet.stored.domain.ExportBackup
import io.github.andrealfabet.stored.domain.ExportSettings
import io.github.andrealfabet.stored.domain.ReadHistory
import io.github.andrealfabet.stored.domain.RestoreVersion
import io.github.andrealfabet.stored.domain.SecretClipboard
import io.github.andrealfabet.stored.security.AndroidPerfTrace
import io.github.andrealfabet.stored.security.BiometricGate
import io.github.andrealfabet.stored.security.SessionManager
import io.github.andrealfabet.stored.ui.backup.BackupScreen
import io.github.andrealfabet.stored.ui.backup.BackupViewModel
import io.github.andrealfabet.stored.ui.designsystem.StoredSnackbar
import io.github.andrealfabet.stored.ui.editor.EditorExit
import io.github.andrealfabet.stored.ui.editor.EntryEditorScreen
import io.github.andrealfabet.stored.ui.editor.EntryEditorViewModel
import io.github.andrealfabet.stored.ui.history.HistoryScreen
import io.github.andrealfabet.stored.ui.history.HistoryViewModel
import io.github.andrealfabet.stored.ui.settings.ChangePinRoute
import io.github.andrealfabet.stored.ui.settings.DataActions
import io.github.andrealfabet.stored.ui.settings.SecuritySettingsRoute
import io.github.andrealfabet.stored.ui.settings.UndoImportDialog
import io.github.andrealfabet.stored.ui.vault.EntryAccess
import io.github.andrealfabet.stored.ui.vault.EntryListRoute
import io.github.andrealfabet.stored.ui.vault.EntryListViewModel
import io.github.andrealfabet.stored.ui.vault.ManualOrderAccess
import io.github.andrealfabet.stored.ui.vault.readForReveal
import kotlinx.coroutines.delay
import java.io.File

/** Routes inside an open vault. The whole graph is dropped on lock (StoredRoot). */
internal object VaultRoutes {
    const val LIST = "vault"
    const val SETTINGS = "settings"
    const val CHANGE_PIN = "settings/change-pin"
    const val EDITOR_NEW = "editor/new"
    const val ENTRY_ID = "entryId"
    const val EDITOR_EDIT = "editor/{$ENTRY_ID}"
    const val HISTORY = "history/{$ENTRY_ID}"
    const val BACKUP = "settings/backup"
    const val IMPORT = "settings/import"

    fun edit(entryId: String) = "editor/$entryId"

    fun history(entryId: String) = "history/$entryId"
}

/** What backup needs from outside the graph (spec 4). */
class BackupServices(
    /** Keeps the vault open behind the system file picker (ADR-29). */
    val allowFilePicker: () -> Unit = {},
    /** One per process, so the Argon2id sample is taken once (ADR-25). */
    val kdf: BackupKdfCalibrator = BackupKdfCalibrator(),
    /** The pre-import snapshot file (ADR-27); null means the app's own, under `noBackupFilesDir`. */
    val snapshots: SnapshotStore? = null,
    /** Test replacement for the system "open" picker and the documents it hands back; null in the app. */
    val openDocument: DocumentSource? = null,
)

/** Where import gets its file from, instead of the system picker (tests). */
class DocumentSource(
    val documents: DocumentAccess,
    /** Answers the picker with a URI, or null for "closed without choosing". */
    val pick: () -> String?,
)

/**
 * What the vault graph needs. [openEntries] makes the entry repository over the open database; tests replace it.
 */
@Suppress("LongParameterList") // One holder for every service the vault graph uses; tests replace single ones.
class VaultServices(
    val session: SessionManager,
    val gate: BiometricGate,
    val prefs: SecurityPrefs,
    val listPrefs: ListPrefs,
    val clipboard: SecretClipboard,
    val backup: BackupServices = BackupServices(),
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
    val clipboard = services.clipboard
    val nav = rememberNavController()
    val entries = remember { lazy(services.openEntries) }
    NavHost(nav, startDestination = VaultRoutes.LIST) {
        composable(VaultRoutes.LIST) { entry ->
            val vm = viewModel { listViewModel(entries.value, services) }
            DeletedFromEditor(entry.savedStateHandle, vm)
            VaultReplaced(entry.savedStateHandle, vm)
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
        settingsAndBackup(nav, services, entries)
        importBackup(nav, services, entries)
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

/** Settings with its Data section, and "Backup vault" on top of it (REQ-26). */
private fun NavGraphBuilder.settingsAndBackup(
    nav: NavController,
    services: VaultServices,
    entries: Lazy<EntryRepository>,
) {
    composable(VaultRoutes.SETTINGS) { entry ->
        val undo = undoImportModel(nav, services, entries)
        val saved by entry.savedStateHandle.getStateFlow(BACKUP_SAVED_KEY, false).collectAsStateWithLifecycle()
        LaunchedEffect(saved) {
            if (!saved) return@LaunchedEffect
            delay(MESSAGE_MILLIS)
            entry.savedStateHandle[BACKUP_SAVED_KEY] = false
        }
        Box(Modifier.fillMaxSize()) {
            SecuritySettingsRoute(
                services.session,
                services.gate,
                services.prefs,
                onBack = { nav.popBackStack() },
                onChangePin = { nav.navigate(VaultRoutes.CHANGE_PIN) },
                data =
                    DataActions(
                        onBackup = { nav.navigate(VaultRoutes.BACKUP) },
                        onImport = { nav.navigate(VaultRoutes.IMPORT) },
                        undoImport = undo.action,
                    ),
            )
            val message = if (saved) R.string.backup_saved else undo.failure
            if (message != null) {
                StoredSnackbar(
                    stringResource(message),
                    Modifier.align(Alignment.BottomCenter).fillMaxWidth().padding(16.dp, 0.dp, 16.dp, 24.dp),
                )
            }
            undo.since?.let { since ->
                if (undo.confirming) UndoImportDialog(since, undo::onConfirm, undo::onDismiss)
            }
        }
    }
    composable(VaultRoutes.BACKUP) {
        val context = LocalContext.current.applicationContext
        val vm =
            viewModel {
                val export = exportBackup(context, entries.value, services)
                BackupViewModel(isPin = services.session::matchesPin, export = export::invoke)
            }
        val picker =
            rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument(BACKUP_MIME)) {
                vm.onPicked(it?.toString())
            }
        BackupScreen(
            vm,
            onBack = { nav.popBackStack() },
            onSaved = {
                nav.previousBackStackEntry?.savedStateHandle?.set(BACKUP_SAVED_KEY, true)
                nav.popBackStack()
            },
            openPicker = picker::launch,
            beforePicker = services.backup.allowFilePicker,
        )
    }
}

private fun exportBackup(
    context: Context,
    repository: EntryRepository,
    services: VaultServices,
) = ExportBackup(
    repository,
    AndroidDocumentAccess(context.contentResolver),
    File(context.cacheDir, "backup"),
    ExportSettings(
        params = services.backup.kdf::calibrate,
        sortMode = services.listPrefs::currentSortMode,
        appVersion = appVersion(context),
        // Shows in Perfetto as "stored.backup.export" (REQ-NF.12).
        trace = AndroidPerfTrace(),
    ),
)

internal fun appVersion(context: Context): String {
    val pm = context.packageManager
    val info =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            pm.getPackageInfo(context.packageName, PackageManager.PackageInfoFlags.of(0))
        } else {
            @Suppress("DEPRECATION")
            pm.getPackageInfo(context.packageName, 0)
        }
    return info.versionName.orEmpty()
}

/** Key under which Settings learns that a backup was saved, to say "Backup tersimpan" (REQ-26.7). */
const val BACKUP_SAVED_KEY = "backup_saved"

/** `.stored` has no registered MIME type. */
private const val BACKUP_MIME = "application/octet-stream"

/** How long "Backup tersimpan" stays, as the list's notices. */
private const val MESSAGE_MILLIS = 4_000L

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
