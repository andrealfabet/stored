package io.github.andrealfabet.stored.crypto

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

class Argon2idKdfTest {
    private val kdf = Argon2idKdf()
    private val cheap = Argon2Params(memoryKiB = 64, iterations = 1)
    private val salt = ByteArray(16) { 0x5a }

    /** RFC 9106 section 5.3, Argon2id test vector. */
    @Test
    fun rfc9106Argon2idVector() {
        val tag =
            kdf.derive(
                password = ByteArray(32) { 0x01 },
                salt = ByteArray(16) { 0x02 },
                params = Argon2Params(memoryKiB = 32, iterations = 3, parallelism = 4),
                outputBytes = 32,
                extras = Argon2Extras(secret = ByteArray(8) { 0x03 }, additional = ByteArray(12) { 0x04 }),
            )
        assertArrayEquals(hex("0d640df58d78766c08c037a34a8b53c9d01ef0452d75b65eb52520e96b01e659"), tag)
    }

    @Test
    fun byteInputIsZeroedAfterUse() {
        val password = "123456".toByteArray()
        kdf.derive(password, salt, cheap)
        assertTrue(password.all { it == 0.toByte() })
    }

    @Test
    fun pinCharArrayIsZeroedAfterUse() {
        val pin = "482913".toCharArray()
        kdf.derive(pin, salt, cheap)
        assertTrue(pin.all { it == '\u0000' })
    }

    @Test
    fun charAndByteInputsAgree() {
        val fromChars = kdf.derive("482913".toCharArray(), salt, cheap)
        val fromBytes = kdf.derive("482913".toByteArray(), salt, cheap)
        assertEquals(32, fromChars.size)
        assertArrayEquals(fromBytes, fromChars)
    }

    @Test
    fun differentPinOrSaltGivesDifferentKey() {
        val base = kdf.derive("482913".toCharArray(), salt, cheap)
        assertFalse(base.contentEquals(kdf.derive("482914".toCharArray(), salt, cheap)))
        assertFalse(base.contentEquals(kdf.derive("482913".toCharArray(), ByteArray(16) { 0x5b }, cheap)))
    }

    @Test
    fun inputIsZeroedEvenWhenParametersAreRejected() {
        val password = "123456".toByteArray()
        assertThrows(IllegalArgumentException::class.java) { kdf.derive(password, ByteArray(4), cheap) }
        assertTrue(password.all { it == 0.toByte() })
    }

    @Test
    fun paramsValidation() {
        assertThrows(IllegalArgumentException::class.java) { Argon2Params(memoryKiB = 64, iterations = 0) }
        assertThrows(IllegalArgumentException::class.java) { Argon2Params(memoryKiB = 7, iterations = 1) }
        assertThrows(IllegalArgumentException::class.java) {
            Argon2Params(memoryKiB = 64, iterations = 1, parallelism = 0)
        }
    }

    private fun hex(s: String) = ByteArray(s.length / 2) { s.substring(it * 2, it * 2 + 2).toInt(16).toByte() }
}
