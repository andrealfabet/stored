package io.github.andrealfabet.stored.data.backup

import io.github.andrealfabet.stored.crypto.Argon2Params
import io.github.andrealfabet.stored.crypto.AuthenticationFailedException
import io.github.andrealfabet.stored.data.EntryFields
import io.github.andrealfabet.stored.domain.SortMode
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test
import java.security.GeneralSecurityException

/** Task 28.3: the sealed `.stored` file (REQ-27.2 to REQ-27.5, REQ-27.8, REQ-28.5, REQ-NF.14). */
class BackupContainerTest {
    private val container = BackupContainer()

    /** The smallest costs a file may carry, so tests stay fast; real backups use the calibrator. */
    private val cheap = Argon2Params(8 * 1024, 1, 1)
    private val rawKey = ByteArray(32) { (it * 3 + 1).toByte() }
    private val payload = "payload ".repeat(200).toByteArray()

    private fun snapshotFile(bytes: ByteArray = payload) = container.seal(bytes, container.newHeader(null), rawKey)

    @Test
    fun rawKeyRoundTrip() {
        val file = snapshotFile()
        assertArrayEquals(payload, container.open(file, rawKey))
        assertTrue("compressed", file.size < payload.size)
    }

    @Test
    fun passwordRoundTripAndWrongPassword() {
        val header = container.newHeader(cheap)
        val key = container.passwordKey("kata-sandi-backup".toCharArray(), header)
        val file = container.seal(payload, header, key)
        val read = (BackupHeader.read(file, file.size.toLong()) as HeaderRead.Ok).header
        assertEquals(cheap, read.params)

        assertArrayEquals(payload, container.open(file, container.passwordKey("kata-sandi-backup".toCharArray(), read)))
        assertThrows(AuthenticationFailedException::class.java) {
            container.open(file, container.passwordKey("kata-sandi-backuP".toCharArray(), read))
        }
    }

    @Test
    fun passwordIsWipedAfterDerivation() {
        val password = "kata-sandi-backup".toCharArray()
        container.passwordKey(password, container.newHeader(cheap))
        assertTrue(password.all { it == '\u0000' })
    }

    @Test
    fun everyChangedByteIsRejected() {
        val file = snapshotFile("kecil".toByteArray())
        for (i in file.indices) {
            val tampered = file.copyOf().also { it[i] = (it[i].toInt() xor 0x01).toByte() }
            val result = runCatching { container.open(tampered, rawKey) }
            val error = result.exceptionOrNull()
            assertTrue(
                "byte $i was accepted",
                error is GeneralSecurityException || error is InvalidPayloadException,
            )
        }
    }

    @Test
    fun truncatedOrExtendedFileIsRejected() {
        val file = snapshotFile()
        assertThrows(AuthenticationFailedException::class.java) { container.open(file.copyOf(file.size - 1), rawKey) }
        assertThrows(AuthenticationFailedException::class.java) { container.open(file + 0, rawKey) }
        assertThrows(InvalidPayloadException::class.java) { container.open(file.copyOf(30), rawKey) }
    }

    @Test
    fun inflatingPastTheLimitIsRejected() {
        val small = BackupContainer(maxPayloadBytes = 1024)
        val file = small.seal(ByteArray(4096), small.newHeader(null), rawKey)
        assertThrows(InvalidPayloadException::class.java) { small.open(file, rawKey) }
        val fits = small.seal(ByteArray(1024), small.newHeader(null), rawKey)
        assertEquals(1024, small.open(fits, rawKey).size)
    }

    @Test
    fun saltAndNonceAreFreshEveryTime() {
        val a = container.newHeader(cheap)
        val b = container.newHeader(cheap)
        assertFalse(a.salt.contentEquals(b.salt))
        assertFalse(a.nonce.contentEquals(b.nonce))
        val fileA = container.seal(payload, a, rawKey)
        val fileB = container.seal(payload, b, rawKey)
        val bodyA = fileA.copyOfRange(BackupHeader.SIZE, fileA.size)
        assertFalse(bodyA.contentEquals(fileB.copyOfRange(BackupHeader.SIZE, fileB.size)))
    }

    @Test
    fun headerSaysNothingAboutTheContent() {
        val header = container.newHeader(cheap)
        val empty = container.seal(ByteArray(0), header, rawKey)
        val full = container.seal(payload, header, rawKey)
        // Same header for an empty vault and a full one: only the body differs.
        assertArrayEquals(empty.copyOfRange(0, BackupHeader.SIZE), full.copyOfRange(0, BackupHeader.SIZE))
    }

    @Test
    fun snapshotHeaderHasNoPasswordKey() {
        val header = container.newHeader(null)
        assertEquals(BackupKdf.VaultKey, header.kdf)
        assertNull(header.params)
        assertThrows(IllegalArgumentException::class.java) { container.passwordKey("x".toCharArray(), header) }
    }

    /** The committed v1 file still opens and holds exactly what it was made with (REQ-NF.14). */
    @Test
    fun committedV1SampleOpens() {
        val file = checkNotNull(javaClass.getResourceAsStream("/backup/v1-sample.stored")).use { it.readBytes() }
        val header = (BackupHeader.read(file, file.size.toLong()) as HeaderRead.Ok).header
        assertEquals(BackupKdf.Argon2id, header.kdf)
        assertEquals(Argon2Params(64 * 1024, 3, 1), header.params)
        val key = container.passwordKey(SAMPLE_PASSWORD.toCharArray(), header)
        val payload = PayloadCodec.decode(container.open(file, key))
        assertEquals(SAMPLE_CREATED_AT, payload.createdAt)
        assertEquals("0.4.0", payload.appVersion)
        assertEquals(SortMode.MANUAL, payload.sortMode)
        assertEquals(listOf("sample-entry-1", "sample-entry-2"), payload.entries.map { it.id })
        assertEquals(listOf(2L, 1L), payload.entries.map { it.sortIndex })
        val github = payload.entries[0].versions
        assertEquals(listOf(1, 2), github.map { it.versionNo })
        assertEquals(EntryFields("GitHub", null, "budi-dev"), github[0].fields)
        assertEquals(EntryFields("GitHub", "github.com", "dev.budi"), github[1].fields)
        assertEquals("k7#Qm2vX!pL9", String(github[0].password))
        assertEquals("pässwörd 🔑", String(github[1].password))
        assertEquals("restored:1", github[1].changeNote)
        val bank = payload.entries[1].versions.single()
        assertEquals(EntryFields("Bank Jago", "jago.com", null), bank.fields)
        assertEquals("Zr4!wq8Tn#2c", String(bank.password))
        payload.wipe()
    }

    companion object {
        /** Password and content of `src/test/resources/backup/v1-sample.stored`. */
        const val SAMPLE_PASSWORD = "contoh-password-backup-1"
        const val SAMPLE_CREATED_AT = 1_766_400_000_000L

        fun samplePayload() =
            BackupPayload(
                SAMPLE_CREATED_AT,
                "0.4.0",
                SortMode.MANUAL,
                listOf(
                    BackupEntry(
                        "sample-entry-1",
                        1_766_000_000_000L,
                        2,
                        listOf(
                            BackupVersion(
                                "sample-version-1",
                                1,
                                1_766_000_000_000L,
                                EntryFields("GitHub", null, "budi-dev"),
                                "k7#Qm2vX!pL9".toByteArray(),
                                null,
                            ),
                            BackupVersion(
                                "sample-version-2",
                                2,
                                1_766_100_000_000L,
                                EntryFields("GitHub", "github.com", "dev.budi"),
                                "pässwörd 🔑".toByteArray(),
                                "restored:1",
                            ),
                        ),
                    ),
                    BackupEntry(
                        "sample-entry-2",
                        1_766_200_000_000L,
                        1,
                        listOf(
                            BackupVersion(
                                "sample-version-3",
                                1,
                                1_766_200_000_000L,
                                EntryFields("Bank Jago", "jago.com", null),
                                "Zr4!wq8Tn#2c".toByteArray(),
                                null,
                            ),
                        ),
                    ),
                ),
            )
    }
}
