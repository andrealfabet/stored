package io.github.andrealfabet.stored.data

import android.content.Context
import io.github.andrealfabet.stored.crypto.KeystoreKeys
import io.github.andrealfabet.stored.data.backup.SnapshotStore
import java.io.Closeable

/** An open vault database; [close] closes it and zeroes the key copy SQLCipher holds. */
interface OpenVaultDatabase : Closeable {
    val db: StoredDatabase

    /**
     * Deletes for good every entry still marked deleted (`deleted_at` set) and all its versions, in one
     * transaction (spec 2 ADR-15, REQ-16.7). Synchronous: the session runs it right before [close] on lock,
     * which may be the main thread, and right after opening on unlock.
     */
    fun purgeSoftDeleted()
}

/** The database file. Abstracted so the session logic runs in JVM tests. */
interface VaultDatabaseFile {
    /** Opens or creates the database with [dbKey]; [dbKey] is not kept. */
    fun open(dbKey: ByteArray): OpenVaultDatabase

    fun delete()
}

class RoomVaultDatabaseFile(
    private val context: Context,
    private val name: String = StoredDatabase.NAME,
) : VaultDatabaseFile {
    override fun open(dbKey: ByteArray): OpenVaultDatabase = StoredDatabase.open(context, dbKey, name)

    override fun delete() {
        // Also removes the -wal, -shm and -journal files.
        context.deleteDatabase(name)
    }
}

/**
 * Everything on the device that belongs to one vault: keys.json, the database, the Keystore keys, the
 * security and list prefs, and the pre-import snapshot. [eraseAll] is the vault wipe (REQ-9.6) and the cleanup of
 * an unfinished setup (REQ-1.8).
 */
class VaultStorage(
    val blobs: KeyBlobStore,
    val database: VaultDatabaseFile,
    val keystore: KeystoreKeys,
    val prefs: SecurityPrefs,
    val listPrefs: ListPrefs,
    val snapshots: SnapshotStore,
) {
    /** keys.json goes first: without it nothing else can be opened, even if a later step fails. */
    suspend fun eraseAll() {
        blobs.wipe()
        database.delete()
        keystore.deleteAll()
        prefs.clear()
        listPrefs.clear()
        // The snapshot is a copy of the vault: it goes with it (REQ-30.5).
        snapshots.delete()
    }
}
