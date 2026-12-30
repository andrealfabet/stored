package io.github.andrealfabet.stored.crypto

import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyPermanentlyInvalidatedException
import android.security.keystore.KeyProperties
import android.security.keystore.StrongBoxUnavailableException
import java.security.KeyStore
import java.security.UnrecoverableKeyException
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

/**
 * [KeystoreKeys] on the AndroidKeyStore: non-exportable AES-256-GCM keys, in StrongBox when the device
 * has one, otherwise in the TEE (REQ-5.2 to REQ-5.4, design.md ADR-2).
 *
 * [aliasPrefix] and [bioRequiresAuth] exist for instrumented tests: tests use their own aliases, and a
 * biometric key without user authentication so the shared contract can run without a fingerprint.
 */
class AndroidKeystoreKeys internal constructor(
    private val preferStrongBox: Boolean,
    aliasPrefix: String,
    private val bioRequiresAuth: Boolean,
) : KeystoreKeys {
    constructor(context: Context) : this(
        preferStrongBox = context.packageManager.hasSystemFeature(PackageManager.FEATURE_STRONGBOX_KEYSTORE),
        aliasPrefix = DEFAULT_PREFIX,
        bioRequiresAuth = true,
    )

    internal val pinAlias = "$aliasPrefix.pin.wrap"
    internal val bioAlias = "$aliasPrefix.bio.wrap"

    private val keyStore: KeyStore = KeyStore.getInstance(PROVIDER).apply { load(null) }

    override fun pinSeal(
        plaintext: ByteArray,
        aad: ByteArray,
    ): SealedBox {
        val key = secretKey(pinAlias) ?: generate(pinAlias, biometric = false)
        val cipher = Cipher.getInstance(AesGcm.TRANSFORMATION).apply { init(Cipher.ENCRYPT_MODE, key) }
        return AuthenticatedCipher.seal(cipher, plaintext, aad)
    }

    override fun pinOpen(
        box: SealedBox,
        aad: ByteArray,
    ): ByteArray {
        val key = secretKey(pinAlias) ?: throw KeyUnavailableException("$pinAlias missing")
        if (box.nonce.size != AesGcm.NONCE_BYTES) throw AuthenticationFailedException()
        val cipher = Cipher.getInstance(AesGcm.TRANSFORMATION)
        cipher.init(Cipher.DECRYPT_MODE, key, GCMParameterSpec(AesGcm.TAG_BITS, box.nonce))
        return AuthenticatedCipher.open(cipher, box.ciphertext, aad)
    }

    override fun hasPinKey() = keyStore.containsAlias(pinAlias)

    override fun bioEncryptCipher(): Cipher {
        deleteBioKey()
        val key = generate(bioAlias, biometric = true)
        return Cipher.getInstance(AesGcm.TRANSFORMATION).apply { init(Cipher.ENCRYPT_MODE, key) }
    }

    override fun bioDecryptCipher(nonce: ByteArray): Cipher =
        try {
            val key = secretKey(bioAlias) ?: throw BiometricKeyInvalidatedException()
            Cipher.getInstance(AesGcm.TRANSFORMATION).apply {
                init(Cipher.DECRYPT_MODE, key, GCMParameterSpec(AesGcm.TAG_BITS, nonce))
            }
        } catch (e: KeyPermanentlyInvalidatedException) {
            throw BiometricKeyInvalidatedException(e)
        } catch (e: UnrecoverableKeyException) {
            throw BiometricKeyInvalidatedException(e)
        }

    override fun hasBioKey() = keyStore.containsAlias(bioAlias)

    override fun deleteBioKey() {
        if (keyStore.containsAlias(bioAlias)) keyStore.deleteEntry(bioAlias)
    }

    override fun deleteAll() {
        deleteBioKey()
        if (keyStore.containsAlias(pinAlias)) keyStore.deleteEntry(pinAlias)
    }

    private fun secretKey(alias: String): SecretKey? = keyStore.getKey(alias, null) as SecretKey?

    /** StrongBox first when the device has it; on [StrongBoxUnavailableException] the TEE (REQ-5.4). */
    private fun generate(
        alias: String,
        biometric: Boolean,
    ): SecretKey {
        val generator = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, PROVIDER)
        if (preferStrongBox) {
            try {
                generator.init(keySpec(alias, biometric && bioRequiresAuth, strongBox = true))
                return generator.generateKey()
            } catch (_: StrongBoxUnavailableException) {
                // Fall through to the TEE.
            }
        }
        generator.init(keySpec(alias, biometric && bioRequiresAuth, strongBox = false))
        return generator.generateKey()
    }

    companion object {
        const val DEFAULT_PREFIX = "stored"
        private const val PROVIDER = "AndroidKeyStore"
    }
}

/** AES-256-GCM key spec. [biometricAuth] adds per-use BIOMETRIC_STRONG and enrollment invalidation. */
private fun keySpec(
    alias: String,
    biometricAuth: Boolean,
    strongBox: Boolean,
): KeyGenParameterSpec {
    val builder =
        KeyGenParameterSpec
            .Builder(alias, KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
            .setKeySize(AesGcm.KEY_BYTES * Byte.SIZE_BITS)
            .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
            .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
            .setRandomizedEncryptionRequired(true)
            .setIsStrongBoxBacked(strongBox)
    if (biometricAuth) {
        builder.setUserAuthenticationRequired(true).setInvalidatedByBiometricEnrollment(true)
        // ADR-2: per-use BIOMETRIC_STRONG. API 29 has no setUserAuthenticationParameters; validity -1
        // means auth per use, which on API 29 is biometric.
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            builder.setUserAuthenticationParameters(0, KeyProperties.AUTH_BIOMETRIC_STRONG)
        } else {
            @Suppress("DEPRECATION")
            builder.setUserAuthenticationValidityDurationSeconds(-1)
        }
    }
    return builder.build()
}
