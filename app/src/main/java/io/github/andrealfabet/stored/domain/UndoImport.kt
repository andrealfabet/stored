package io.github.andrealfabet.stored.domain

import io.github.andrealfabet.stored.data.EntryVersions
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** How "Kembalikan" ended (REQ-30.3, REQ-30.6). */
sealed interface UndoResult {
    /** "Import dibatalkan": the vault is back as it was before the import, and the snapshot is gone. */
    data object Undone : UndoResult

    /** "Snapshot tidak bisa dibuka.": nothing changed. */
    data object Unreadable : UndoResult

    /** "Vault belum dikembalikan. Coba lagi.": nothing changed, the snapshot is kept. */
    data object Failed : UndoResult
}

/**
 * "Batalkan import terakhir" (REQ-30.3): the snapshot replaces the vault with the same steps as an import, and is
 * deleted only once that succeeded. Its payload is wiped whatever happens.
 */
class UndoImport(
    private val store: EntryVersions,
    private val snapshots: Snapshots,
    private val order: SortPreference,
    private val io: CoroutineDispatcher = Dispatchers.IO,
) {
    @Suppress("TooGenericExceptionCaught", "SwallowedException")
    suspend operator fun invoke(): UndoResult =
        try {
            withContext(io) { undo() }
        } catch (e: CancellationException) {
            throw e
        } catch (e: SnapshotUnreadableException) {
            UndoResult.Unreadable
        } catch (e: Exception) {
            UndoResult.Failed
        }

    private suspend fun undo(): UndoResult {
        val payload = snapshots.open()
        try {
            if (replaceVault(store, order, payload) != ImportResult.Imported) return UndoResult.Failed
        } finally {
            payload.wipe()
        }
        snapshots.delete()
        return UndoResult.Undone
    }
}
