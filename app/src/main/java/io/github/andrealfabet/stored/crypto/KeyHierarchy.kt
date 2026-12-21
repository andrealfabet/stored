package io.github.andrealfabet.stored.crypto

import io.github.andrealfabet.stored.data.PinBlob
import java.security.GeneralSecurityException
import java.security.SecureRandom
import javax.crypto.Cipher

/** The PIN did not open the inner layer: GCM tag failure under pinKey (REQ-3.10). */
class WrongPinException(
    cause: Throwable? = null,
) : GeneralSecurityException("Wrong PIN", cause)

/**
 * Unwrapped key material for an open session. The owner calls [wipe] on lock (REQ-6.4, REQ-NF.3).
 */
class VaultKeys(
    val vk: ByteArray,
) {
    val dbKey: ByteArray = Hkdf.deriveKey(vk, Hkdf.INFO_DB_KEY)
    val fieldKey: ByteArray = Hkdf.deriveKey(vk, Hkdf.INFO_FIELD_KEY)

    fun wipe() {
        vk.fill(0)
        dbKey.fill(0)
        fieldKey.fill(0)
    }
}

/** Result of [KeyHierarchy.createVault]: the blob to store and the open keys. */
class CreatedVault(
    val pin: PinBlob,
    val keys: VaultKeys,
)

/**
 * The key hierarchy in design.md section 3.
 *
 * PIN path: `inner = AES-GCM(pinKey, VK, aad "stored/pin/v1")`, `pinKey = Argon2id(PIN, salt)`, then
 * `outer = Keystore stored.pin.wrap seal of (innerNonce || inner)`. Only `outer` reaches the disk, so PIN
 * guessing needs this device's Keystore. A bad outer tag means a damaged blob, not a wrong PIN.
 */
class KeyHierarchy(
    private val keystore: KeystoreKeys,
    private val calibrate: () -> Argon2Params = { Argon2Calibrator().calibrate() },
    private val kdf: Argon2idKdf = Argon2idKdf(),
    private val gcm: AesGcm = AesGcm(),
    private val random: SecureRandom = SecureRandom(),
) {
    /** Creates VK and the PIN blob (REQ-1.6, REQ-5.1, REQ-5.2, REQ-5.5). [pin] is wiped. */
    fun createVault(pin: CharArray): CreatedVault {
        val vk = ByteArray(AesGcm.KEY_BYTES).also(random::nextBytes)
        return CreatedVault(wrapPin(vk, pin), VaultKeys(vk))
    }

    /**
     * Opens VK with the PIN. Throws [WrongPinException] when the PIN is wrong, [AuthenticationFailedException]
     * when the blob is damaged, and [KeyUnavailableException] when the Keystore key is gone. [pin] is wiped.
     */
    fun unlockWithPin(
        pin: CharArray,
        blob: PinBlob,
    ): VaultKeys {
        val payload = keystore.pinOpen(blob.outer, PIN_AAD)
        try {
            if (payload.size <= AesGcm.NONCE_BYTES) throw AuthenticationFailedException()
            val inner =
                SealedBox(
                    payload.copyOfRange(0, AesGcm.NONCE_BYTES),
                    payload.copyOfRange(AesGcm.NONCE_BYTES, payload.size),
                )
            val pinKey = kdf.derive(pin, blob.salt, blob.params)
            try {
                return VaultKeys(gcm.open(pinKey, inner, PIN_AAD))
            } catch (e: AuthenticationFailedException) {
                throw WrongPinException(e)
            } finally {
                pinKey.fill(0)
                inner.ciphertext.fill(0)
            }
        } finally {
            payload.fill(0)
            pin.fill('\u0000')
        }
    }

    /**
     * Re-wraps VK for [newPin] with a new salt and a new calibration (REQ-9.2). The database is untouched:
     * VK, and so dbKey and fieldKey, stay the same. Throws [WrongPinException] for a wrong [oldPin].
     * Both PIN buffers are wiped. The caller writes the returned blob atomically.
     */
    fun changePin(
        oldPin: CharArray,
        newPin: CharArray,
        blob: PinBlob,
    ): PinBlob {
        val keys =
            try {
                unlockWithPin(oldPin, blob)
            } catch (e: GeneralSecurityException) {
                newPin.fill('\u0000')
                throw e
            }
        try {
            return wrapPin(keys.vk, newPin)
        } finally {
            keys.wipe()
        }
    }

    /**
     * Step 1 of turning fingerprint unlock on (REQ-2.3, REQ-9.1): a fresh `stored.bio.wrap` key and its
     * ENCRYPT cipher. The UI hands the cipher to BiometricPrompt as a CryptoObject, then calls [sealForBiometric].
     */
    fun biometricEnrollCipher(): Cipher = keystore.bioEncryptCipher()

    /** Step 2: seals VK with the authenticated cipher. The caller stores the box as `bio` in keys.json. */
    fun sealForBiometric(
        authenticatedCipher: Cipher,
        keys: VaultKeys,
    ): SealedBox = AuthenticatedCipher.seal(authenticatedCipher, keys.vk, BIO_AAD)

    /**
     * DECRYPT cipher for the stored bio box, to be authenticated by BiometricPrompt (REQ-4.3). Throws
     * [BiometricKeyInvalidatedException] after a new enrollment; the caller then runs [disableBiometric].
     */
    fun biometricUnlockCipher(bio: SealedBox): Cipher = keystore.bioDecryptCipher(bio.nonce)

    /** Opens VK with the authenticated cipher. Throws [AuthenticationFailedException] for a damaged box. */
    fun unlockWithBiometric(
        authenticatedCipher: Cipher,
        bio: SealedBox,
    ): VaultKeys = VaultKeys(AuthenticatedCipher.open(authenticatedCipher, bio.ciphertext, BIO_AAD))

    /** Deletes the biometric key; the caller also drops `bio` from keys.json (REQ-9.1). */
    fun disableBiometric() = keystore.deleteBioKey()

    /**
     * Seals [vk] under a fresh salt and calibration and records the PIN length (REQ-5.11).
     * [pin] is wiped; [vk] is not.
     */
    private fun wrapPin(
        vk: ByteArray,
        pin: CharArray,
    ): PinBlob {
        val length = pin.size
        if (length !in PinBlob.MIN_LENGTH..PinBlob.MAX_LENGTH) {
            pin.fill('\u0000')
            throw IllegalArgumentException("PIN must be ${PinBlob.MIN_LENGTH}-${PinBlob.MAX_LENGTH} digits")
        }
        val params = calibrate()
        val salt = ByteArray(Argon2idKdf.SALT_BYTES).also(random::nextBytes)
        val pinKey = kdf.derive(pin, salt, params)
        val inner =
            try {
                gcm.seal(pinKey, vk, PIN_AAD)
            } finally {
                pinKey.fill(0)
            }
        val payload = inner.nonce + inner.ciphertext
        try {
            return PinBlob(params, salt, keystore.pinSeal(payload, PIN_AAD), length)
        } finally {
            payload.fill(0)
            inner.ciphertext.fill(0)
        }
    }

    companion object {
        val PIN_AAD = "stored/pin/v1".toByteArray(Charsets.UTF_8)
        val BIO_AAD = "stored/bio/v1".toByteArray(Charsets.UTF_8)
    }
}
