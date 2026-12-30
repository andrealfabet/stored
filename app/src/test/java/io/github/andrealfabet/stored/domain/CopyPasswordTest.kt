package io.github.andrealfabet.stored.domain

import io.github.andrealfabet.stored.data.EntryFields
import io.github.andrealfabet.stored.data.FakeEntryVersions
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** Task 18.6: REQ-14.1, REQ-14.4. */
class CopyPasswordTest {
    private val store = FakeEntryVersions()

    /** Records what was copied (a copy) and the array itself, to check it is wiped afterwards. */
    private class RecordingClipboard : SecretClipboard {
        val copied = mutableListOf<CharArray>()
        val given = mutableListOf<CharArray>()

        override fun copySecret(chars: CharArray) {
            copied += chars.copyOf()
            given += chars
        }
    }

    private val clipboard = RecordingClipboard()
    private val copy = CopyPassword(store, clipboard)

    private val fields = EntryFields("GitHub", null, null)

    private suspend fun entry(password: String) = store.create(fields, password.toCharArray())

    @Test
    fun copiesTheCurrentPasswordOnce() =
        runBlocking {
            val id = entry("first")
            store.newVersion(id, fields, "second".toCharArray())
            assertEquals(CopyResult.Copied, copy(id))
            assertEquals(1, clipboard.copied.size)
            assertArrayEquals("second".toCharArray(), clipboard.copied.single())
        }

    @Test
    fun passwordIsWipedAfterCopying() =
        runBlocking {
            val id = entry("k7#Qm2vX!pL9")
            copy(id)
            assertTrue(clipboard.given.single().all { it == '\u0000' })
            assertTrue(store.handedOut.single().all { it == '\u0000' })
        }

    @Test
    fun tamperedValueIsReadFailedAndNothingIsCopied() =
        runBlocking {
            val id = entry("pw")
            store.tampered += id
            assertEquals(CopyResult.ReadFailed, copy(id))
            assertTrue(clipboard.copied.isEmpty())
        }

    @Test
    fun goneEntryOrLockedVaultCopiesNothing() =
        runBlocking {
            assertEquals(CopyResult.NotCopied, copy("gone"))
            val id = entry("pw")
            store.locked = true
            assertEquals(CopyResult.NotCopied, copy(id))
            assertTrue(clipboard.copied.isEmpty())
        }

    @Test
    fun passwordIsWipedEvenIfTheClipboardThrows() =
        runBlocking {
            val id = entry("pw")
            var given: CharArray? = null
            val failing =
                CopyPassword(store) { chars ->
                    given = chars
                    error("clipboard unavailable")
                }
            runCatching { failing(id) }
            assertTrue(given!!.all { it == '\u0000' })
        }
}
