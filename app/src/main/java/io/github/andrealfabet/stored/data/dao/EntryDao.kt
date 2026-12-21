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

    /** Live entries; drives the empty-vault screen (REQ-11.2). */
    @Query("SELECT COUNT(*) FROM entries WHERE deleted_at IS NULL")
    fun observeLiveCount(): Flow<Int>

    @Query("SELECT * FROM entry_versions WHERE entry_id = :entryId ORDER BY version_no")
    suspend fun versionsOf(entryId: String): List<EntryVersionEntity>
}
