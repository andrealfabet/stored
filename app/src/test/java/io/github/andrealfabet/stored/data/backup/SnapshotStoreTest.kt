package io.github.andrealfabet.stored.data.backup

import io.github.andrealfabet.stored.crypto.AuthenticationFailedException
import io.github.andrealfabet.stored.security.TestVault
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import java.io.IOException

/** Task 28.5: the one pre-import snapshot and its key (REQ-30.4 to REQ-30.6, ADR-27). */
class SnapshotStoreTest {
    @get:Rule
    val tmp = TemporaryFolder()

    private val folder by lazy { File(tmp.root, "vault") }
    private val store by lazy { SnapshotStore(folder) }

    private fun names() = folder.list().orEmpty().sorted()

    @Test
    fun noSnapshotAtFirst() {
        assertNull(store.read())
        assertNull(store.createdAt())
    }

    @Test
    fun writeThenRead() {
        store.write(byteArrayOf(1, 2, 3))
        assertArrayEquals(byteArrayOf(1, 2, 3), store.read())
        assertNotNull(store.createdAt())
        assertEquals(listOf("snapshot.stored"), names())
    }

    @Test
    fun aNewSnapshotReplacesTheOldOne() {
        store.write(byteArrayOf(1))
        store.write(byteArrayOf(2, 2))
        assertArrayEquals(byteArrayOf(2, 2), store.read())
        assertEquals(listOf("snapshot.stored"), names())
    }

    @Test
    fun failedWriteKeepsTheOldSnapshotAndLeavesNoTemporaryFile() {
        store.write(byteArrayOf(7))
        val failing = SnapshotStore(folder, afterTempWritten = { throw IOException("disk full") })
        assertThrows(IOException::class.java) { failing.write(byteArrayOf(8, 8, 8)) }
        assertArrayEquals(byteArrayOf(7), store.read())
        assertEquals(listOf("snapshot.stored"), names())
    }

    @Test
    fun deleteRemovesIt() {
        store.write(byteArrayOf(1))
        store.delete()
        assertNull(store.read())
        assertNull(store.createdAt())
    }

    @Test
    fun aChangedSnapshotDoesNotOpen() {
        val container = BackupContainer()
        val key = ByteArray(32) { 5 }
        store.write(container.seal("vault".toByteArray(), container.newHeader(null), key))
        assertArrayEquals("vault".toByteArray(), container.open(checkNotNull(store.read()), key))

        val file = File(folder, SnapshotStore.FILE_NAME)
        file.writeBytes(file.readBytes().also { it[it.size - 1] = (it[it.size - 1].toInt() xor 1).toByte() })
        assertThrows(AuthenticationFailedException::class.java) { container.open(checkNotNull(store.read()), key) }
    }

    @Test
    fun wipingTheVaultDeletesTheSnapshot() =
        runBlocking {
            val vault = TestVault(folder)
            vault.snapshots.write(byteArrayOf(1, 2))
            vault.storage.eraseAll()
            assertNull(vault.snapshots.read())
        }

    @Test
    fun snapshotKeyIsItsOwnKeyAndOnlyWhileOpen() =
        runBlocking {
            val vault = TestVault(folder)
            val session = vault.session
            session.start()
            assertNull(session.snapshotKeyCopy())
            session.createVault("482913".toCharArray())

            val key = checkNotNull(session.snapshotKeyCopy())
            assertEquals(32, key.size)
            assertArrayEquals(key, session.snapshotKeyCopy())
            assertFalse(key.contentEquals(session.fieldKeyCopy()))

            session.lock()
            assertNull(session.snapshotKeyCopy())
        }
}
