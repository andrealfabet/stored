package io.github.andrealfabet.stored.domain

import io.github.andrealfabet.stored.data.EntryVersions
import io.github.andrealfabet.stored.data.backup.BackupPayload
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** The list order preference, read and written around a vault replacement (REQ-29.6). */
class SortPreference(
    val current: suspend () -> SortMode,
    val set: suspend (SortMode) -> Unit,
)

/** How "Ganti vault dengan backup" ended (REQ-29.3 to REQ-29.6). */
sealed interface ImportResult {
    data object Imported : ImportResult

    /** "Import dibatalkan: snapshot vault gagal dibuat.": nothing changed. */
    data object SnapshotFailed : ImportResult

    /** "Import gagal. Vault tidak berubah.": the transaction rolled back. */
    data object Failed : ImportResult
}

/**
 * Step 2 of import (REQ-29, spec 4 ADR-28): snapshot of the current vault first, then the whole vault replaced in
 * one transaction, then the list order of the backup. The opened backup is wiped whatever happens, so a failed
 * import means opening the file again.
 */
class ImportBackup(
    private val store: EntryVersions,
    private val snapshots: Snapshots,
    private val order: SortPreference,
    private val appVersion: String,
    private val now: () -> Long = System::currentTimeMillis,
    private val io: CoroutineDispatcher = Dispatchers.IO,
) {
    // A failed step is a result with a fixed message; no detail may be shown or logged.
    @Suppress("TooGenericExceptionCaught", "SwallowedException")
    suspend fun apply(backup: OpenedBackup): ImportResult =
        try {
            withContext(io) {
                if (!snapshotCurrentVault()) {
                    ImportResult.SnapshotFailed
                } else {
                    replaceVault(store, order, backup.payload)
                }
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            ImportResult.Failed
        } finally {
            backup.wipe()
        }

    @Suppress("TooGenericExceptionCaught", "SwallowedException")
    private suspend fun snapshotCurrentVault(): Boolean {
        var current: BackupPayload? = null
        return try {
            current = BackupPayload(now(), appVersion, order.current(), store.exportAll())
            snapshots.save(current)
            true
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            false
        } finally {
            current?.wipe()
        }
    }
}

/**
 * Replaces the vault with [payload] in one transaction and applies its list order (REQ-29.4 to REQ-29.6, ADR-28).
 * The order is written after the commit; if only that fails the vault is still right, so it is not an error.
 */
@Suppress("TooGenericExceptionCaught", "SwallowedException")
internal suspend fun replaceVault(
    store: EntryVersions,
    order: SortPreference,
    payload: BackupPayload,
): ImportResult {
    try {
        store.replaceAll(payload.entries)
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        return ImportResult.Failed
    }
    try {
        order.set(payload.sortMode)
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        // Accepted limitation of ADR-28: the entries are imported, only the list order stays as it was.
    }
    return ImportResult.Imported
}
