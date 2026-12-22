package io.github.andrealfabet.stored.security

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import io.github.andrealfabet.stored.crypto.AndroidKeystoreKeys
import io.github.andrealfabet.stored.crypto.Argon2Params
import io.github.andrealfabet.stored.crypto.KeyHierarchy
import io.github.andrealfabet.stored.data.DataStoreListPrefs
import io.github.andrealfabet.stored.data.DataStoreSecurityPrefs
import io.github.andrealfabet.stored.data.KeyBlob
import io.github.andrealfabet.stored.data.KeyBlobRead
import io.github.andrealfabet.stored.data.KeyBlobStore
import io.github.andrealfabet.stored.data.RoomVaultDatabaseFile
import io.github.andrealfabet.stored.data.StoredDatabase
import io.github.andrealfabet.stored.data.VaultStorage
import io.github.andrealfabet.stored.data.backup.SnapshotStore
import io.github.andrealfabet.stored.domain.SortMode
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File

/** REQ-1.8, REQ-6.5, REQ-9.6 against the real Keystore, SQLCipher and DataStore. */
@RunWith(AndroidJUnit4::class)
class SessionManagerDeviceTest {
    private val context: Context = ApplicationProvider.getApplicationContext()
    private val dbName = "stored-session-test.db"
    private val keystore =
        AndroidKeystoreKeys(preferStrongBox = false, aliasPrefix = "stored-session-test", bioRequiresAuth = false)
    private val hierarchy = KeyHierarchy(keystore, calibrate = { Argon2Params(memoryKiB = 1024, iterations = 1) })
    private val blobDir = File(context.noBackupFilesDir, "vault-session-test")
    private val prefsFile = File(context.cacheDir, "session_test.preferences_pb")
    private val listPrefsFile = File(context.cacheDir, "session_list_test.preferences_pb")

    // One DataStore per file per process: each test gets its own scope and closes it in tearDown.
    private lateinit var scope: CoroutineScope
    private lateinit var storage: VaultStorage

    private fun newSession(): SessionManager {
        val limiter = AttemptLimiter(storage.prefs, AndroidMonotonicClock(context))
        return SessionManager(hierarchy, storage, limiter)
    }

    private fun pin() = "482913".toCharArray()

    @Before
    fun setUp() {
        scope = CoroutineScope(Dispatchers.IO + SupervisorJob())
        storage =
            VaultStorage(
                KeyBlobStore(blobDir),
                RoomVaultDatabaseFile(context, dbName),
                keystore,
                DataStoreSecurityPrefs.create(prefsFile, scope),
                DataStoreListPrefs.create(listPrefsFile, scope),
                SnapshotStore(blobDir),
            )
        runBlocking { storage.eraseAll() }
    }

    @After
    fun tearDown() {
        runBlocking { storage.eraseAll() }
        scope.cancel()
        prefsFile.delete()
        listPrefsFile.delete()
        blobDir.deleteRecursively()
    }

    @Test
    fun interruptedSetupLeavesNothingAfterNextStart() =
        runBlocking {
            // State of a process killed after the database was created but before setupComplete was written.
            val created = hierarchy.createVault(pin())
            storage.blobs.write(KeyBlob(setupComplete = false, pin = created.pin))
            StoredDatabase.open(context, created.keys.dbKey, dbName).close()
            created.keys.wipe()
            assertTrue(context.getDatabasePath(dbName).exists())
            assertTrue(keystore.hasPinKey())

            val session = newSession()
            session.start()

            assertEquals(SessionState.NoVault, session.state.value)
            assertEquals(KeyBlobRead.Missing, storage.blobs.read())
            assertFalse(context.getDatabasePath(dbName).exists())
            assertFalse(keystore.hasPinKey())
        }

    @Test
    fun lockClosesTheRealDatabase() =
        runBlocking {
            val session = newSession()
            session.start()
            session.createVault(pin())
            val db = session.database
            assertTrue(db.isOpen)
            session.lock()
            assertFalse(db.isOpen)
            assertEquals(SessionState.Locked, session.state.value)
            assertEquals(UnlockResult.Success, session.unlockWithPin(pin()))
            assertTrue(session.database.isOpen)
            session.lock()
        }

    @Test
    fun softDeletedEntryIsPurgedOnLock() =
        runBlocking {
            val session = newSession()
            session.start()
            session.createVault(pin())
            insertEntry(session, "gone", deleted = true)
            insertEntry(session, "live", deleted = false)

            session.lock()

            assertEquals(UnlockResult.Success, session.unlockWithPin(pin()))
            assertEquals(listOf("live"), entryIds(session))
            assertEquals(listOf("live-v1"), versionIds(session))
            session.lock()
        }

    private fun insertEntry(
        session: SessionManager,
        id: String,
        deleted: Boolean,
    ) {
        val sql = session.database.openHelper.writableDatabase
        sql.execSQL(
            "INSERT INTO entries (id, current_version_id, sort_index, created_at, deleted_at) VALUES (?, ?, 0, 1, ?)",
            arrayOf<Any?>(id, "$id-v1", if (deleted) 2L else null),
        )
        sql.execSQL(
            "INSERT INTO entry_versions (id, entry_id, version_no, title, password_ct, password_nonce, created_at) " +
                "VALUES (?, ?, 1, 'Email', x'01', x'000000000000000000000000', 1)",
            arrayOf("$id-v1", id),
        )
    }

    private fun entryIds(session: SessionManager) = ids(session, "SELECT id FROM entries ORDER BY id")

    private fun versionIds(session: SessionManager) = ids(session, "SELECT id FROM entry_versions ORDER BY id")

    private fun ids(
        session: SessionManager,
        query: String,
    ): List<String> =
        session.database.openHelper.writableDatabase.query(query).use { c ->
            buildList { while (c.moveToNext()) add(c.getString(0)) }
        }

    @Test
    fun afterWipeNextStartIsOnboarding() =
        runBlocking {
            val session = newSession()
            session.start()
            session.createVault(pin())
            storage.listPrefs.setSortMode(SortMode.MANUAL)
            session.wipeVault()
            assertEquals(SortMode.DEFAULT, storage.listPrefs.currentSortMode())
            assertEquals(SessionState.NoVault, session.state.value)

            val restarted = newSession()
            restarted.start()
            assertEquals(SessionState.NoVault, restarted.state.value)
            assertFalse(context.getDatabasePath(dbName).exists())
            assertFalse(keystore.hasPinKey())
        }
}
