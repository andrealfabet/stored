package io.github.andrealfabet.stored.data.entity

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey

/**
 * One immutable version of an entry (design.md section 5). Versions are never updated; they go only when
 * their entry is deleted for good (ON DELETE CASCADE). The password is stored as AES-GCM ciphertext
 * under fieldKey ([passwordCt], [passwordNonce]), never in the clear.
 */
@Entity(
    tableName = "entry_versions",
    foreignKeys = [
        ForeignKey(
            entity = EntryEntity::class,
            parentColumns = ["id"],
            childColumns = ["entry_id"],
            onDelete = ForeignKey.CASCADE,
        ),
    ],
    indices = [
        Index(value = ["entry_id", "version_no"], unique = true, name = "index_entry_versions_entry_id_version_no"),
    ],
)
@Suppress("ArrayInDataClass") // Compared by id; content equality of ciphertext is not needed.
data class EntryVersionEntity(
    @PrimaryKey
    @ColumnInfo(name = "id")
    val id: String,
    @ColumnInfo(name = "entry_id")
    val entryId: String,
    @ColumnInfo(name = "version_no")
    val versionNo: Int,
    @ColumnInfo(name = "title")
    val title: String,
    @ColumnInfo(name = "url")
    val url: String? = null,
    @ColumnInfo(name = "username")
    val username: String? = null,
    @ColumnInfo(name = "password_ct", typeAffinity = ColumnInfo.BLOB)
    val passwordCt: ByteArray,
    @ColumnInfo(name = "password_nonce", typeAffinity = ColumnInfo.BLOB)
    val passwordNonce: ByteArray,
    @ColumnInfo(name = "created_at")
    val createdAt: Long,
    @ColumnInfo(name = "change_note")
    val changeNote: String? = null,
)
