package io.github.andrealfabet.stored.domain

import io.github.andrealfabet.stored.data.EntryFields
import io.github.andrealfabet.stored.data.FakeEntryVersions
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

/** Task 18.6: REQ-13.7 to REQ-13.10. */
class SaveEntryVersionTest {
    private val store = FakeEntryVersions()
    private val save = SaveEntryVersion(store)

    private fun draft(
        title: String = "GitHub",
        url: String = "github.com",
        username: String = "dev.budi",
        password: String = "k7#Qm2vX!pL9",
    ) = EntryDraft(title, url, username, password.toCharArray())

    @Test
    fun newDraftCreatesVersionOne() =
        runBlocking {
            val result = save(null, draft()) as SaveResult.Created
            val v = store.versions.getValue(result.entryId).single()
            assertEquals(1, v.versionNo)
            assertEquals(EntryFields("GitHub", "github.com", "dev.budi"), v.fields)
            assertArrayEquals("k7#Qm2vX!pL9".toCharArray(), v.password)
        }

    @Test
    fun fieldsAreTrimmedAndEmptyOnesBecomeNull() =
        runBlocking {
            val result = save(null, draft(title = "  Wi-Fi kantor ", url = "   ", username = "")) as SaveResult.Created
            assertEquals(
                EntryFields("Wi-Fi kantor", null, null),
                store.versions
                    .getValue(result.entryId)
                    .single()
                    .fields,
            )
        }

    @Test
    fun passwordIsKeptExactlyAsTyped() =
        runBlocking {
            val result = save(null, draft(password = "  spaced pw  ")) as SaveResult.Created
            assertArrayEquals(
                "  spaced pw  ".toCharArray(),
                store.versions
                    .getValue(result.entryId)
                    .single()
                    .password,
            )
        }

    @Test
    fun blankTitleOrEmptyPasswordIsRefused() {
        assertThrows(IllegalArgumentException::class.java) { runBlocking { save(null, draft(title = "   ")) } }
        assertThrows(IllegalArgumentException::class.java) { runBlocking { save(null, draft(password = "")) } }
        assertEquals(0, store.writes)
    }

    @Test
    fun unchangedDraftWritesNothing() =
        runBlocking {
            val id = (save(null, draft()) as SaveResult.Created).entryId
            // Only surrounding spaces differ: after trimming it is the same version.
            assertEquals(SaveResult.Unchanged, save(id, draft(title = " GitHub ", url = "github.com ")))
            assertEquals(1, store.writes)
            assertEquals(1, store.versions.getValue(id).size)
        }

    @Test
    fun changedFieldOrPasswordWritesTheNextVersion() =
        runBlocking {
            val id = (save(null, draft()) as SaveResult.Created).entryId
            assertEquals(SaveResult.Updated(2), save(id, draft(username = "")))
            assertEquals(SaveResult.Updated(3), save(id, draft(username = "", password = "new-password")))
            assertEquals(listOf(1, 2, 3), store.versions.getValue(id).map { it.versionNo })
            assertEquals(
                null,
                store.versions
                    .getValue(id)[1]
                    .fields.username,
            )
        }

    @Test
    fun passwordOnlyChangeIsNotUnchanged() =
        runBlocking {
            val id = (save(null, draft(password = "abc")) as SaveResult.Created).entryId
            assertEquals(SaveResult.Updated(2), save(id, draft(password = "abcd")))
        }

    @Test
    fun decryptedPasswordForTheComparisonIsWiped() =
        runBlocking {
            val id = (save(null, draft()) as SaveResult.Created).entryId
            save(id, draft())
            save(id, draft(password = "other"))
            assertEquals(2, store.handedOut.size)
            assertTrue(store.handedOut.all { chars -> chars.all { it == '\u0000' } })
        }

    @Test
    fun draftPasswordIsLeftToTheCaller() =
        runBlocking {
            val typed = draft()
            save(null, typed)
            assertArrayEquals("k7#Qm2vX!pL9".toCharArray(), typed.password)
        }

    @Test
    fun missingEntryFails() {
        assertThrows(IllegalStateException::class.java) { runBlocking { save("gone", draft()) } }
    }

    @Test
    fun constantTimeEqualsComparesWholeArrays() {
        assertTrue(SaveEntryVersion.constantTimeEquals("abc".toCharArray(), "abc".toCharArray()))
        assertFalse(SaveEntryVersion.constantTimeEquals("abc".toCharArray(), "abd".toCharArray()))
        assertFalse(SaveEntryVersion.constantTimeEquals("abc".toCharArray(), "abcd".toCharArray()))
        assertFalse(SaveEntryVersion.constantTimeEquals("abc".toCharArray(), CharArray(0)))
        assertTrue(SaveEntryVersion.constantTimeEquals(CharArray(0), CharArray(0)))
    }
}
