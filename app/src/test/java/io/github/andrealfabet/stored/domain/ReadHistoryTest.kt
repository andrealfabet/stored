package io.github.andrealfabet.stored.domain

import io.github.andrealfabet.stored.data.EntryFields
import io.github.andrealfabet.stored.data.FakeEntryVersions
import io.github.andrealfabet.stored.domain.HistoryField.Password
import io.github.andrealfabet.stored.domain.HistoryField.Title
import io.github.andrealfabet.stored.domain.HistoryField.Url
import io.github.andrealfabet.stored.domain.HistoryField.Username
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Task 24.3: the history cards (REQ-23.1 to REQ-23.5, REQ-23.7, REQ-24.1). */
class ReadHistoryTest {
    private val store = FakeEntryVersions()
    private val read = ReadHistory(store, Dispatchers.Unconfined)

    private suspend fun history(id: String) = checkNotNull(read(id).first()).items

    private suspend fun entry(
        fields: EntryFields = EntryFields("GitHub", "github.com", "budi-dev"),
        password: String = "one",
    ) = store.create(fields, password.toCharArray())

    private suspend fun edit(
        id: String,
        fields: EntryFields,
        password: String,
        note: String? = null,
    ) = store.newVersion(id, fields, password.toCharArray(), note)

    @Test
    fun firstVersionIsCreatedAndCurrent() =
        runTest {
            val id = entry()
            val only = history(id).single()
            assertEquals(1, only.versionNo)
            assertTrue(only.created)
            assertTrue(only.current)
            assertTrue(only.changes.isEmpty())
            assertFalse(only.canRestore)
        }

    @Test
    fun eachFieldOnItsOwn() =
        runTest {
            val id = entry()
            edit(id, EntryFields("GitHub Pro", "github.com", "budi-dev"), "one")
            edit(id, EntryFields("GitHub Pro", "github.io", "budi-dev"), "one")
            edit(id, EntryFields("GitHub Pro", "github.io", "dev.budi"), "one")
            edit(id, EntryFields("GitHub Pro", "github.io", "dev.budi"), "two")
            val items = history(id)
            assertEquals(listOf(5, 4, 3, 2, 1), items.map { it.versionNo })
            assertEquals(setOf(Password), items[0].changes)
            assertEquals(setOf(Username), items[1].changes)
            assertEquals(setOf(Url), items[2].changes)
            assertEquals(setOf(Title), items[3].changes)
            assertEquals(listOf(FieldDiff(Username, "budi-dev", "dev.budi")), items[1].diffs)
            assertEquals(listOf(FieldDiff(Title, "GitHub", "GitHub Pro")), items[3].diffs)
            // The password never appears as a diff, only as a change (REQ-23.5).
            assertTrue(items.flatMap { it.diffs }.none { it.field == Password })
        }

    @Test
    fun severalAtOnceAndEmptyValues() =
        runTest {
            val id = entry(EntryFields("GitHub", null, "budi-dev"))
            edit(id, EntryFields("GitHub", "github.com", null), "two")
            val newest = history(id).first()
            assertEquals(setOf(Url, Username, Password), newest.changes)
            assertEquals(
                listOf(FieldDiff(Url, null, "github.com"), FieldDiff(Username, "budi-dev", null)),
                newest.diffs,
            )
        }

    @Test
    fun onlyThePasswordChanged() =
        runTest {
            val id = entry()
            edit(id, EntryFields("GitHub", "github.com", "budi-dev"), "two")
            val newest = history(id).first()
            assertEquals(setOf(Password), newest.changes)
            assertTrue(newest.diffs.isEmpty())
        }

    @Test
    fun restoredVersionsAreMarkedAndOtherNotesIgnored() =
        runTest {
            val id = entry()
            edit(id, EntryFields("GitHub", "github.com", "x"), "two", note = "something else")
            edit(id, EntryFields("GitHub", "github.com", "budi-dev"), "one", note = restoredNote(1))
            val items = history(id)
            assertEquals(1, items[0].restoredFrom)
            assertNull(items[1].restoredFrom)
            assertNull(items[2].restoredFrom)
        }

    @Test
    fun malformedRestoreNotesAreIgnored() {
        assertEquals(3, restoredFrom("restored:3"))
        listOf(null, "", "restored:", "restored:x", "restored:0", "restored:-1", "Restored:3", "note").forEach {
            assertNull(it, restoredFrom(it))
        }
    }

    @Test
    fun onlyOlderReadableVersionsCanBeRestored() =
        runTest {
            val id = entry()
            edit(id, EntryFields("GitHub", "github.com", "x"), "two")
            edit(id, EntryFields("GitHub", "github.com", "y"), "three")
            store.tamperedVersions += id to 2
            val items = history(id)
            assertEquals(listOf(false, false, true), items.map { it.canRestore })
            assertTrue(items[1].unreadable)
            // v3 is compared with v1, the last readable version.
            assertTrue(Password in items[0].changes)
        }

    @Test
    fun followsNewVersions() =
        runTest {
            val id = entry()
            assertEquals(1, history(id).size)
            edit(id, EntryFields("GitHub", "github.com", "x"), "one")
            assertEquals(listOf(2, 1), history(id).map { it.versionNo })
            assertTrue(history(id)[0].current)
            assertFalse(history(id)[1].current)
        }

    @Test
    fun unknownEntryHasNoHistory() =
        runTest {
            assertNull(read("no-such-entry").first())
        }

    @Test
    fun titleIsTheCurrentVersionTitle() =
        runTest {
            val id = entry()
            edit(id, EntryFields("GitHub Pro", "github.com", "budi-dev"), "one")
            assertEquals("GitHub Pro", read(id).first()?.title)
        }

    @Test
    fun deletedEntryEmitsNull() =
        runTest {
            val id = entry()
            store.delete(id)
            assertNull(read(id).first())
        }
}
