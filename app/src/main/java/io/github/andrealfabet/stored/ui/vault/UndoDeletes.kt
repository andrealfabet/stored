package io.github.andrealfabet.stored.ui.vault

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/** How long "Urungkan" stays offered (REQ-16.2); a timer of our own, as Material only has 4 or 10 s (ADR-19). */
const val UNDO_MILLIS = 5_000L

/**
 * Entries deleted a moment ago that "Urungkan" can still bring back. [title] names a single entry for
 * "<judul> dihapus"; it is null when the title is not known.
 */
data class UndoDelete(
    val ids: List<String>,
    val title: String?,
)

/**
 * Soft delete with a 5 second "Urungkan" window (REQ-16.2 to REQ-16.6, ADR-15). Deleting marks the entries
 * deleted at once; Urungkan clears the mark; when the window ends, or the next delete replaces the snackbar, the
 * entries are purged. A lock drops this object with its ViewModel and SessionManager's `beforeClose` purges what
 * is left; the next unlock purges anything a dead process left behind (REQ-16.7).
 *
 * All database work runs one step at a time, so a purge never overtakes the soft delete it follows.
 */
class UndoDeletes(
    private val scope: CoroutineScope,
    private val entries: EntryAccess,
    private val titleOf: (String) -> String?,
) {
    private val current = MutableStateFlow<UndoDelete?>(null)

    /** The snackbar on screen, if any. */
    val state: StateFlow<UndoDelete?> = current

    private val steps = Mutex()
    private var timer: Job? = null

    /** Swipe right, or TalkBack's "Hapus" (REQ-16.2, REQ-16.9). */
    fun delete(ids: List<String>) = offerUndo(ids, softDeleteFirst = true)

    /** The edit form already soft-deleted [id] (task 20.4); the list offers Urungkan for it. */
    fun deletedElsewhere(id: String) = offerUndo(listOf(id), softDeleteFirst = false)

    /** "Urungkan" (REQ-16.4): back where it was, with no new version. */
    fun undo() {
        scope.launch {
            steps.withLock {
                val pending = current.value ?: return@withLock
                timer?.cancel()
                current.value = null
                quietly { entries.restore(pending.ids) }
            }
        }
    }

    /**
     * The vault was replaced (REQ-29.8): the offer ends with nothing restored or purged. The import already removed
     * the marked entries, and a purge of the same ids could only touch entries the import brought in.
     */
    fun drop() {
        timer?.cancel()
        current.value = null
    }

    private fun offerUndo(
        ids: List<String>,
        softDeleteFirst: Boolean,
    ) {
        scope.launch {
            steps.withLock {
                val previous = current.value
                // Already waiting for Urungkan: a repeated request must not purge it.
                if (previous != null && ids.all { it in previous.ids }) return@withLock
                if (softDeleteFirst && !quietly { entries.softDelete(ids) }) return@withLock
                timer?.cancel()
                current.value = UndoDelete(ids, ids.singleOrNull()?.let(titleOf))
                // REQ-16.6: the next delete ends the previous window for good.
                previous?.let { quietly { entries.purge(it.ids) } }
                timer = scope.launch { expireAfterWindow() }
            }
        }
    }

    private suspend fun expireAfterWindow() {
        delay(UNDO_MILLIS)
        steps.withLock {
            val pending = current.value ?: return@withLock
            current.value = null
            quietly { entries.purge(pending.ids) }
        }
    }
}

/**
 * Runs a database step; false if it failed. A failure means the vault locked meanwhile (closed database) or the
 * entry is already gone, and the lock or the next unlock purges what is left (ADR-15), so it is not reported.
 */
private suspend fun quietly(block: suspend () -> Unit): Boolean =
    try {
        block()
        true
    } catch (e: CancellationException) {
        throw e
    } catch (
        @Suppress("TooGenericExceptionCaught", "SwallowedException") e: Exception,
    ) {
        false
    }
