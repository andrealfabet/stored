package io.github.andrealfabet.stored.data

import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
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

@RunWith(AndroidJUnit4::class)
class SecurityPrefsDeviceTest {
    private val file =
        File(ApplicationProvider.getApplicationContext<android.content.Context>().cacheDir, "prefs_test.preferences_pb")
    private val scope = CoroutineScope(Dispatchers.IO + SupervisorJob())

    @After
    fun tearDown() {
        scope.cancel()
        file.delete()
    }

    @Test
    fun repeatedUpdatesAndClear() =
        runBlocking {
            val prefs = DataStoreSecurityPrefs.create(file, scope)
            prefs.update { it.copy(failedAttempts = 1) }
            prefs.update { it.copy(failedAttempts = it.failedAttempts + 1, wipeAfterTenEnabled = true) }
            assertEquals(2, prefs.current().failedAttempts)
            prefs.clear()
            assertEquals(SecuritySettings(), prefs.current())
        }
}
