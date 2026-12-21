package io.github.andrealfabet.stored.data

import io.github.andrealfabet.stored.crypto.Argon2Params
import io.github.andrealfabet.stored.crypto.SealedBox
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonObject
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

class KeyBlobStoreTest {
    @get:Rule
    val tmp = TemporaryFolder()

    private val dir by lazy { File(tmp.root, "vault") }
    private val store by lazy { KeyBlobStore(dir) }
    private val keysFile by lazy { File(dir, "keys.json") }

    private val pin =
        PinBlob(
            params = Argon2Params(memoryKiB = 65536, iterations = 3, parallelism = 1),
            salt = ByteArray(16) { it.toByte() },
            outer = SealedBox(ByteArray(12) { 7 }, ByteArray(60) { (it * 3).toByte() }),
            length = 8,
        )
    private val bio = SealedBox(ByteArray(12) { 9 }, ByteArray(48) { (it + 100).toByte() })

    @Test
    fun missingFileReadsAsMissing() {
        assertEquals(KeyBlobRead.Missing, store.read())
    }

    @Test
    fun roundTripWithAndWithoutBio() {
        store.write(KeyBlob(setupComplete = false, pin = pin))
        val first = (store.read() as KeyBlobRead.Present).blob
        assertFalse(first.setupComplete)
        assertEquals(pin.params, first.pin.params)
        assertArrayEquals(pin.salt, first.pin.salt)
        assertArrayEquals(pin.outer.nonce, first.pin.outer.nonce)
        assertArrayEquals(pin.outer.ciphertext, first.pin.outer.ciphertext)
        assertEquals(8, first.pin.length)
        assertNull(first.bio)

        store.write(first.copy(bio = bio))
        val second = (store.read() as KeyBlobRead.Present).blob
        assertArrayEquals(bio.nonce, second.bio!!.nonce)
        assertArrayEquals(bio.ciphertext, second.bio!!.ciphertext)
    }

    @Test
    fun markSetupCompleteKeepsEverythingElse() {
        store.write(KeyBlob(setupComplete = false, pin = pin, bio = bio))
        store.markSetupComplete()
        val blob = (store.read() as KeyBlobRead.Present).blob
        assertTrue(blob.setupComplete)
        assertArrayEquals(pin.outer.ciphertext, blob.pin.outer.ciphertext)
        assertArrayEquals(bio.ciphertext, blob.bio!!.ciphertext)
    }

    @Test
    fun fileHoldsOnlyKeyMaterialFields() {
        store.write(KeyBlob(setupComplete = true, pin = pin, bio = bio))
        val root = Json.parseToJsonElement(keysFile.readText()).jsonObject
        assertEquals(setOf("v", "setupComplete", "pin", "bio"), root.keys)
        assertEquals(setOf("kdf", "m", "t", "p", "salt", "len", "outerIv", "outer"), (root["pin"] as JsonObject).keys)
        assertEquals(setOf("iv", "ct"), (root["bio"] as JsonObject).keys)
    }

    @Test
    fun bioFieldIsAbsentWhenOff() {
        store.write(KeyBlob(setupComplete = true, pin = pin))
        val root = Json.parseToJsonElement(keysFile.readText()).jsonObject
        assertFalse("bio" in root.keys)
    }

    @Test
    fun corruptFilesReadAsCorruptNotCrash() {
        val valid =
            run {
                store.write(KeyBlob(setupComplete = true, pin = pin))
                keysFile.readText()
            }
        val cases =
            listOf(
                "",
                "not json",
                "{}",
                valid.replace("\"v\":1", "\"v\":2"),
                valid.replace("argon2id", "scrypt"),
                valid.replace("\"setupComplete\":true", "\"setupComplete\":true,\"entries\":3"),
                valid.replace(Regex("\"outerIv\":\"[^\"]*\""), "\"outerIv\":\"AAAA\""),
                valid.replace(Regex("\"salt\":\"[^\"]*\""), "\"salt\":\"%%%\""),
                valid.replace(Regex("\"t\":\\d+"), "\"t\":0"),
                // REQ-5.11: the PIN length is required and must be 6-16.
                valid.replace(Regex("\"len\":\\d+,"), ""),
                valid.replace(Regex("\"len\":\\d+"), "\"len\":5"),
                valid.replace(Regex("\"len\":\\d+"), "\"len\":17"),
                valid.substring(0, valid.length / 2),
            )
        for (text in cases) {
            keysFile.writeText(text)
            assertTrue("expected Corrupt for: $text", store.read() is KeyBlobRead.Corrupt)
        }
    }

    @Test
    fun interruptedWriteLeavesOldFileReadable() {
        store.write(KeyBlob(setupComplete = true, pin = pin))
        File(dir, "keys.json.new").writeText("{\"v\":1,\"setupComp")
        val blob = (store.read() as KeyBlobRead.Present).blob
        assertTrue(blob.setupComplete)
        assertFalse(File(dir, "keys.json.new").exists())
    }

    @Test
    fun wipeRemovesFile() {
        store.write(KeyBlob(setupComplete = true, pin = pin))
        assertTrue(keysFile.exists())
        store.wipe()
        assertFalse(keysFile.exists())
        assertEquals(KeyBlobRead.Missing, store.read())
        assertTrue(dir.listFiles().orEmpty().isEmpty())
    }
}
