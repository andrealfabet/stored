package io.github.andrealfabet.stored.crypto

import io.github.andrealfabet.stored.data.KeyBlob
import io.github.andrealfabet.stored.data.KeyBlobStore
import io.github.andrealfabet.stored.data.PinBlob
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

class KeyHierarchyTest {
    @get:Rule
    val tmp = TemporaryFolder()

    private val keystore = FakeKeystoreKeys()
    private val cheap = Argon2Params(memoryKiB = 256, iterations = 1)
    private val hierarchy = KeyHierarchy(keystore, calibrate = { cheap })

    private fun pin(text: String = "482913") = text.toCharArray()

    @Test
    fun correctPinOpensSameVaultKey() {
        val created = hierarchy.createVault(pin())
        val opened = hierarchy.unlockWithPin(pin(), created.pin)
        assertArrayEquals(created.keys.vk, opened.vk)
        assertArrayEquals(created.keys.dbKey, opened.dbKey)
        assertArrayEquals(created.keys.fieldKey, opened.fieldKey)
        assertEquals(32, opened.dbKey.size)
        assertFalse(opened.dbKey.contentEquals(opened.fieldKey))
        assertTrue("Keystore layer must be used", keystore.pinOperations >= 2)
    }

    @Test
    fun wrongPinFailsAtInnerTag() {
        val created = hierarchy.createVault(pin())
        assertThrows(WrongPinException::class.java) { hierarchy.unlockWithPin(pin("482914"), created.pin) }
        assertThrows(WrongPinException::class.java) { hierarchy.unlockWithPin(pin("1234567890123456"), created.pin) }
    }

    @Test
    fun damagedOuterLayerIsNotAWrongPin() {
        val created = hierarchy.createVault(pin())
        val ct =
            created.pin.outer.ciphertext
                .copyOf()
                .also { it[5] = (it[5].toInt() xor 1).toByte() }
        val outer = SealedBox(created.pin.outer.nonce, ct)
        val damaged = PinBlob(created.pin.params, created.pin.salt, outer, created.pin.length)
        assertThrows(AuthenticationFailedException::class.java) { hierarchy.unlockWithPin(pin(), damaged) }
    }

    @Test
    fun blobNeedsThisDevicesKeystore() {
        val created = hierarchy.createVault(pin())
        val otherDevice = KeyHierarchy(FakeKeystoreKeys(), calibrate = { cheap })
        assertThrows(KeyUnavailableException::class.java) { otherDevice.unlockWithPin(pin(), created.pin) }
    }

    @Test
    fun vaultKeyIsNeverWrittenInTheClear() {
        val created = hierarchy.createVault(pin())
        val dir = File(tmp.root, "vault")
        KeyBlobStore(dir).write(KeyBlob(setupComplete = true, pin = created.pin))
        val onDisk = File(dir, "keys.json").readBytes()
        val text = onDisk.decodeToString()
        for (secret in listOf(created.keys.vk, created.keys.dbKey, created.keys.fieldKey)) {
            assertFalse(containsBytes(onDisk, secret))
            assertFalse(
                text.contains(
                    java.util.Base64
                        .getEncoder()
                        .encodeToString(secret),
                ),
            )
        }
        // The stored blob is only the Keystore seal; its plaintext is never the VK itself.
        assertFalse(containsBytes(created.pin.outer.ciphertext, created.keys.vk))
    }

    @Test
    fun pinBuffersAreWiped() {
        val createPin = pin()
        val created = hierarchy.createVault(createPin)
        assertTrue(createPin.all { it == '\u0000' })

        val unlockPin = pin()
        hierarchy.unlockWithPin(unlockPin, created.pin)
        assertTrue(unlockPin.all { it == '\u0000' })

        val wrongPin = pin("000000")
        assertThrows(WrongPinException::class.java) { hierarchy.unlockWithPin(wrongPin, created.pin) }
        assertTrue(wrongPin.all { it == '\u0000' })
    }

    @Test
    fun blobRecordsPinLength() {
        assertEquals(6, hierarchy.createVault(pin("482913")).pin.length)
        assertEquals(16, hierarchy.createVault(pin("1234567890123456")).pin.length)
    }

    @Test
    fun pinOutsideSixToSixteenDigitsIsRejectedAndWiped() {
        for (text in listOf("12345", "12345678901234567")) {
            val typed = pin(text)
            assertThrows(IllegalArgumentException::class.java) { hierarchy.createVault(typed) }
            assertTrue(typed.all { it == '\u0000' })
        }
    }

    @Test
    fun blobCarriesCalibratedParamsAndFreshSalt() {
        val a = hierarchy.createVault(pin())
        val b = hierarchy.createVault(pin())
        assertEquals(cheap, a.pin.params)
        assertEquals(16, a.pin.salt.size)
        assertFalse(a.pin.salt.contentEquals(b.pin.salt))
        assertFalse(a.keys.vk.contentEquals(b.keys.vk))
    }

    @Test
    fun belowTargetOnlyWhenFastAndNotAtTheMaximum() {
        val low = Argon2Params(64 * 1024, 2)
        assertTrue(hierarchy.isBelowTarget(low, 299))
        assertFalse(hierarchy.isBelowTarget(low, 300))
        assertFalse(hierarchy.isBelowTarget(Argon2Params(64 * 1024, 10), 100))
        assertTrue(hierarchy.isBelowTarget(Argon2Params(32 * 1024, 10), 100))
    }

    @Test
    fun strongerParamsNeverLowerTheCost() {
        fun calibratedTo(params: Argon2Params) = KeyHierarchy(keystore, calibrate = { params })
        val current = Argon2Params(64 * 1024, 3)
        val higher = Argon2Params(64 * 1024, 4)
        assertEquals(higher, calibratedTo(higher).strongerParams(current))
        assertNull(calibratedTo(current).strongerParams(current))
        assertNull(calibratedTo(Argon2Params(64 * 1024, 2)).strongerParams(current))
        assertNull("less memory", calibratedTo(Argon2Params(32 * 1024, 10)).strongerParams(current))
        assertNull("more memory, less work", calibratedTo(current).strongerParams(Argon2Params(32 * 1024, 8)))
    }

    @Test
    fun rewrapKeepsTheVaultKeyAndThePinUnderNewCosts() {
        val created = hierarchy.createVault(pin())
        val typed = pin()
        val stronger = cheap.copy(iterations = cheap.iterations + 1)

        val blob = hierarchy.rewrapPin(created.keys.vk, typed, stronger)

        assertEquals(stronger, blob.params)
        assertEquals(created.pin.length, blob.length)
        assertFalse(blob.salt.contentEquals(created.pin.salt))
        assertTrue(typed.all { it == '\u0000' })
        assertArrayEquals(created.keys.vk, hierarchy.unlockWithPin(pin(), blob).vk)
    }

    @Test
    fun changePinKeepsDbKeyAndSwapsPin() {
        var calibrations = 0
        val counting =
            KeyHierarchy(keystore, calibrate = {
                calibrations++
                cheap
            })
        val created = counting.createVault(pin())
        val dbKeyBefore = created.keys.dbKey.copyOf()

        val changed = counting.changePin(pin(), pin("90817263"), created.pin)
        assertEquals(2, calibrations)
        assertFalse(changed.salt.contentEquals(created.pin.salt))
        assertEquals(6, created.pin.length)
        assertEquals("REQ-5.11: Ganti PIN updates the stored length", 8, changed.length)

        val opened = counting.unlockWithPin(pin("90817263"), changed)
        assertArrayEquals(dbKeyBefore, opened.dbKey)
        assertArrayEquals(created.keys.fieldKey, opened.fieldKey)
        assertThrows(WrongPinException::class.java) { counting.unlockWithPin(pin(), changed) }
    }

    @Test
    fun changePinWithWrongOldPinFailsAndWipesBoth() {
        val created = hierarchy.createVault(pin())
        val oldPin = pin("111111")
        val newPin = pin("222222")
        assertThrows(WrongPinException::class.java) { hierarchy.changePin(oldPin, newPin, created.pin) }
        assertTrue(oldPin.all { it == '\u0000' })
        assertTrue(newPin.all { it == '\u0000' })
        // The original blob still opens with the original PIN.
        assertArrayEquals(created.keys.vk, hierarchy.unlockWithPin(pin(), created.pin).vk)
    }

    @Test
    fun biometricRoundTrip() {
        val created = hierarchy.createVault(pin())
        val bio = hierarchy.sealForBiometric(hierarchy.biometricEnrollCipher(), created.keys)
        assertTrue(keystore.hasBioKey())
        val opened = hierarchy.unlockWithBiometric(hierarchy.biometricUnlockCipher(bio), bio)
        assertArrayEquals(created.keys.vk, opened.vk)
        assertArrayEquals(created.keys.dbKey, opened.dbKey)
        assertFalse(containsBytes(bio.ciphertext, created.keys.vk))
    }

    @Test
    fun bioBlobDoesNotOpenThroughPinPath() {
        val created = hierarchy.createVault(pin())
        val bio = hierarchy.sealForBiometric(hierarchy.biometricEnrollCipher(), created.keys)
        val swapped = PinBlob(created.pin.params, created.pin.salt, bio, created.pin.length)
        assertThrows(AuthenticationFailedException::class.java) { hierarchy.unlockWithPin(pin(), swapped) }
    }

    @Test
    fun pinBlobDoesNotOpenThroughBioPath() {
        val created = hierarchy.createVault(pin())
        hierarchy.sealForBiometric(hierarchy.biometricEnrollCipher(), created.keys)
        val pinOuter = created.pin.outer
        assertThrows(AuthenticationFailedException::class.java) {
            hierarchy.unlockWithBiometric(hierarchy.biometricUnlockCipher(pinOuter), pinOuter)
        }
    }

    @Test
    fun bioAadIsBound() {
        val created = hierarchy.createVault(pin())
        val box = AuthenticatedCipher.seal(keystore.bioEncryptCipher(), created.keys.vk, KeyHierarchy.PIN_AAD)
        assertThrows(AuthenticationFailedException::class.java) {
            hierarchy.unlockWithBiometric(hierarchy.biometricUnlockCipher(box), box)
        }
    }

    @Test
    fun disableBiometricRemovesKeyButKeepsPin() {
        val created = hierarchy.createVault(pin())
        val bio = hierarchy.sealForBiometric(hierarchy.biometricEnrollCipher(), created.keys)
        hierarchy.disableBiometric()
        assertFalse(keystore.hasBioKey())
        assertThrows(BiometricKeyInvalidatedException::class.java) { hierarchy.biometricUnlockCipher(bio) }
        assertArrayEquals(created.keys.vk, hierarchy.unlockWithPin(pin(), created.pin).vk)
    }

    @Test
    fun newEnrollmentInvalidatesBiometric() {
        val created = hierarchy.createVault(pin())
        val bio = hierarchy.sealForBiometric(hierarchy.biometricEnrollCipher(), created.keys)
        keystore.invalidateBioKey()
        assertThrows(BiometricKeyInvalidatedException::class.java) { hierarchy.biometricUnlockCipher(bio) }
    }

    @Test
    fun wipeZeroesAllKeys() {
        val keys = hierarchy.createVault(pin()).keys
        keys.wipe()
        for (k in listOf(keys.vk, keys.dbKey, keys.fieldKey)) assertTrue(k.all { it == 0.toByte() })
    }

    private fun containsBytes(
        haystack: ByteArray,
        needle: ByteArray,
    ): Boolean = (0..haystack.size - needle.size).any { i -> needle.indices.all { haystack[i + it] == needle[it] } }
}
