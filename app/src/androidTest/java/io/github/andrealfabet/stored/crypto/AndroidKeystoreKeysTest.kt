package io.github.andrealfabet.stored.crypto

import android.os.Build
import android.security.keystore.KeyInfo
import android.security.keystore.KeyProperties
import androidx.biometric.BiometricManager
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.After
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Test
import org.junit.runner.RunWith
import java.security.KeyStore
import javax.crypto.SecretKey
import javax.crypto.SecretKeyFactory

/**
 * Runs the shared [KeystoreKeysContract] on the real AndroidKeyStore. Uses test aliases and a biometric
 * key without user authentication, because emulators in CI have no enrolled fingerprint.
 */
@RunWith(AndroidJUnit4::class)
class AndroidKeystoreKeysTest : KeystoreKeysContract() {
    override fun createKeys(): KeystoreKeys = testKeys(preferStrongBox = false)

    @After
    fun tearDownKeys() {
        keys.deleteAll()
    }

    @Test
    fun strongBoxRequestFallsBackToTeeWhenUnavailable() {
        // Emulators have no StrongBox: generation must fall back to the TEE instead of failing.
        // On a device with StrongBox the key lands there; both must work the same way.
        val strongBoxKeys = testKeys(preferStrongBox = true)
        try {
            val aad = "stored/pin/v1".toByteArray()
            val box = strongBoxKeys.pinSeal(byteArrayOf(9, 8, 7), aad)
            assertArrayEquals(byteArrayOf(9, 8, 7), strongBoxKeys.pinOpen(box, aad))
        } finally {
            strongBoxKeys.deleteAll()
        }
    }

    @Test
    fun deleteAllRemovesAliasesFromKeyStore() {
        val android = keys as AndroidKeystoreKeys
        android.pinSeal(byteArrayOf(1), "a".toByteArray())
        android.bioEncryptCipher()
        val store = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
        assertTrue(store.containsAlias(android.pinAlias))
        assertTrue(store.containsAlias(android.bioAlias))

        android.deleteAll()
        assertFalse(store.containsAlias(android.pinAlias))
        assertFalse(store.containsAlias(android.bioAlias))
    }

    /**
     * Audit T4: the real fingerprint key asks for a strong biometric on every use and dies with a new enrolment
     * (REQ-4.5). Such a key can only be made on a device with a fingerprint, so CI emulators skip this.
     */
    @Test
    fun fingerprintKeyNeedsAuthPerUseAndDiesWithANewEnrolment() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val strong = BiometricManager.Authenticators.BIOMETRIC_STRONG
        val enrolled = BiometricManager.from(context).canAuthenticate(strong) == BiometricManager.BIOMETRIC_SUCCESS
        assumeTrue("No fingerprint enrolled", enrolled)

        val real = testKeys(preferStrongBox = false, bioRequiresAuth = true)
        try {
            real.bioEncryptCipher()
            val store = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
            val key = store.getKey(real.bioAlias, null) as SecretKey
            val factory = SecretKeyFactory.getInstance(key.algorithm, "AndroidKeyStore")
            val info = factory.getKeySpec(key, KeyInfo::class.java) as KeyInfo
            assertTrue(info.isInvalidatedByBiometricEnrollment)
            assertTrue(info.isUserAuthenticationRequired)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                assertEquals(KeyProperties.AUTH_BIOMETRIC_STRONG, info.userAuthenticationType)
            }
            assertTrue("Auth per use", info.userAuthenticationValidityDurationSeconds <= 0)
        } finally {
            real.deleteAll()
        }
    }

    private fun testKeys(
        preferStrongBox: Boolean,
        bioRequiresAuth: Boolean = false,
    ) = AndroidKeystoreKeys(preferStrongBox, aliasPrefix = "stored.test", bioRequiresAuth)
}
