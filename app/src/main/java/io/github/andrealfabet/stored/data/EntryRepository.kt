package io.github.andrealfabet.stored.data

import io.github.andrealfabet.stored.crypto.AuthenticationFailedException
import io.github.andrealfabet.stored.crypto.EntryCipher
import io.github.andrealfabet.stored.crypto.SealedBox
import io.github.andrealfabet.stored.data.backup.BackupEntry
import io.github.andrealfabet.stored.data.backup.BackupVersion
import io.github.andrealfabet.stored.data.dao.EntryDao
import io.github.andrealfabet.stored.data.dao.EntryRowProjection
import io.github.andrealfabet.stored.data.dao.VersionProjection
import io.github.andrealfabet.stored.data.entity.EntryEntity
import io.github.andrealfabet.stored.data.entity.EntryVersionEntity
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withContext
import java.util.UUID

/** The visible, non-secret fields of one version, already normalised by the caller (task 18.6). */
data class EntryFields(
    val title: String,
    val url: String?,
    val username: String?,
)

/** What the edit form shows about the current version, without the password (REQ-13.2, REQ-13.11). */
data class CurrentVersionInfo(
    val entryId: String,
    val fields: EntryFields,
    val versionNo: Int,
    val changedAt: Long,
)

/**
 * One version as the history shows it (spec 3): its fields and when it was written, never the password.
 * [changeNote] is written by the system only, e.g. `restored:3` (spec 3 ADR-21).
 */
data class VersionInfo(
    val versionId: String,
    val versionNo: Int,
    val fields: EntryFields,
    val createdAt: Long,
    val changeNote: String?,
)

/**
 * The version operations the use cases need (task 18.6), so they can be tested without Room.
 * [EntryRepository] is the real one.
 */
interface EntryVersions {
    suspend fun create(
        fields: EntryFields,
        password: CharArray,
    ): String

    /** Appends a version; [changeNote] marks where it came from, e.g. a restore (spec 3 ADR-21). */
    suspend fun newVersion(
        entryId: String,
        fields: EntryFields,
        password: CharArray,
        changeNote: String? = null,
    ): Int

    suspend fun currentInfo(entryId: String): CurrentVersionInfo?

    suspend fun decryptCurrent(entryId: String): CharArray?

    /** Every version of an entry, newest first, emitting again after each write (REQ-22.3). */
    fun observeVersions(entryId: String): Flow<List<VersionInfo>>

    /** Version [versionNo] of an entry, or null if there is none. */
    suspend fun version(
        entryId: String,
        versionNo: Int,
    ): VersionInfo?

    /** Decrypts the password of version [versionNo]; null if there is no such version. The caller wipes it. */
    suspend fun decryptVersion(
        entryId: String,
        versionNo: Int,
    ): CharArray?

    /**
     * Whether each version's password differs from the version before it, by version number (spec 3 ADR-20).
     * Only the outcome leaves; no password does. Throws [VaultLockedException] when locked.
     */
    suspend fun passwordChanges(entryId: String): Map<Int, PasswordState>

    /**
     * Every live entry with all versions and their passwords as UTF-8 bytes, for a backup or the snapshot
     * (REQ-26.9). The caller wipes them. Throws [UnreadableEntryException] when any password fails to decrypt
     * (REQ-26.11) and [VaultLockedException] when locked.
     */
    suspend fun exportAll(): List<BackupEntry>

    /** Replaces the whole vault with [entries] in one transaction (REQ-29.4, REQ-29.5). [entries] is not changed. */
    suspend fun replaceAll(entries: List<BackupEntry>)
}

/** A password could not be decrypted while exporting; nothing is exported (REQ-26.11). */
class UnreadableEntryException : IllegalStateException("A password could not be read")

/** The vault is locked: there is no fieldKey to encrypt or decrypt with. */
class VaultLockedException : IllegalStateException("Vault is locked")

/**
 * The only way into the entry tables (spec 2 design.md section 2). Lives in the vault branch, so it is dropped
 * on lock together with the ViewModels that use it.
 *
 * Passwords: [create] and [newVersion] encrypt the caller's [CharArray] (the caller still owns and wipes it);
 * [decryptCurrent] returns a fresh [CharArray] the caller must wipe. Each operation takes its own copy of fieldKey
 * from [fieldKeyCopy] and zero-fills it when done (ADR-18).
 */
@Suppress("TooManyFunctions") // The single gateway to the entry tables: one function per operation.
class EntryRepository(
    private val dao: EntryDao,
    private val fieldKeyCopy: () -> ByteArray?,
    private val cipher: EntryCipher = EntryCipher(),
    private val now: () -> Long = System::currentTimeMillis,
    private val newId: () -> String = { UUID.randomUUID().toString() },
    private val crypto: CoroutineDispatcher = Dispatchers.Default,
) : EntryVersions {
    /** Live entries as list rows, without any password column (REQ-11.4, REQ-11.6). */
    fun observeRows(): Flow<List<EntryRowProjection>> = dao.observeRows()

    fun observeLiveCount(): Flow<Int> = dao.observeLiveCount()

    /** Creates an entry and its version 1, placed first in manual order. Returns the new entry id. */
    override suspend fun create(
        fields: EntryFields,
        password: CharArray,
    ): String {
        val entryId = newId()
        val versionId = newId()
        val box = seal(entryId, versionId, password)
        val at = now()
        dao.insertNewOnTop(
            EntryEntity(id = entryId, currentVersionId = versionId, createdAt = at),
            versionRow(entryId, versionId, fields, box, at),
        )
        return entryId
    }

    /** Appends a new version to a live entry; older versions are never touched. Returns its number. */
    override suspend fun newVersion(
        entryId: String,
        fields: EntryFields,
        password: CharArray,
        changeNote: String?,
    ): Int {
        val versionId = newId()
        val box = seal(entryId, versionId, password)
        // version_no is replaced inside the DAO transaction.
        return dao.appendVersion(versionRow(entryId, versionId, fields, box, now()).copy(changeNote = changeNote))
    }

    /** Marks entries deleted; they leave the list but can still be restored (REQ-16.2, REQ-17.5). */
    suspend fun softDelete(ids: List<String>): Int = dao.softDelete(ids, now())

    /** Undo of [softDelete]; the entries come back where they were, with no new version (REQ-16.4). */
    suspend fun restore(ids: List<String>): Int = dao.restore(ids)

    /** Deletes for good those of [ids] still marked deleted (REQ-16.5, REQ-16.6). */
    suspend fun purge(ids: List<String>): Int = dao.purge(ids)

    /** Writes the manual order shown after a drag, in one transaction (REQ-18.6). Returns rows changed. */
    suspend fun applyManualOrder(orderedIds: List<String>): Int = dao.applyManualOrder(orderedIds)

    /** Snapshot of the manual order, for "Urungkan" after a first drag (REQ-18.7). */
    suspend fun sortIndexes(): Map<String, Long> = dao.sortIndexes().associate { it.id to it.sortIndex }

    /** Puts a [sortIndexes] snapshot back in one transaction. */
    suspend fun restoreSortIndexes(snapshot: Map<String, Long>) = dao.setSortIndexes(snapshot)

    /** Fields and version info of a live entry's current version, or null if there is none. */
    override suspend fun currentInfo(entryId: String): CurrentVersionInfo? =
        dao.currentVersion(entryId)?.let {
            CurrentVersionInfo(it.entryId, EntryFields(it.title, it.url, it.username), it.versionNo, it.createdAt)
        }

    /**
     * Decrypts the current password of a live entry (REQ-14.1). Returns null if the entry is gone; throws
     * [io.github.andrealfabet.stored.crypto.AuthenticationFailedException] for a tampered value and
     * [VaultLockedException] when locked.
     */
    override suspend fun decryptCurrent(entryId: String): CharArray? {
        val current = dao.currentVersion(entryId) ?: return null
        return withFieldKey { key ->
            cipher.open(key, current.entryId, current.id, SealedBox(current.passwordNonce, current.passwordCt))
        }
    }

    override fun observeVersions(entryId: String): Flow<List<VersionInfo>> =
        dao.observeVersions(entryId).map { rows -> rows.map { it.toInfo() } }

    override suspend fun version(
        entryId: String,
        versionNo: Int,
    ): VersionInfo? =
        dao.version(entryId, versionNo)?.let { row ->
            val fields = EntryFields(row.title, row.url, row.username)
            VersionInfo(row.id, row.versionNo, fields, row.createdAt, row.changeNote)
        }

    private fun VersionProjection.toInfo(): VersionInfo {
        val fields = EntryFields(title, url, username)
        return VersionInfo(id, versionNo, fields, createdAt, changeNote)
    }

    /**
     * Decrypts the password of version [versionNo] (REQ-24.3). Throws
     * [io.github.andrealfabet.stored.crypto.AuthenticationFailedException] for a tampered value and
     * [VaultLockedException] when locked.
     */
    override suspend fun decryptVersion(
        entryId: String,
        versionNo: Int,
    ): CharArray? {
        val row = dao.version(entryId, versionNo) ?: return null
        return withFieldKey { key ->
            cipher.open(key, row.entryId, row.id, SealedBox(row.passwordNonce, row.passwordCt))
        }
    }

    /**
     * ADR-20: one fieldKey copy for the whole history, every version decrypted oldest first and compared with the
     * last readable one before it, each password zero-filled right after.
     */
    override suspend fun passwordChanges(entryId: String): Map<Int, PasswordState> {
        val secrets = dao.versionSecrets(entryId)
        if (secrets.isEmpty()) return emptyMap()
        return withFieldKey { key ->
            comparePasswords(secrets, { it.versionNo }) { secret ->
                cipher.open(key, entryId, secret.id, SealedBox(secret.passwordNonce, secret.passwordCt))
            }
        }
    }

    override suspend fun exportAll(): List<BackupEntry> {
        val (entries, versions) = dao.liveVault()
        val byEntry = versions.groupBy { it.entryId }
        val out = mutableListOf<BackupVersion>()
        try {
            return withFieldKey { key ->
                entries.map { entry ->
                    val rows = byEntry[entry.id].orEmpty()
                    val exported = rows.map { row -> exportVersion(key, row).also { out += it } }
                    BackupEntry(entry.id, entry.createdAt, entry.sortIndex, exported)
                }
            }
        } catch (e: AuthenticationFailedException) {
            out.forEach { it.password.fill(0) }
            throw UnreadableEntryException().apply { initCause(e) }
        }
    }

    private fun exportVersion(
        key: ByteArray,
        row: EntryVersionEntity,
    ): BackupVersion {
        val chars = cipher.open(key, row.entryId, row.id, SealedBox(row.passwordNonce, row.passwordCt))
        val bytes =
            try {
                EntryCipher.withUtf8(chars) { it.copyOf() }
            } finally {
                chars.fill('\u0000')
            }
        val fields = EntryFields(row.title, row.url, row.username)
        return BackupVersion(row.id, row.versionNo, row.createdAt, fields, bytes, row.changeNote)
    }

    /** ADR-28: every password is encrypted again for this device before the short write transaction. */
    override suspend fun replaceAll(entries: List<BackupEntry>) {
        val versionRows =
            withFieldKey { key ->
                entries.flatMap { entry -> entry.versions.map { importVersion(key, entry.id, it) } }
            }
        val entryRows =
            entries.map { entry ->
                EntryEntity(entry.id, entry.versions.last().id, entry.sortIndex, entry.createdAt)
            }
        dao.replaceAll(entryRows, versionRows)
    }

    private fun importVersion(
        key: ByteArray,
        entryId: String,
        version: BackupVersion,
    ): EntryVersionEntity {
        val chars = EntryCipher.decodeAndWipe(version.password.copyOf())
        val box =
            try {
                cipher.seal(key, entryId, version.id, chars)
            } finally {
                chars.fill('\u0000')
            }
        return versionRow(entryId, version.id, version.fields, box, version.createdAt)
            .copy(versionNo = version.versionNo, changeNote = version.changeNote)
    }

    private suspend fun seal(
        entryId: String,
        versionId: String,
        password: CharArray,
    ): SealedBox = withFieldKey { key -> cipher.seal(key, entryId, versionId, password) }

    private suspend fun <T> withFieldKey(block: (ByteArray) -> T): T =
        withContext(crypto) {
            val key = fieldKeyCopy() ?: throw VaultLockedException()
            try {
                block(key)
            } finally {
                key.fill(0)
            }
        }

    /** A version row numbered 1; [EntryDao.appendVersion] renumbers it for later versions. */
    private fun versionRow(
        entryId: String,
        versionId: String,
        fields: EntryFields,
        box: SealedBox,
        at: Long,
    ) = EntryVersionEntity(
        id = versionId,
        entryId = entryId,
        versionNo = 1,
        title = fields.title,
        url = fields.url,
        username = fields.username,
        passwordCt = box.ciphertext,
        passwordNonce = box.nonce,
        createdAt = at,
    )
}
