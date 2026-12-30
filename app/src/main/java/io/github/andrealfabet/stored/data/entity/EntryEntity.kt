package io.github.andrealfabet.stored.data.entity

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey

/**
 * One vault entry (design.md section 5). The visible fields live in [EntryVersionEntity];
 * [sortIndex] is the manual order and is not versioned (STR-3).
 */
@Entity(
    tableName = "entries",
    indices = [Index(value = ["sort_index"], name = "index_entries_sort_index")],
)
data class EntryEntity(
    @PrimaryKey
    @ColumnInfo(name = "id")
    val id: String,
    @ColumnInfo(name = "current_version_id")
    val currentVersionId: String,
    @ColumnInfo(name = "sort_index", defaultValue = "0")
    val sortIndex: Long = 0,
    @ColumnInfo(name = "created_at")
    val createdAt: Long,
    /** Soft delete for undo; null while the entry is live. */
    @ColumnInfo(name = "deleted_at")
    val deletedAt: Long? = null,
)
