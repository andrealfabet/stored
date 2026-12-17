package io.github.andrealfabet.stored.crypto

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

/**
 * Behaviour every [KeystoreKeys] must have. [FakeKeystoreKeys] runs it on the JVM; the Android Keystore
 * implementation runs it as an instrumented test (task 7.2). Biometric ciphers are used directly, without
 * a prompt, so implementations under test must allow that (the fake does; the instrumented test uses a
 * key without user authentication for this part).
 */
abstract class KeystoreKeysContract {
    protected abstract fun createKeys(): KeystoreKeys

    protected lateinit var keys: KeystoreKeys
    private val aad = "stored/test/v1".toByteArray()
    private val secret = ByteArray(32) { (it + 1).toByte() }

    @Before
    fun setUpKeys() {
        keys = createKeys()
        keys.deleteAll()
    }

    @Test
    fun pinRoundTripCreatesKeyOnce() {
        assertFalse(keys.hasPinKey())
        val box = keys.pinSeal(secret, aad)
        assertTrue(keys.hasPinKey())
        assertEquals(AesGcm.NONCE_BYTES, box.nonce.size)
        assertFalse(box.ciphertext.copyOf(secret.size).contentEquals(secret))
        assertArrayEquals(secret, keys.pinOpen(box, aad))
        assertArrayEquals(secret, keys.pinOpen(keys.pinSeal(secret, aad), aad))
        assertArrayEquals(secret, keys.pinOpen(box, aad))
    }

    @Test
    fun pinOpenRejectsTamperingAndOtherAad() {
        val box = keys.pinSeal(secret, aad)
        val tampered = box.ciphertext.copyOf().also { it[0] = (it[0].toInt() xor 1).toByte() }
        assertThrows(AuthenticationFailedException::class.java) { keys.pinOpen(SealedBox(box.nonce, tampered), aad) }
        assertThrows(AuthenticationFailedException::class.java) {
            keys.pinOpen(box, "stored/other/v1".toByteArray())
        }
    }

    @Test
    fun pinOpenWithoutKeyFailsAndDoesNotCreateOne() {
        val box = keys.pinSeal(secret, aad)
        keys.deleteAll()
        assertThrows(KeyUnavailableException::class.java) { keys.pinOpen(box, aad) }
        assertFalse(keys.hasPinKey())
    }

    @Test
    fun bioRoundTrip() {
        val box = AuthenticatedCipher.seal(keys.bioEncryptCipher(), secret, aad)
        assertTrue(keys.hasBioKey())
        assertEquals(AesGcm.NONCE_BYTES, box.nonce.size)
        assertArrayEquals(secret, AuthenticatedCipher.open(keys.bioDecryptCipher(box.nonce), box.ciphertext, aad))
    }

    @Test
    fun bioOpenRejectsOtherAad() {
        val box = AuthenticatedCipher.seal(keys.bioEncryptCipher(), secret, aad)
        assertThrows(AuthenticationFailedException::class.java) {
            AuthenticatedCipher.open(keys.bioDecryptCipher(box.nonce), box.ciphertext, "stored/other/v1".toByteArray())
        }
    }

    @Test
    fun newBioKeyReplacesOldOne() {
        val old = AuthenticatedCipher.seal(keys.bioEncryptCipher(), secret, aad)
        keys.bioEncryptCipher()
        assertThrows(AuthenticationFailedException::class.java) {
            AuthenticatedCipher.open(keys.bioDecryptCipher(old.nonce), old.ciphertext, aad)
        }
    }

    @Test
    fun pinAndBioKeysAreSeparate() {
        val pinBox = keys.pinSeal(secret, aad)
        val bioBox = AuthenticatedCipher.seal(keys.bioEncryptCipher(), secret, aad)
        assertThrows(AuthenticationFailedException::class.java) {
            AuthenticatedCipher.open(keys.bioDecryptCipher(pinBox.nonce), pinBox.ciphertext, aad)
        }
        assertThrows(AuthenticationFailedException::class.java) { keys.pinOpen(bioBox, aad) }
    }

    @Test
    fun deleteBioKeyKeepsPinKey() {
        val pinBox = keys.pinSeal(secret, aad)
        val bioBox = AuthenticatedCipher.seal(keys.bioEncryptCipher(), secret, aad)
        keys.deleteBioKey()
        assertFalse(keys.hasBioKey())
        assertThrows(BiometricKeyInvalidatedException::class.java) { keys.bioDecryptCipher(bioBox.nonce) }
        assertArrayEquals(secret, keys.pinOpen(pinBox, aad))
    }

    @Test
    fun deleteAllRemovesEveryKey() {
        keys.pinSeal(secret, aad)
        keys.bioEncryptCipher()
        keys.deleteAll()
        assertFalse(keys.hasPinKey())
        assertFalse(keys.hasBioKey())
    }
}
