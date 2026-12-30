package io.github.andrealfabet.stored.crypto

import java.security.GeneralSecurityException
import java.security.SecureRandom
import javax.crypto.AEADBadTagException
import javax.crypto.Cipher
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.SecretKeySpec

/** Thrown when GCM authentication fails: wrong key, or nonce, ciphertext, tag or AAD were changed. */
class AuthenticationFailedException(
    cause: Throwable? = null,
) : GeneralSecurityException("Authentication failed", cause)

/**
 * Result of [AesGcm.seal]: a fresh 96-bit nonce and the ciphertext with the 128-bit tag appended.
 * Callers own both arrays.
 */
class SealedBox(
    val nonce: ByteArray,
    val ciphertext: ByteArray,
)

/**
 * AES-256-GCM with a random 96-bit nonce per message and caller-supplied AAD (security.md, REQ-5.9).
 * Pure JCA, so it runs in JVM unit tests. Keystore-backed keys get their own wrapper (task 7.1).
 */
class AesGcm(
    private val random: SecureRandom = SecureRandom(),
) {
    fun seal(
        key: ByteArray,
        plaintext: ByteArray,
        aad: ByteArray,
    ): SealedBox = seal(key, plaintext, aad, ByteArray(NONCE_BYTES).also(random::nextBytes))

    /**
     * Seals with a [nonce] the caller already chose, for a backup file whose header carries the nonce and is itself
     * the AAD (spec 4 design.md section 4). The caller must never reuse a nonce with the same key.
     */
    fun seal(
        key: ByteArray,
        plaintext: ByteArray,
        aad: ByteArray,
        nonce: ByteArray,
    ): SealedBox {
        requireKey(key)
        require(nonce.size == NONCE_BYTES) { "GCM nonce must be $NONCE_BYTES bytes" }
        val cipher = Cipher.getInstance(TRANSFORMATION)
        cipher.init(Cipher.ENCRYPT_MODE, SecretKeySpec(key, ALGORITHM), GCMParameterSpec(TAG_BITS, nonce))
        cipher.updateAAD(aad)
        return SealedBox(nonce, cipher.doFinal(plaintext))
    }

    /** Returns the plaintext, or throws [AuthenticationFailedException]. Never returns partial output. */
    fun open(
        key: ByteArray,
        box: SealedBox,
        aad: ByteArray,
    ): ByteArray {
        requireKey(key)
        if (box.nonce.size != NONCE_BYTES || box.ciphertext.size < TAG_BITS / Byte.SIZE_BITS) {
            throw AuthenticationFailedException()
        }
        val cipher = Cipher.getInstance(TRANSFORMATION)
        cipher.init(Cipher.DECRYPT_MODE, SecretKeySpec(key, ALGORITHM), GCMParameterSpec(TAG_BITS, box.nonce))
        cipher.updateAAD(aad)
        return try {
            cipher.doFinal(box.ciphertext)
        } catch (e: AEADBadTagException) {
            throw AuthenticationFailedException(e)
        }
    }

    private fun requireKey(key: ByteArray) {
        require(key.size == KEY_BYTES) { "AES-256 key must be $KEY_BYTES bytes" }
    }

    companion object {
        const val KEY_BYTES = 32
        const val NONCE_BYTES = 12
        const val TAG_BITS = 128
        internal const val ALGORITHM = "AES"
        internal const val TRANSFORMATION = "AES/GCM/NoPadding"
    }
}
