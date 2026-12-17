package io.github.andrealfabet.stored.crypto

import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.After
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import java.security.KeyStore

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

    private fun testKeys(preferStrongBox: Boolean) =
        AndroidKeystoreKeys(preferStrongBox = preferStrongBox, aliasPrefix = "stored.test", bioRequiresAuth = false)
}
