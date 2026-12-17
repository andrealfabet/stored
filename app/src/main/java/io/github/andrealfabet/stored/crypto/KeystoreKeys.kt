package io.github.andrealfabet.stored.crypto

import java.security.GeneralSecurityException
import javax.crypto.AEADBadTagException
import javax.crypto.Cipher

/** A Keystore key Stored needs is missing, so the path that uses it cannot open. */
open class KeyUnavailableException(
    message: String,
    cause: Throwable? = null,
) : GeneralSecurityException(message, cause)

/**
 * The biometric key was invalidated by a new fingerprint enrollment, or is gone (REQ-4.4).
 * The caller turns the biometric path off and falls back to the PIN.
 */
class BiometricKeyInvalidatedException(
    cause: Throwable? = null,
) : KeyUnavailableException("Biometric key invalidated", cause)

/**
 * Non-exportable AES-256-GCM keys in the Android Keystore (design.md section 3, REQ-5.2 to REQ-5.4).
 * Abstracted so the key hierarchy runs in JVM unit tests against [FakeKeystoreKeys].
 *
 * - `stored.pin.wrap`: no user authentication; the outer layer of the PIN blob.
 * - `stored.bio.wrap`: BIOMETRIC_STRONG per use, invalidated by new enrollment; wraps VK for fingerprint
 *   unlock. Its ciphers are returned uninitialised for use, so BiometricPrompt can authenticate them
 *   through a CryptoObject before [AuthenticatedCipher] seals or opens with them.
 */
interface KeystoreKeys {
    /** Encrypts with `stored.pin.wrap`, creating the key first if it does not exist. */
    fun pinSeal(
        plaintext: ByteArray,
        aad: ByteArray,
    ): SealedBox

    /**
     * Decrypts with `stored.pin.wrap`. Throws [AuthenticationFailedException] on a bad tag and
     * [KeyUnavailableException] when the key does not exist. Never creates a key.
     */
    fun pinOpen(
        box: SealedBox,
        aad: ByteArray,
    ): ByteArray

    fun hasPinKey(): Boolean

    /** Replaces `stored.bio.wrap` with a fresh key and returns an ENCRYPT cipher for it, awaiting authentication. */
    fun bioEncryptCipher(): Cipher

    /** Returns a DECRYPT cipher for [nonce], awaiting authentication. Throws [BiometricKeyInvalidatedException]. */
    fun bioDecryptCipher(nonce: ByteArray): Cipher

    fun hasBioKey(): Boolean

    /** Removes `stored.bio.wrap` only (fingerprint unlock turned off, REQ-9.1). */
    fun deleteBioKey()

    /** Removes every key Stored owns (vault wipe, unfinished setup). */
    fun deleteAll()
}

/** AES-GCM with a cipher the caller already initialised, such as one authenticated by BiometricPrompt. */
object AuthenticatedCipher {
    /** [cipher] is in ENCRYPT mode; the Keystore picks the nonce. */
    fun seal(
        cipher: Cipher,
        plaintext: ByteArray,
        aad: ByteArray,
    ): SealedBox {
        cipher.updateAAD(aad)
        val ciphertext = cipher.doFinal(plaintext)
        return SealedBox(cipher.iv, ciphertext)
    }

    /** [cipher] is in DECRYPT mode for the box's nonce. Throws [AuthenticationFailedException]. */
    fun open(
        cipher: Cipher,
        ciphertext: ByteArray,
        aad: ByteArray,
    ): ByteArray {
        if (ciphertext.size < AesGcm.TAG_BITS / Byte.SIZE_BITS) throw AuthenticationFailedException()
        cipher.updateAAD(aad)
        return try {
            cipher.doFinal(ciphertext)
        } catch (e: AEADBadTagException) {
            throw AuthenticationFailedException(e)
        }
    }
}
