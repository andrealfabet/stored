package io.github.andrealfabet.stored.data.backup

import io.github.andrealfabet.stored.crypto.Argon2Params
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test
import java.nio.ByteBuffer

/** Task 28.1: the `.stored` v1 header and its safe bounds (REQ-27.1, REQ-28.2, REQ-NF.13). */
class BackupHeaderTest {
    private val salt = ByteArray(16) { (it + 1).toByte() }
    private val nonce = ByteArray(12) { (it + 101).toByte() }
    private val params = Argon2Params(memoryKiB = 64 * 1024, iterations = 3, parallelism = 1)
    private val header = BackupHeader(BackupKdf.Argon2id, params, salt, nonce)

    /** A file long enough to hold the header and a GCM tag. */
    private val fileSize = (BackupHeader.SIZE + 16).toLong()

    private fun read(
        bytes: ByteArray,
        size: Long = fileSize,
    ) = BackupHeader.read(bytes, size)

    private fun ok(bytes: ByteArray) = (read(bytes) as HeaderRead.Ok).header

    /** [header] encoded, with [edit] applied to its bytes. */
    private fun edited(edit: ByteBuffer.() -> Unit): ByteArray = header.encode().also { ByteBuffer.wrap(it).edit() }

    @Test
    fun layoutMatchesTheSpec() {
        val bytes = header.encode()
        assertEquals(52, bytes.size)
        val b = ByteBuffer.wrap(bytes)
        assertArrayEquals("STRD".toByteArray(), bytes.copyOfRange(0, 4))
        assertEquals(1, b.getShort(4).toInt())
        assertEquals(1, b.get(6).toInt())
        assertEquals(64 * 1024, b.getInt(7))
        assertEquals(3, b.getInt(11))
        assertEquals(1, b.get(15).toInt())
        assertArrayEquals(salt, bytes.copyOfRange(16, 32))
        assertArrayEquals(nonce, bytes.copyOfRange(32, 44))
        assertTrue(bytes.copyOfRange(44, 52).all { it == 0.toByte() })
    }

    @Test
    fun roundTrip() {
        val back = ok(header.encode())
        assertEquals(BackupKdf.Argon2id, back.kdf)
        assertEquals(params, back.params)
        assertArrayEquals(salt, back.salt)
        assertArrayEquals(nonce, back.nonce)
        assertArrayEquals(header.encode(), back.encode())
    }

    @Test
    fun snapshotHeaderHasNoCosts() {
        val snapshot = BackupHeader(BackupKdf.VaultKey, null, salt, nonce)
        val bytes = snapshot.encode()
        assertTrue(bytes.copyOfRange(7, 16).all { it == 0.toByte() })
        val back = ok(bytes)
        assertEquals(BackupKdf.VaultKey, back.kdf)
        assertNull(back.params)
    }

    @Test
    fun headerMustMatchItsKdf() {
        assertThrows(IllegalArgumentException::class.java) { BackupHeader(BackupKdf.VaultKey, params, salt, nonce) }
        assertThrows(IllegalArgumentException::class.java) { BackupHeader(BackupKdf.Argon2id, null, salt, nonce) }
        assertThrows(IllegalArgumentException::class.java) {
            BackupHeader(BackupKdf.Argon2id, params, salt, ByteArray(8))
        }
    }

    @Test
    fun otherFilesAreNotStored() {
        assertEquals(HeaderRead.NotStored, read(ByteArray(0), 0))
        assertEquals(HeaderRead.NotStored, read("PK\u0003\u0004".toByteArray() + ByteArray(60)))
        assertEquals(HeaderRead.NotStored, read(edited { put(0, 's'.code.toByte()) }))
    }

    @Test
    fun unknownVersionKdfOrReservedIsUnsupported() {
        assertEquals(HeaderRead.Unsupported, read(edited { putShort(4, 2) }))
        assertEquals(HeaderRead.Unsupported, read(edited { putShort(4, 0) }))
        assertEquals(HeaderRead.Unsupported, read(edited { put(6, 0) }))
        assertEquals(HeaderRead.Unsupported, read(edited { put(6, 3) }))
        assertEquals(HeaderRead.Unsupported, read(edited { put(51, 1) }))
        // A snapshot header that carries Argon2id costs is malformed.
        val snapshot = BackupHeader(BackupKdf.VaultKey, null, salt, nonce).encode()
        ByteBuffer.wrap(snapshot).putInt(11, 3)
        assertEquals(HeaderRead.Unsupported, read(snapshot))
    }

    @Test
    fun argon2BoundsAreInclusive() {
        val atBounds =
            listOf(
                Argon2Params(8 * 1024, 1, 1),
                Argon2Params(1024 * 1024, 32, 8),
            )
        for (p in atBounds) {
            assertEquals(p, ok(BackupHeader(BackupKdf.Argon2id, p, salt, nonce).encode()).params)
        }
    }

    @Test
    fun costsOutOfBoundsAreUnsafe() {
        val unsafe =
            listOf<ByteBuffer.() -> Unit>(
                { putInt(7, 8 * 1024 - 1) },
                { putInt(7, 1024 * 1024 + 1) },
                { putInt(7, -1) },
                { putInt(11, 0) },
                { putInt(11, 33) },
                { putInt(11, -1) },
                { put(15, 0) },
                { put(15, 9) },
            )
        for (edit in unsafe) assertEquals(HeaderRead.Unsafe, read(edited(edit)))
    }

    @Test
    fun sizeLimits() {
        val bytes = header.encode()
        assertEquals(HeaderRead.Unsafe, read(bytes.copyOf(40), 40))
        assertEquals(HeaderRead.Unsafe, read(bytes, fileSize - 1))
        assertTrue(read(bytes, BackupHeader.MAX_FILE_BYTES) is HeaderRead.Ok)
        assertEquals(HeaderRead.Unsafe, read(bytes, BackupHeader.MAX_FILE_BYTES + 1))
    }
}
