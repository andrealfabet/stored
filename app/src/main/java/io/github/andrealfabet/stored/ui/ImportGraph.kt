package io.github.andrealfabet.stored.ui

import android.content.Context
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.NavController
import androidx.navigation.NavGraphBuilder
import androidx.navigation.compose.composable
import io.github.andrealfabet.stored.data.EntryRepository
import io.github.andrealfabet.stored.data.backup.AndroidDocumentAccess
import io.github.andrealfabet.stored.data.backup.SnapshotStore
import io.github.andrealfabet.stored.domain.BackupTraces
import io.github.andrealfabet.stored.domain.ImportBackup
import io.github.andrealfabet.stored.domain.OpenBackup
import io.github.andrealfabet.stored.domain.Snapshots
import io.github.andrealfabet.stored.domain.SortPreference
import io.github.andrealfabet.stored.domain.UndoImport
import io.github.andrealfabet.stored.security.AndroidPerfTrace
import io.github.andrealfabet.stored.security.section
import io.github.andrealfabet.stored.ui.backup.ImportScreen
import io.github.andrealfabet.stored.ui.backup.ImportSteps
import io.github.andrealfabet.stored.ui.backup.ImportViewModel
import io.github.andrealfabet.stored.ui.settings.UndoImportViewModel
import io.github.andrealfabet.stored.ui.vault.EntryListViewModel
import io.github.andrealfabet.stored.ui.vault.ListNotice
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext

/**
 * Key under which the list's back stack entry learns that the whole vault was replaced (ADR-31); the value is the
 * name of the [ListNotice] to show.
 */
const val VAULT_REPLACED_KEY = "vault_replaced"

/** Any file: `.stored` has no registered MIME type (ADR-32). */
private val ANY_DOCUMENT = arrayOf("*/*")

/**
 * "Import backup" over Settings (REQ-28, REQ-29). After the import the list is shown again, below every other
 * screen, with [VAULT_REPLACED_KEY] set (REQ-29.6).
 */
internal fun NavGraphBuilder.importBackup(
    nav: NavController,
    services: VaultServices,
    entries: Lazy<EntryRepository>,
) {
    composable(VaultRoutes.IMPORT) {
        val context = LocalContext.current.applicationContext
        val vm = viewModel { ImportViewModel(importSteps(context, entries.value, services)) }
        val picker =
            rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { vm.onPicked(it?.toString()) }
        val source = services.backup.openDocument
        ImportScreen(
            vm,
            onBack = { nav.popBackStack() },
            onImported = {
                nav.getBackStackEntry(VaultRoutes.LIST).savedStateHandle[VAULT_REPLACED_KEY] =
                    ListNotice.VaultRestored.name
                nav.popBackStack(VaultRoutes.LIST, inclusive = false)
            },
            openPicker = { if (source == null) picker.launch(ANY_DOCUMENT) else vm.onPicked(source.pick()) },
            beforePicker = services.backup.allowFilePicker,
        )
    }
}

private fun importSteps(
    context: Context,
    repository: EntryRepository,
    services: VaultServices,
): ImportSteps {
    val documents = services.backup.openDocument?.documents ?: AndroidDocumentAccess(context.contentResolver)
    val trace = AndroidPerfTrace()
    val open = OpenBackup(documents, trace = trace)
    val store = services.backup.snapshots ?: SnapshotStore.forContext(context)
    val snapshots = Snapshots(store, services.session::snapshotKeyCopy)
    val order = SortPreference(services.listPrefs::currentSortMode, services.listPrefs::setSortMode)
    val import = ImportBackup(repository, snapshots, order, appVersion(context))
    return ImportSteps(
        readHeader = open::readHeader,
        fileInfo = { withContext(Dispatchers.IO) { documents.info(it) } },
        open = open::open,
        apply = { backup -> trace.section(BackupTraces.IMPORT) { import.apply(backup) } },
        currentEntries = { repository.observeLiveCount().first() },
    )
}

/**
 * "Batalkan import terakhir" of Settings (REQ-30). When it succeeded, the list is shown again with "Import dibatalkan"
 * under [VAULT_REPLACED_KEY], as after an import (ADR-31).
 */
@Composable
internal fun undoImportModel(
    nav: NavController,
    services: VaultServices,
    entries: Lazy<EntryRepository>,
): UndoImportViewModel {
    val context = LocalContext.current.applicationContext
    val vm =
        viewModel {
            val store = services.backup.snapshots ?: SnapshotStore.forContext(context)
            val snapshots = Snapshots(store, services.session::snapshotKeyCopy)
            val order = SortPreference(services.listPrefs::currentSortMode, services.listPrefs::setSortMode)
            val undo = UndoImport(entries.value, snapshots, order)
            UndoImportViewModel(createdAt = { withContext(Dispatchers.IO) { store.createdAt() } }, undo = undo::invoke)
        }
    LaunchedEffect(vm.done) {
        if (!vm.done) return@LaunchedEffect
        nav.getBackStackEntry(VaultRoutes.LIST).savedStateHandle[VAULT_REPLACED_KEY] = ListNotice.ImportUndone.name
        nav.popBackStack(VaultRoutes.LIST, inclusive = false)
    }
    return vm
}

/** The vault was replaced elsewhere: the list drops its Urungkan offers and select mode, and says so (ADR-31). */
@Composable
internal fun VaultReplaced(
    handle: SavedStateHandle,
    vm: EntryListViewModel,
) {
    val replaced by handle.getStateFlow<String?>(VAULT_REPLACED_KEY, null).collectAsStateWithLifecycle()
    LaunchedEffect(replaced) {
        val name = replaced ?: return@LaunchedEffect
        handle.remove<String>(VAULT_REPLACED_KEY)
        vm.vaultReplaced(ListNotice.valueOf(name))
    }
}
