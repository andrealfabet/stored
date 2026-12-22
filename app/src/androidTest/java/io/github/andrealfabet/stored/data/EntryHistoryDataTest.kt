package io.github.andrealfabet.stored.data

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import io.github.andrealfabet.stored.data.dao.VersionProjection
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.flow.take
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.After
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

/** Task 24.1 against Room + SQLCipher: history queries and `newVersion` with a note (REQ-22.3, REQ-23.1, REQ-24.2). */
@RunWith(AndroidJUnit4::class)
class EntryHistoryDataTest {
    private val context: Context = ApplicationProvider.getApplicationContext()
    private val name = "stored-entry-history-test.db"
    private val dbKey = ByteArray(32) { (it * 5 + 1).toByte() }
    private val fieldKey = ByteArray(32) { (it * 3 + 7).toByte() }

    private lateinit var open: OpenDatabase
    private var clock = 1_000L
    private lateinit var repo: EntryRepository

    @Before
    fun setUp() {
        context.deleteDatabase(name)
        open = StoredDatabase.open(context, dbKey.copyOf(), name)
        repo =
            EntryRepository(
                dao = open.db.entryDao(),
                fieldKeyCopy = { fieldKey.copyOf() },
                now = { clock++ },
                crypto = Dispatchers.Default,
            )
    }

    @After
    fun tearDown() {
        open.close()
        context.deleteDatabase(name)
    }

    /** An entry with three versions: v1 password "one", v2 username changed, v3 password "three". */
    private suspend fun threeVersions(): String {
        val id = repo.create(EntryFields("GitHub", "github.com", "budi-dev"), "one".toCharArray())
        repo.newVersion(id, EntryFields("GitHub", "github.com", "dev.budi"), "one".toCharArray())
        repo.newVersion(id, EntryFields("GitHub", "github.com", "dev.budi"), "three".toCharArray())
        return id
    }

    @Test
    fun historyProjectionHasNoPasswordColumns() {
        val fields = VersionProjection::class.java.declaredFields + VersionInfo::class.java.declaredFields
        val names = fields.map { it.name }
        assertTrue(names.none { it.contains("password", ignoreCase = true) || it.endsWith("Ct") })
    }

    @Test
    fun versionsComeNewestFirstWithTheirFields() =
        runBlocking {
            val id = threeVersions()
            val versions = repo.observeVersions(id).first()
            assertEquals(listOf(3, 2, 1), versions.map { it.versionNo })
            assertEquals(listOf("dev.budi", "dev.budi", "budi-dev"), versions.map { it.fields.username })
            assertTrue(versions.zipWithNext().all { (newer, older) -> newer.createdAt > older.createdAt })
            assertTrue(versions.all { it.changeNote == null })
        }

    @Test
    fun observeVersionsEmitsAgainAfterANewVersion() =
        runBlocking {
            val id = threeVersions()
            val firstSeen = CompletableDeferred<Unit>()
            val emissions =
                async(Dispatchers.Default) {
                    withTimeout(5_000) {
                        repo
                            .observeVersions(id)
                            .onEach { firstSeen.complete(Unit) }
                            .take(2)
                            .toList()
                    }
                }
            firstSeen.await()
            repo.newVersion(id, EntryFields("GitHub", null, null), "four".toCharArray(), changeNote = "restored:1")
            val (before, after) = emissions.await()
            assertEquals(3, before.size)
            assertEquals(listOf(4, 3, 2, 1), after.map { it.versionNo })
            assertEquals("restored:1", after.first().changeNote)
        }

    @Test
    fun decryptVersionReadsTheRightVersion() =
        runBlocking {
            val id = threeVersions()
            assertArrayEquals("one".toCharArray(), repo.decryptVersion(id, 1))
            assertArrayEquals("one".toCharArray(), repo.decryptVersion(id, 2))
            assertArrayEquals("three".toCharArray(), repo.decryptVersion(id, 3))
            assertNull(repo.decryptVersion(id, 4))
            assertNull(repo.decryptVersion("no-such-entry", 1))
        }

    @Test
    fun versionByNumber() =
        runBlocking {
            val id = threeVersions()
            val v2 = repo.version(id, 2)!!
            assertEquals(EntryFields("GitHub", "github.com", "dev.budi"), v2.fields)
            assertNull(repo.version(id, 9))
            // Another entry's versions are not reachable through this id.
            val other = repo.create(EntryFields("Bank", null, null), "x".toCharArray())
            assertEquals("Bank", repo.version(other, 1)!!.fields.title)
            assertEquals("GitHub", repo.version(id, 1)!!.fields.title)
        }

    @Test
    fun changeNoteIsStoredAndSpec2CallersWriteNull() =
        runBlocking {
            val id = repo.create(EntryFields("GitHub", null, null), "one".toCharArray())
            repo.newVersion(id, EntryFields("GitHub", null, "x"), "two".toCharArray())
            repo.newVersion(id, EntryFields("GitHub", null, null), "one".toCharArray(), changeNote = "restored:1")
            val notes =
                open.db
                    .entryDao()
                    .versionsOf(id)
                    .map { it.changeNote }
            assertEquals(listOf(null, null, "restored:1"), notes)
        }
}
