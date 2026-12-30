package io.github.andrealfabet.stored.data

import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import io.github.andrealfabet.stored.domain.SortMode
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File

/** REQ-18.4: the sort mode is saved, changed again and erased (repeated DataStore writes need a device). */
@RunWith(AndroidJUnit4::class)
class ListPrefsDeviceTest {
    private val file =
        File(ApplicationProvider.getApplicationContext<android.content.Context>().cacheDir, "list_test.preferences_pb")
    private val scope = CoroutineScope(Dispatchers.IO + SupervisorJob())

    @After
    fun tearDown() {
        scope.cancel()
        file.delete()
    }

    @Test
    fun repeatedChangesAndClear() =
        runBlocking {
            val prefs = DataStoreListPrefs.create(file, scope)
            assertEquals(SortMode.AZ, prefs.currentSortMode())
            prefs.setSortMode(SortMode.RECENT)
            prefs.setSortMode(SortMode.MANUAL)
            assertEquals(SortMode.MANUAL, prefs.currentSortMode())
            prefs.clear()
            assertEquals(SortMode.AZ, prefs.currentSortMode())
        }
}
