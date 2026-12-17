package io.github.andrealfabet.stored.data.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.Query
import androidx.room.Transaction
import io.github.andrealfabet.stored.data.entity.EntryEntity
import io.github.andrealfabet.stored.data.entity.EntryVersionEntity
import kotlinx.coroutines.flow.Flow

/** Base DAO for spec 1. Spec 2 (vault-entries) adds the list, edit, delete and reorder queries. */
@Dao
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

    /** Live entries; drives the empty-vault screen (REQ-1.7). */
    @Query("SELECT COUNT(*) FROM entries WHERE deleted_at IS NULL")
    fun observeLiveCount(): Flow<Int>

    @Query("SELECT * FROM entry_versions WHERE entry_id = :entryId ORDER BY version_no")
    suspend fun versionsOf(entryId: String): List<EntryVersionEntity>
}
