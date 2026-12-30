package io.github.andrealfabet.stored.data

import io.github.andrealfabet.stored.domain.SortMode
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

/** Each file is written at most once here (see SecurityPrefsTest); repeated writes are in ListPrefsDeviceTest. */
class ListPrefsTest {
    @get:Rule
    val tmp = TemporaryFolder()

    private fun file() = File(tmp.root, "list_prefs.preferences_pb")

    @Test
    fun defaultIsAToZ() =
        runBlocking {
            assertEquals(SortMode.AZ, DataStoreListPrefs.create(file()).currentSortMode())
        }

    @Test
    fun choiceSurvivesANewInstance() =
        runBlocking {
            val first = CoroutineScope(Dispatchers.IO + SupervisorJob())
            DataStoreListPrefs.create(file(), first).setSortMode(SortMode.MANUAL)
            // One active DataStore per file: close the first, as a process restart would.
            first.coroutineContext[Job]!!.cancelAndJoin()
            assertEquals(SortMode.MANUAL, DataStoreListPrefs.create(file()).currentSortMode())
        }
}
