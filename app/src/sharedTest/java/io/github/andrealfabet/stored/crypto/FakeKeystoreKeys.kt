package io.github.andrealfabet.stored.crypto

import java.security.SecureRandom
import javax.crypto.Cipher
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.SecretKeySpec

/**
 * In-memory [KeystoreKeys] for JVM tests. Keys are random AES-256 keys held in this object, so two
 * instances never share keys. [invalidateBioKey] mimics a new fingerprint enrollment.
 */
class FakeKeystoreKeys(
    private val random: SecureRandom = SecureRandom(),
) : KeystoreKeys {
    private var pinKey: SecretKey? = null
    private var bioKey: SecretKey? = null
    private var bioInvalidated = false

    /** Number of times a pin seal or open ran, to check the Keystore layer is really used. */
    var pinOperations = 0
        private set

    override fun pinSeal(
        plaintext: ByteArray,
        aad: ByteArray,
    ): SealedBox {
        pinOperations++
        val key = pinKey ?: newKey().also { pinKey = it }
        return AuthenticatedCipher.seal(encryptCipher(key), plaintext, aad)
    }

    override fun pinOpen(
        box: SealedBox,
        aad: ByteArray,
    ): ByteArray {
        pinOperations++
        val key = pinKey ?: throw KeyUnavailableException("stored.pin.wrap missing")
        if (box.nonce.size != AesGcm.NONCE_BYTES) throw AuthenticationFailedException()
        return AuthenticatedCipher.open(decryptCipher(key, box.nonce), box.ciphertext, aad)
    }

    override fun hasPinKey() = pinKey != null

    override fun bioEncryptCipher(): Cipher {
        val key = newKey()
        bioKey = key
        bioInvalidated = false
        return encryptCipher(key)
    }

    override fun bioDecryptCipher(nonce: ByteArray): Cipher {
        val key = bioKey
        if (key == null || bioInvalidated) throw BiometricKeyInvalidatedException()
        return decryptCipher(key, nonce)
    }

    override fun hasBioKey() = bioKey != null

    override fun deleteBioKey() {
        bioKey = null
        bioInvalidated = false
    }

    override fun deleteAll() {
        pinKey = null
        deleteBioKey()
    }

    fun invalidateBioKey() {
        bioInvalidated = true
    }

    private fun newKey(): SecretKey {
        val raw = ByteArray(AesGcm.KEY_BYTES).also(random::nextBytes)
        return SecretKeySpec(raw, AesGcm.ALGORITHM)
    }

    private fun encryptCipher(key: SecretKey): Cipher {
        val nonce = ByteArray(AesGcm.NONCE_BYTES).also(random::nextBytes)
        return Cipher.getInstance(AesGcm.TRANSFORMATION).apply {
            init(Cipher.ENCRYPT_MODE, key, GCMParameterSpec(AesGcm.TAG_BITS, nonce))
        }
    }

    private fun decryptCipher(
        key: SecretKey,
        nonce: ByteArray,
    ): Cipher =
        Cipher.getInstance(AesGcm.TRANSFORMATION).apply {
            init(Cipher.DECRYPT_MODE, key, GCMParameterSpec(AesGcm.TAG_BITS, nonce))
        }
}
