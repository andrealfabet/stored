package io.github.andrealfabet.stored.domain

import io.github.andrealfabet.stored.data.EntryFields
import io.github.andrealfabet.stored.data.FakeEntryVersions
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** Task 24.4: Pulihkan (REQ-24.2 to REQ-24.4, REQ-24.6, REQ-24.7, ADR-21). */
class RestoreVersionTest {
    private val store = FakeEntryVersions()
    private val restore = RestoreVersion(store)

    private val v1 = EntryFields("GitHub", "github.com", "budi-dev")
    private val v2 = EntryFields("GitHub", "github.com", "dev.budi")

    /** v1 (budi-dev, "one"), v2 (dev.budi, "two"). */
    private suspend fun twoVersions(): String {
        val id = store.create(v1, "one".toCharArray())
        store.newVersion(id, v2, "two".toCharArray())
        return id
    }

    private fun allWiped() = store.handedOut.all { chars -> chars.all { it == '\u0000' } }

    @Test
    fun writesExactlyOneVersionWithTheOldContentAndANote() =
        runTest {
            val id = twoVersions()
            val writesBefore = store.writes
            assertEquals(RestoreResult.Restored(from = 1, newVersionNo = 3), restore(id, 1))
            assertEquals(writesBefore + 1, store.writes)
            val written = store.versions.getValue(id).last()
            assertEquals(3, written.versionNo)
            assertEquals(v1, written.fields)
            assertEquals("one", written.password.concatToString())
            assertEquals("restored:1", written.changeNote)
            assertTrue(allWiped())
        }

    @Test
    fun olderVersionsAreLeftAlone() =
        runTest {
            val id = twoVersions()
            val before = store.versions.getValue(id).map { Triple(it.fields, it.password.concatToString(), it.at) }
            restore(id, 1)
            val after =
                store.versions
                    .getValue(id)
                    .take(2)
                    .map { Triple(it.fields, it.password.concatToString(), it.at) }
            assertEquals(before, after)
        }

    @Test
    fun sameContentAsCurrentWritesNothing() =
        runTest {
            val id = twoVersions()
            // v3 goes back to v1's content; restoring v1 then changes nothing.
            store.newVersion(id, v1, "one".toCharArray())
            val writesBefore = store.writes
            assertEquals(RestoreResult.Unchanged(1), restore(id, 1))
            assertEquals(RestoreResult.Unchanged(3), restore(id, 3))
            assertEquals(writesBefore, store.writes)
            assertTrue(allWiped())
        }

    @Test
    fun sameFieldsButAnotherPasswordIsRestored() =
        runTest {
            val id = store.create(v1, "one".toCharArray())
            store.newVersion(id, v1, "two".toCharArray())
            assertEquals(RestoreResult.Restored(1, 3), restore(id, 1))
            assertEquals(
                "one",
                store.versions
                    .getValue(id)
                    .last()
                    .password
                    .concatToString(),
            )
        }

    @Test
    fun unreadableVersionIsNotRestored() =
        runTest {
            val id = twoVersions()
            store.tamperedVersions += id to 1
            val writesBefore = store.writes
            assertEquals(RestoreResult.Failed, restore(id, 1))
            assertEquals(writesBefore, store.writes)
            assertTrue(allWiped())
        }

    @Test
    fun unreadableCurrentVersionCountsAsDifferent() =
        runTest {
            val id = twoVersions()
            store.tamperedVersions += id to 2
            assertEquals(RestoreResult.Restored(1, 3), restore(id, 1))
            assertTrue(allWiped())
        }

    @Test
    fun lockedVaultOrMissingVersionWritesNothing() =
        runTest {
            val id = twoVersions()
            val writesBefore = store.writes
            assertEquals(RestoreResult.Failed, restore(id, 9))
            assertEquals(RestoreResult.Failed, restore("no-such-entry", 1))
            store.locked = true
            assertEquals(RestoreResult.Failed, restore(id, 1))
            assertEquals(writesBefore, store.writes)
            assertTrue(allWiped())
        }
}
