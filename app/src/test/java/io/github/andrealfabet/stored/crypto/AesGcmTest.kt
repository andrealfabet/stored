package io.github.andrealfabet.stored.crypto

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Test

class AesGcmTest {
    private val gcm = AesGcm()
    private val key = ByteArray(32) { it.toByte() }
    private val aad = "stored/test/v1".toByteArray()
    private val plaintext = "k7#Qm2vX!pL9".toByteArray()

    @Test
    fun roundTrip() {
        val box = gcm.seal(key, plaintext, aad)
        assertArrayEquals(plaintext, gcm.open(key, box, aad))
    }

    @Test
    fun emptyPlaintextRoundTrips() {
        val box = gcm.seal(key, ByteArray(0), aad)
        assertEquals(16, box.ciphertext.size)
        assertArrayEquals(ByteArray(0), gcm.open(key, box, aad))
    }

    @Test
    fun nonceIs96BitsAndFreshEachTime() {
        val a = gcm.seal(key, plaintext, aad)
        val b = gcm.seal(key, plaintext, aad)
        assertEquals(12, a.nonce.size)
        assertFalse(a.nonce.contentEquals(b.nonce))
        assertFalse(a.ciphertext.contentEquals(b.ciphertext))
    }

    @Test
    fun everyCiphertextAndTagByteIsAuthenticated() {
        val box = gcm.seal(key, plaintext, aad)
        for (i in box.ciphertext.indices) {
            val tampered = box.ciphertext.copyOf().also { it[i] = (it[i].toInt() xor 1).toByte() }
            assertThrows(AuthenticationFailedException::class.java) {
                gcm.open(key, SealedBox(box.nonce, tampered), aad)
            }
        }
    }

    @Test
    fun everyNonceByteIsAuthenticated() {
        val box = gcm.seal(key, plaintext, aad)
        for (i in box.nonce.indices) {
            val tampered = box.nonce.copyOf().also { it[i] = (it[i].toInt() xor 1).toByte() }
            assertThrows(AuthenticationFailedException::class.java) {
                gcm.open(key, SealedBox(tampered, box.ciphertext), aad)
            }
        }
    }

    @Test
    fun aadChangeIsRejected() {
        val box = gcm.seal(key, plaintext, aad)
        val otherAad = aad.copyOf().also { it[0] = (it[0].toInt() xor 1).toByte() }
        assertThrows(AuthenticationFailedException::class.java) { gcm.open(key, box, otherAad) }
        assertThrows(AuthenticationFailedException::class.java) { gcm.open(key, box, ByteArray(0)) }
    }

    @Test
    fun wrongKeyIsRejected() {
        val box = gcm.seal(key, plaintext, aad)
        val wrongKey = key.copyOf().also { it[31] = (it[31].toInt() xor 1).toByte() }
        assertThrows(AuthenticationFailedException::class.java) { gcm.open(wrongKey, box, aad) }
    }

    @Test
    fun truncatedInputIsRejected() {
        val box = gcm.seal(key, plaintext, aad)
        assertThrows(AuthenticationFailedException::class.java) {
            gcm.open(key, SealedBox(box.nonce, box.ciphertext.copyOf(15)), aad)
        }
        assertThrows(AuthenticationFailedException::class.java) {
            gcm.open(key, SealedBox(box.nonce.copyOf(11), box.ciphertext), aad)
        }
    }

    @Test
    fun nonAes256KeyIsRefused() {
        assertThrows(IllegalArgumentException::class.java) { gcm.seal(ByteArray(16), plaintext, aad) }
    }

    @Test
    fun givenNonceIsUsedAsIs() {
        val nonce = ByteArray(12) { (it * 7).toByte() }
        val box = gcm.seal(key, plaintext, aad, nonce)
        assertArrayEquals(nonce, box.nonce)
        assertArrayEquals(plaintext, gcm.open(key, box, aad))
        // Same key, nonce, AAD and plaintext give the same ciphertext: the nonce really is the one given.
        assertArrayEquals(box.ciphertext, gcm.seal(key, plaintext, aad, nonce.copyOf()).ciphertext)
    }

    @Test
    fun givenNonceMustBe96Bits() {
        assertThrows(IllegalArgumentException::class.java) { gcm.seal(key, plaintext, aad, ByteArray(16)) }
    }
}
