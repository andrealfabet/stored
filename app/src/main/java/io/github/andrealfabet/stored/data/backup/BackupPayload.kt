package io.github.andrealfabet.stored.data.backup

import io.github.andrealfabet.stored.data.EntryFields
import io.github.andrealfabet.stored.domain.SortMode

/**
 * What a `.stored` file or the snapshot holds (REQ-26.9): every live entry with all its versions, the list order
 * and when and by which app version it was made. Passwords are UTF-8 bytes, never `String` (ADR-24); [wipe] fills
 * them with zeros once the payload has been written or applied (REQ-27.6).
 */
class BackupPayload(
    val createdAt: Long,
    val appVersion: String,
    val sortMode: SortMode,
    val entries: List<BackupEntry>,
) {
    /** "Versi di riwayat" in the import summary (REQ-29.1). */
    val versionCount: Int get() = entries.sumOf { it.versions.size }

    fun wipe() {
        for (entry in entries) entry.versions.forEach { it.password.fill(0) }
    }
}

/** One entry; [versions] run from version 1 up, the last one being current. */
class BackupEntry(
    val id: String,
    val createdAt: Long,
    val sortIndex: Long,
    val versions: List<BackupVersion>,
)

/** One version of an entry. [password] is UTF-8 and owned by the payload, which wipes it. */
class BackupVersion(
    val id: String,
    val versionNo: Int,
    val createdAt: Long,
    val fields: EntryFields,
    val password: ByteArray,
    val changeNote: String?,
)
