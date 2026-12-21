package io.github.andrealfabet.stored.data

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

/** Task 18.4 against Room + SQLCipher: REQ-16.4, REQ-16.5, REQ-17.5, REQ-18.6, REQ-18.10. */
@RunWith(AndroidJUnit4::class)
class EntryDeleteAndOrderTest {
    private val context: Context = ApplicationProvider.getApplicationContext()
    private val name = "stored-entry-delete-test.db"
    private val fieldKey = ByteArray(32) { (it * 3 + 7).toByte() }

    private lateinit var open: OpenDatabase
    private lateinit var repo: EntryRepository
    private val dao get() = open.db.entryDao()

    @Before
    fun setUp() {
        context.deleteDatabase(name)
        open = StoredDatabase.open(context, ByteArray(32) { (it * 5 + 1).toByte() }, name)
        repo = EntryRepository(dao = dao, fieldKeyCopy = { fieldKey.copyOf() })
    }

    @After
    fun tearDown() {
        open.close()
        context.deleteDatabase(name)
    }

    private suspend fun add(title: String): String = repo.create(EntryFields(title, null, null), title.toCharArray())

    private suspend fun listedIds() =
        repo
            .observeRows()
            .first()
            .map { it.id }
            .toSet()

    @Test
    fun softDeleteHidesAndRestoreBringsBackWithoutNewVersion() =
        runBlocking {
            val a = add("Alpha")
            val b = add("Bravo")
            val before = dao.sortIndexes().associate { it.id to it.sortIndex }

            assertEquals(1, repo.softDelete(listOf(a)))
            assertEquals(setOf(b), listedIds())
            assertEquals(1, repo.observeLiveCount().first())

            assertEquals(1, repo.restore(listOf(a)))
            assertEquals(setOf(a, b), listedIds())
            assertEquals(1, dao.versionsOf(a).size)
            assertEquals(before, dao.sortIndexes().associate { it.id to it.sortIndex })
            assertArrayEquals("Alpha".toCharArray(), repo.decryptCurrent(a))
        }

    @Test
    fun softDeleteOfManyIsOneCall() =
        runBlocking {
            val ids = listOf(add("A"), add("B"), add("C"))
            val keep = add("D")
            assertEquals(3, repo.softDelete(ids))
            assertEquals(setOf(keep), listedIds())
            // Marking again changes nothing.
            assertEquals(0, repo.softDelete(ids))
        }

    @Test
    fun purgeDeletesMarkedEntriesWithAllVersions() =
        runBlocking {
            val a = add("Alpha")
            repo.newVersion(a, EntryFields("Alpha 2", null, null), "x".toCharArray())
            val b = add("Bravo")
            repo.softDelete(listOf(a))

            assertEquals(1, repo.purge(listOf(a, b)))
            assertTrue(dao.versionsOf(a).isEmpty())
            assertEquals(1, dao.versionsOf(b).size)
            assertEquals(setOf(b), dao.sortIndexes().map { it.id }.toSet())
        }

    @Test
    fun purgeLeavesARestoredEntryAlone() =
        runBlocking {
            val a = add("Alpha")
            repo.softDelete(listOf(a))
            repo.restore(listOf(a))
            assertEquals(0, repo.purge(listOf(a)))
            assertEquals(setOf(a), listedIds())
        }

    @Test
    fun applyManualOrderRenumbersOnlyChangedRowsAndLeavesVersionsAlone() =
        runBlocking {
            val c = add("C")
            val b = add("B")
            val a = add("A")
            // Freshly created: a above b above c.
            assertEquals(3, repo.applyManualOrder(listOf(a, b, c)))
            assertEquals(mapOf(a to 0L, b to 1L, c to 2L), repo.sortIndexes())
            val versionsBefore = listOf(a, b, c).associateWith { dao.versionsOf(it) }

            // Move c to the top: all three positions shift.
            assertEquals(3, repo.applyManualOrder(listOf(c, a, b)))
            assertEquals(mapOf(c to 0L, a to 1L, b to 2L), repo.sortIndexes())
            // Same order again: nothing to write.
            assertEquals(0, repo.applyManualOrder(listOf(c, a, b)))

            for ((id, before) in versionsBefore) {
                val after = dao.versionsOf(id)
                assertEquals(before.map { it.id to it.versionNo }, after.map { it.id to it.versionNo })
            }
        }

    @Test
    fun applyManualOrderIsAllOrNothing() =
        runBlocking<Unit> {
            val a = add("A")
            val b = add("B")
            val deleted = add("Gone")
            repo.softDelete(listOf(deleted))
            val before = repo.sortIndexes()

            assertThrows(IllegalArgumentException::class.java) {
                runBlocking { repo.applyManualOrder(listOf(b, a, deleted)) }
            }
            assertThrows(IllegalArgumentException::class.java) {
                runBlocking { repo.applyManualOrder(listOf(b, a, b)) }
            }
            assertEquals(before, repo.sortIndexes())
        }

    @Test
    fun snapshotRestoresTheOldOrder() =
        runBlocking {
            val a = add("A")
            val b = add("B")
            val snapshot = repo.sortIndexes()
            repo.applyManualOrder(listOf(a, b))
            repo.restoreSortIndexes(snapshot)
            assertEquals(snapshot, repo.sortIndexes())
        }

    @Test
    fun softDeletedEntryKeepsItsSortIndex() =
        runBlocking {
            val a = add("A")
            val b = add("B")
            repo.applyManualOrder(listOf(a, b))
            repo.softDelete(listOf(a))
            repo.applyManualOrder(listOf(b))
            assertEquals(mapOf(a to 0L, b to 0L), repo.sortIndexes())
        }
}
