package io.github.andrealfabet.stored.data

import io.github.andrealfabet.stored.crypto.AuthenticationFailedException
import io.github.andrealfabet.stored.data.backup.BackupEntry
import io.github.andrealfabet.stored.data.backup.BackupVersion
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.map

/**
 * [EntryVersions] in memory, for use case and ViewModel tests. Keeps every version (fields and a copy of the
 * password) per entry, and counts writes. [tampered] ids fail decryption like a modified ciphertext would.
 */
class FakeEntryVersions : EntryVersions {
    private companion object {
        var nextVersionId = 1
    }

    class Version(
        val fields: EntryFields,
        val password: CharArray,
        val versionNo: Int,
        val at: Long,
        val changeNote: String? = null,
        val id: String = "v-${'$'}{nextVersionId++}",
    )

    val versions = mutableMapOf<String, MutableList<Version>>()

    /** Manual order per entry, as exported and replaced; entries created here have none (0). */
    val sortIndexes = mutableMapOf<String, Long>()
    val tampered = mutableSetOf<String>()

    /** Single versions that fail decryption, as entry id to version number. */
    val tamperedVersions = mutableSetOf<Pair<String, Int>>()
    var locked = false
    var writes = 0
        private set

    /** Every array [decryptCurrent] handed out, so tests can check the caller wiped it. */
    val handedOut = mutableListOf<CharArray>()

    private var nextId = 1

    /** Bumped on every write, so [observeVersions] emits again like Room does. */
    private val changed = MutableStateFlow(0)
    private var clock = 1_000L

    override suspend fun create(
        fields: EntryFields,
        password: CharArray,
    ): String {
        if (locked) throw VaultLockedException()
        val id = "entry-${nextId++}"
        versions[id] = mutableListOf(Version(fields, password.copyOf(), 1, clock++))
        writes++
        changed.value++
        return id
    }

    override suspend fun newVersion(
        entryId: String,
        fields: EntryFields,
        password: CharArray,
        changeNote: String?,
    ): Int {
        if (locked) throw VaultLockedException()
        val list = checkNotNull(versions[entryId]) { "No such live entry" }
        val no = list.last().versionNo + 1
        list += Version(fields, password.copyOf(), no, clock++, changeNote)
        writes++
        changed.value++
        return no
    }

    /** Drops an entry with all its versions, as a delete does to what [observeVersions] sees. */
    fun delete(entryId: String) {
        versions.remove(entryId)
        changed.value++
    }

    override suspend fun currentInfo(entryId: String): CurrentVersionInfo? =
        versions[entryId]?.last()?.let { CurrentVersionInfo(entryId, it.fields, it.versionNo, it.at) }

    override suspend fun decryptCurrent(entryId: String): CharArray? {
        if (locked) throw VaultLockedException()
        val current = versions[entryId]?.last() ?: return null
        if (entryId in tampered || (entryId to current.versionNo) in tamperedVersions) {
            throw AuthenticationFailedException()
        }
        return current.password.copyOf().also { handedOut += it }
    }

    override fun observeVersions(entryId: String): Flow<List<VersionInfo>> =
        changed.map { versions[entryId].orEmpty().reversed().map { it.info() } }

    override suspend fun version(
        entryId: String,
        versionNo: Int,
    ): VersionInfo? = versions[entryId]?.firstOrNull { it.versionNo == versionNo }?.info()

    override suspend fun decryptVersion(
        entryId: String,
        versionNo: Int,
    ): CharArray? {
        if (locked) throw VaultLockedException()
        val version = versions[entryId]?.firstOrNull { it.versionNo == versionNo } ?: return null
        if (entryId in tampered || (entryId to versionNo) in tamperedVersions) throw AuthenticationFailedException()
        return version.password.copyOf().also { handedOut += it }
    }

    private fun Version.info() = VersionInfo(id, versionNo, fields, at, changeNote)

    override suspend fun passwordChanges(entryId: String): Map<Int, PasswordState> {
        if (locked) throw VaultLockedException()
        return comparePasswords(versions[entryId].orEmpty(), { it.versionNo }) { version ->
            if (entryId in tampered || (entryId to version.versionNo) in tamperedVersions) {
                throw AuthenticationFailedException()
            }
            version.password.copyOf().also { handedOut += it }
        }
    }

    override suspend fun exportAll(): List<BackupEntry> {
        if (locked) throw VaultLockedException()
        return versions.map { (entryId, list) ->
            val exported =
                list.map { v ->
                    if (entryId in tampered || (entryId to v.versionNo) in tamperedVersions) {
                        throw UnreadableEntryException()
                    }
                    BackupVersion(v.id, v.versionNo, v.at, v.fields, String(v.password).toByteArray(), v.changeNote)
                }
            BackupEntry(entryId, list.first().at, sortIndexes[entryId] ?: 0L, exported)
        }
    }

    override suspend fun replaceAll(entries: List<BackupEntry>) {
        if (locked) throw VaultLockedException()
        versions.clear()
        sortIndexes.clear()
        for (entry in entries) {
            versions[entry.id] =
                entry.versions
                    .map { v ->
                        val password = String(v.password).toCharArray()
                        Version(v.fields, password, v.versionNo, v.createdAt, v.changeNote, v.id)
                    }
                    .toMutableList()
            sortIndexes[entry.id] = entry.sortIndex
        }
        writes++
        changed.value++
    }
}
