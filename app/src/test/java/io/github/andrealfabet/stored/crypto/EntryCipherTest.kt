package io.github.andrealfabet.stored.crypto

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test
import java.nio.charset.StandardCharsets

class EntryCipherTest {
    private val cipher = EntryCipher()
    private val fieldKey = ByteArray(32) { (it * 7).toByte() }
    private val entryId = "0b8e2f4a-6d1c-4f7e-9a3b-2c5d8e1f4a7b"
    private val versionId = "5f1a9c3e-2b7d-4e8f-a6c1-9d3b7e2f5a8c"

    @Test
    fun roundTrip() {
        val box = cipher.seal(fieldKey, entryId, versionId, "k7#Qm2vX!pL9".toCharArray())
        assertArrayEquals("k7#Qm2vX!pL9".toCharArray(), cipher.open(fieldKey, entryId, versionId, box))
    }

    @Test
    fun nonAsciiRoundTrips() {
        // Accented Latin, CJK and a surrogate pair (emoji).
        val password = "pässwörd-密码-🔒".toCharArray()
        val box = cipher.seal(fieldKey, entryId, versionId, password)
        assertArrayEquals(password, cipher.open(fieldKey, entryId, versionId, box))
    }

    @Test
    fun emptyPasswordRoundTrips() {
        val box = cipher.seal(fieldKey, entryId, versionId, CharArray(0))
        assertEquals(0, cipher.open(fieldKey, entryId, versionId, box).size)
    }

    @Test
    fun inputIsNotChanged() {
        val password = "secret".toCharArray()
        cipher.seal(fieldKey, entryId, versionId, password)
        assertArrayEquals("secret".toCharArray(), password)
    }

    @Test
    fun everyCiphertextNonceAndTagByteIsAuthenticated() {
        val box = cipher.seal(fieldKey, entryId, versionId, "hunter2".toCharArray())
        for (i in box.ciphertext.indices) {
            val ct = box.ciphertext.copyOf().also { it[i] = (it[i].toInt() xor 1).toByte() }
            assertThrows(AuthenticationFailedException::class.java) {
                cipher.open(fieldKey, entryId, versionId, SealedBox(box.nonce, ct))
            }
        }
        for (i in box.nonce.indices) {
            val nonce = box.nonce.copyOf().also { it[i] = (it[i].toInt() xor 1).toByte() }
            assertThrows(AuthenticationFailedException::class.java) {
                cipher.open(fieldKey, entryId, versionId, SealedBox(nonce, box.ciphertext))
            }
        }
    }

    @Test
    fun ciphertextMovedToAnotherEntryIsRejected() {
        val box = cipher.seal(fieldKey, entryId, versionId, "hunter2".toCharArray())
        assertThrows(AuthenticationFailedException::class.java) {
            cipher.open(fieldKey, "1c2d3e4f-0000-4000-8000-000000000000", versionId, box)
        }
    }

    @Test
    fun ciphertextMovedToAnotherVersionIsRejected() {
        val box = cipher.seal(fieldKey, entryId, versionId, "hunter2".toCharArray())
        assertThrows(AuthenticationFailedException::class.java) {
            cipher.open(fieldKey, entryId, "9a8b7c6d-0000-4000-8000-000000000000", box)
        }
    }

    @Test
    fun wrongKeyIsRejected() {
        val box = cipher.seal(fieldKey, entryId, versionId, "hunter2".toCharArray())
        val other = fieldKey.copyOf().also { it[0] = (it[0].toInt() xor 1).toByte() }
        assertThrows(AuthenticationFailedException::class.java) {
            cipher.open(other, entryId, versionId, box)
        }
    }

    @Test
    fun aadLayoutIsLabelEntryAndVersionSeparatedByNul() {
        val expected = "stored/entry/v1\u0000$entryId\u0000$versionId".toByteArray(StandardCharsets.UTF_8)
        assertArrayEquals(expected, EntryCipher.aad(entryId, versionId))
    }

    @Test
    fun aadCannotBeShiftedBetweenIds() {
        // Without the separator, ("ab", "c") and ("a", "bc") would give the same AAD.
        assertFalse(EntryCipher.aad("ab", "c").contentEquals(EntryCipher.aad("a", "bc")))
    }

    @Test
    fun emptyOrNulIdsAreRefused() {
        assertThrows(IllegalArgumentException::class.java) { EntryCipher.aad("", versionId) }
        assertThrows(IllegalArgumentException::class.java) { EntryCipher.aad(entryId, "") }
        assertThrows(IllegalArgumentException::class.java) { EntryCipher.aad("a\u0000b", versionId) }
    }

    @Test
    fun encodeBufferIsZeroedAfterUse() {
        var seen: ByteArray? = null
        EntryCipher.withUtf8("pässwörd".toCharArray()) { bytes ->
            assertArrayEquals("pässwörd".toByteArray(StandardCharsets.UTF_8), bytes)
            seen = bytes
        }
        assertTrue(seen!!.all { it == 0.toByte() })
    }

    @Test
    fun encodeBufferIsZeroedWhenBlockThrows() {
        var seen: ByteArray? = null
        assertThrows(IllegalStateException::class.java) {
            EntryCipher.withUtf8("secret".toCharArray()) { bytes ->
                seen = bytes
                error("boom")
            }
        }
        assertTrue(seen!!.all { it == 0.toByte() })
    }

    @Test
    fun loneSurrogateIsRefused() {
        assertThrows(IllegalArgumentException::class.java) {
            EntryCipher.withUtf8(charArrayOf('a', '\uD83D')) { }
        }
    }

    @Test
    fun decodeWipesInputBytes() {
        val bytes = "pässwörd".toByteArray(StandardCharsets.UTF_8)
        val chars = EntryCipher.decodeAndWipe(bytes)
        assertArrayEquals("pässwörd".toCharArray(), chars)
        assertTrue(bytes.all { it == 0.toByte() })
    }

    @Test
    fun invalidUtf8IsReportedAsUnreadableAndWiped() {
        val bytes = byteArrayOf(0x61, 0xC3.toByte())
        assertThrows(AuthenticationFailedException::class.java) { EntryCipher.decodeAndWipe(bytes) }
        assertTrue(bytes.all { it == 0.toByte() })
    }
}
