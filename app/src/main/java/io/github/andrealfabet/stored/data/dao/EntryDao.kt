package io.github.andrealfabet.stored.data.dao

import androidx.room.ColumnInfo
import androidx.room.Dao
import androidx.room.Insert
import androidx.room.Query
import androidx.room.Transaction
import io.github.andrealfabet.stored.data.entity.EntryEntity
import io.github.andrealfabet.stored.data.entity.EntryVersionEntity
import kotlinx.coroutines.flow.Flow

/**
 * One list row (spec 2 design.md section 5): the current version's visible fields, never the password columns
 * (REQ-11.4). [changedAt] is the current version's `created_at`, used by the "Terakhir diubah" order.
 */
data class EntryRowProjection(
    @ColumnInfo(name = "id") val id: String,
    @ColumnInfo(name = "sort_index") val sortIndex: Long,
    @ColumnInfo(name = "title") val title: String,
    @ColumnInfo(name = "url") val url: String?,
    @ColumnInfo(name = "username") val username: String?,
    @ColumnInfo(name = "changed_at") val changedAt: Long,
)

data class SortIndexRow(
    @ColumnInfo(name = "id") val id: String,
    @ColumnInfo(name = "sort_index") val sortIndex: Long,
)

/** One version for the history screen, without the password columns (spec 3 design.md section 4). */
data class VersionProjection(
    @ColumnInfo(name = "id") val id: String,
    @ColumnInfo(name = "version_no") val versionNo: Int,
    @ColumnInfo(name = "title") val title: String,
    @ColumnInfo(name = "url") val url: String?,
    @ColumnInfo(name = "username") val username: String?,
    @ColumnInfo(name = "created_at") val createdAt: Long,
    @ColumnInfo(name = "change_note") val changeNote: String?,
)

/** The encrypted password of one version, for comparing versions (spec 3 ADR-20). */
class VersionSecret(
    @ColumnInfo(name = "id") val id: String,
    @ColumnInfo(name = "version_no") val versionNo: Int,
    @ColumnInfo(name = "password_ct") val passwordCt: ByteArray,
    @ColumnInfo(name = "password_nonce") val passwordNonce: ByteArray,
)

@Dao
@Suppress("TooManyFunctions") // Room maps one query to one function; spec 2 needs one per list operation.
interface EntryDao {
    @Insert
    suspend fun insertEntry(entry: EntryEntity)

    @Insert
    suspend fun insertVersion(version: EntryVersionEntity)

    /** Writes a new entry and its first version in one transaction. */
    @Transaction
    suspend fun insertWithFirstVersion(
        entry: EntryEntity,
        version: EntryVersionEntity,
    ) {
        insertEntry(entry)
        insertVersion(version)
    }

    /**
     * Inserts a new entry above every other in manual order (REQ-13.14) with its version 1, in one transaction.
     * [entry]'s `sort_index` is replaced; [version]'s `version_no` must be 1.
     */
    @Transaction
    suspend fun insertNewOnTop(
        entry: EntryEntity,
        version: EntryVersionEntity,
    ) {
        require(version.versionNo == 1 && version.entryId == entry.id && entry.currentVersionId == version.id)
        val top = minSortIndex()?.let { it - 1 } ?: 0L
        insertWithFirstVersion(entry.copy(sortIndex = top), version)
    }

    /**
     * Appends [version] as the entry's next version and points the entry at it, in one transaction
     * (REQ-13.8, REQ-20.3, REQ-20.4). [version]'s `version_no` is ignored and set to the current maximum + 1.
     * Returns the number written. Fails if the entry does not exist or is marked deleted.
     */
    @Transaction
    suspend fun appendVersion(version: EntryVersionEntity): Int {
        val next = checkNotNull(maxVersionNo(version.entryId)) { "No such entry" } + 1
        insertVersion(version.copy(versionNo = next))
        check(pointLiveEntryTo(version.entryId, version.id) == 1) { "No such live entry" }
        return next
    }

    @Query("SELECT * FROM entries WHERE deleted_at IS NULL ORDER BY sort_index, id")
    suspend fun liveEntries(): List<EntryEntity>

    @Query(
        """
        SELECT v.* FROM entry_versions v JOIN entries e ON e.id = v.entry_id
        WHERE e.deleted_at IS NULL ORDER BY v.entry_id, v.version_no
        """,
    )
    suspend fun liveVersions(): List<EntryVersionEntity>

    /** Every live entry and all its versions, read together so a write in between cannot split them (REQ-26.9). */
    @Transaction
    suspend fun liveVault(): Pair<List<EntryEntity>, List<EntryVersionEntity>> = liveEntries() to liveVersions()

    @Query("DELETE FROM entry_versions")
    suspend fun deleteAllVersions()

    @Query("DELETE FROM entries")
    suspend fun deleteAllEntries()

    @Insert
    suspend fun insertEntries(entries: List<EntryEntity>)

    @Insert
    suspend fun insertVersions(versions: List<EntryVersionEntity>)

    /**
     * Replaces the whole vault, entries marked deleted included, in one transaction (REQ-29.4, ADR-28). Any failure,
     * such as a duplicate id, rolls everything back (REQ-29.5).
     */
    @Transaction
    suspend fun replaceAll(
        entries: List<EntryEntity>,
        versions: List<EntryVersionEntity>,
    ) {
        deleteAllVersions()
        deleteAllEntries()
        insertEntries(entries)
        insertVersions(versions)
    }

    @Query(
        """
        SELECT e.id AS id, e.sort_index AS sort_index, v.title AS title, v.url AS url, v.username AS username,
               v.created_at AS changed_at
        FROM entries e JOIN entry_versions v ON v.id = e.current_version_id
        WHERE e.deleted_at IS NULL
        """,
    )
    fun observeRows(): Flow<List<EntryRowProjection>>

    /** The current version of a live entry, with its ciphertext, or null. */
    @Query(
        """
        SELECT v.* FROM entries e JOIN entry_versions v ON v.id = e.current_version_id
        WHERE e.id = :entryId AND e.deleted_at IS NULL
        """,
    )
    suspend fun currentVersion(entryId: String): EntryVersionEntity?

    @Query("SELECT MAX(version_no) FROM entry_versions WHERE entry_id = :entryId")
    suspend fun maxVersionNo(entryId: String): Int?

    @Query("SELECT MIN(sort_index) FROM entries")
    suspend fun minSortIndex(): Long?

    @Query("UPDATE entries SET current_version_id = :versionId WHERE id = :entryId AND deleted_at IS NULL")
    suspend fun pointLiveEntryTo(
        entryId: String,
        versionId: String,
    ): Int

    /** Marks live entries deleted (REQ-16.2, REQ-17.5). Returns how many were marked. */
    @Query("UPDATE entries SET deleted_at = :now WHERE id IN (:ids) AND deleted_at IS NULL")
    suspend fun softDelete(
        ids: List<String>,
        now: Long,
    ): Int

    /** Undo: clears the mark; no version is written (REQ-16.4). */
    @Query("UPDATE entries SET deleted_at = NULL WHERE id IN (:ids)")
    suspend fun restore(ids: List<String>): Int

    @Query(
        """
        DELETE FROM entry_versions
        WHERE entry_id IN (SELECT id FROM entries WHERE id IN (:ids) AND deleted_at IS NOT NULL)
        """,
    )
    suspend fun deleteVersionsOfMarked(ids: List<String>)

    @Query("DELETE FROM entries WHERE id IN (:ids) AND deleted_at IS NOT NULL")
    suspend fun deleteMarked(ids: List<String>): Int

    /**
     * Deletes for good those of [ids] that are still marked deleted, with all their versions (REQ-16.5). An entry
     * restored meanwhile is left alone. Returns how many entries were deleted.
     */
    @Transaction
    suspend fun purge(ids: List<String>): Int {
        deleteVersionsOfMarked(ids)
        return deleteMarked(ids)
    }

    /** Manual order of every entry, marked ones included, for undo snapshots (REQ-18.7). */
    @Query("SELECT id, sort_index FROM entries")
    suspend fun sortIndexes(): List<SortIndexRow>

    @Query("UPDATE entries SET sort_index = :sortIndex WHERE id = :id")
    suspend fun setSortIndex(
        id: String,
        sortIndex: Long,
    ): Int

    /** Writes [indexes] in one transaction (undo of an order change). Ids that no longer exist are skipped. */
    @Transaction
    suspend fun setSortIndexes(indexes: Map<String, Long>) {
        for ((id, index) in indexes) setSortIndex(id, index)
    }

    /**
     * Renumbers [orderedIds] to 0..n-1 in one transaction, writing only rows whose value changes (REQ-18.6).
     * Every id must be a live entry, else nothing is written. Versions are not touched (REQ-18.10).
     * Returns how many rows changed.
     */
    @Transaction
    suspend fun applyManualOrder(orderedIds: List<String>): Int {
        require(orderedIds.toSet().size == orderedIds.size) { "Duplicate id" }
        val current = liveSortIndexes().associate { it.id to it.sortIndex }
        require(orderedIds.all { it in current }) { "Not a live entry" }
        var changed = 0
        orderedIds.forEachIndexed { position, id ->
            val target = position.toLong()
            if (current.getValue(id) != target) {
                setSortIndex(id, target)
                changed++
            }
        }
        return changed
    }

    @Query("SELECT id, sort_index FROM entries WHERE deleted_at IS NULL")
    suspend fun liveSortIndexes(): List<SortIndexRow>

    /** Live entries; drives the empty-vault screen (REQ-11.2). */
    @Query("SELECT COUNT(*) FROM entries WHERE deleted_at IS NULL")
    fun observeLiveCount(): Flow<Int>

    @Query("SELECT * FROM entry_versions WHERE entry_id = :entryId ORDER BY version_no")
    suspend fun versionsOf(entryId: String): List<EntryVersionEntity>

    /**
     * Every version of a live entry, newest first, without ciphertext (REQ-22.3, REQ-23.1). Emits again on writes,
     * and an empty list once the entry is deleted (REQ-22.5).
     */
    @Query(
        """
        SELECT v.id, v.version_no, v.title, v.url, v.username, v.created_at, v.change_note
        FROM entry_versions v JOIN entries e ON e.id = v.entry_id
        WHERE v.entry_id = :entryId AND e.deleted_at IS NULL ORDER BY v.version_no DESC
        """,
    )
    fun observeVersions(entryId: String): Flow<List<VersionProjection>>

    /** The encrypted password of every version, oldest first (REQ-23.6). */
    @Query(
        """
        SELECT id, version_no, password_ct, password_nonce FROM entry_versions
        WHERE entry_id = :entryId ORDER BY version_no
        """,
    )
    suspend fun versionSecrets(entryId: String): List<VersionSecret>

    /** One version by its number (REQ-24.2). */
    @Query("SELECT * FROM entry_versions WHERE entry_id = :entryId AND version_no = :versionNo")
    suspend fun version(
        entryId: String,
        versionNo: Int,
    ): EntryVersionEntity?
}
