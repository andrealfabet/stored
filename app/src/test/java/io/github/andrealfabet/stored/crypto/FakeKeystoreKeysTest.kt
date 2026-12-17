package io.github.andrealfabet.stored.crypto

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Test

/** Runs the shared [KeystoreKeysContract] on the fake, plus the fake's invalidation hook. */
class FakeKeystoreKeysTest : KeystoreKeysContract() {
    override fun createKeys(): KeystoreKeys = FakeKeystoreKeys()

    @Test
    fun invalidatedBioKeyThrowsUntilReplaced() {
        val fake = keys as FakeKeystoreKeys
        val aad = "stored/bio/v1".toByteArray()
        val box = AuthenticatedCipher.seal(fake.bioEncryptCipher(), byteArrayOf(1, 2, 3), aad)
        fake.invalidateBioKey()
        assertThrows(BiometricKeyInvalidatedException::class.java) { fake.bioDecryptCipher(box.nonce) }

        val fresh = AuthenticatedCipher.seal(fake.bioEncryptCipher(), byteArrayOf(4, 5, 6), aad)
        val opened = AuthenticatedCipher.open(fake.bioDecryptCipher(fresh.nonce), fresh.ciphertext, aad)
        assertArrayEquals(byteArrayOf(4, 5, 6), opened)
    }

    @Test
    fun separateInstancesDoNotShareKeys() {
        val a = FakeKeystoreKeys()
        val b = FakeKeystoreKeys()
        val box = a.pinSeal(byteArrayOf(1), "x".toByteArray())
        assertThrows(KeyUnavailableException::class.java) { b.pinOpen(box, "x".toByteArray()) }
        assertFalse(b.hasPinKey())
    }
}
