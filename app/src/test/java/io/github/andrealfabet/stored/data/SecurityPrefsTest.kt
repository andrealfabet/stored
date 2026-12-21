package io.github.andrealfabet.stored.data

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

/**
 * JVM tests write each file at most once: DataStore's file storage replaces the file by renaming over it,
 * which a Windows JVM refuses. Repeated writes and [SecurityPrefs.clear] are covered by the instrumented
 * SecurityPrefsDeviceTest.
 */
class SecurityPrefsTest {
    @get:Rule
    val tmp = TemporaryFolder()

    private fun file() = File(tmp.root, "security_prefs.preferences_pb")

    @Test
    fun defaultsMatchRequirements() =
        runBlocking {
            val s = DataStoreSecurityPrefs.create(file()).current()
            assertEquals(AutoLockTimeout.SECONDS_30, s.autoLockTimeout)
            assertEquals(30_000L, s.autoLockTimeout.millis)
            assertFalse(s.wipeAfterTenEnabled)
            assertFalse(s.biometricEnabled)
            assertEquals(ClipboardClear.SECONDS_30, s.clipboardClear)
            assertEquals(30_000L, s.clipboardClear.millis)
            assertEquals(null, s.pendingClipToken)
            assertEquals(0, s.failedAttempts)
            assertEquals(0L, s.lockoutUntilElapsed)
        }

    @Test
    fun valuesSurviveANewInstance() {
        val f = file()
        val firstScope = CoroutineScope(Dispatchers.IO + SupervisorJob())
        val written =
            runBlocking {
                DataStoreSecurityPrefs.create(f, firstScope).update {
                    it.copy(
                        failedAttempts = 4,
                        lockoutUntilElapsed = 123_456,
                        lockoutBootCount = 7,
                        autoLockTimeout = AutoLockTimeout.MINUTES_5,
                        wipeAfterTenEnabled = true,
                        biometricEnabled = true,
                        clipboardClear = ClipboardClear.SECONDS_60,
                        pendingClipToken = "abc",
                        pendingClipDeadline = 99,
                    )
                }
            }
        // Only one active DataStore per file is allowed, so close the first one, as a process restart would.
        runBlocking { firstScope.coroutineContext[Job]!!.cancelAndJoin() }
        val read = runBlocking { DataStoreSecurityPrefs.create(f).current() }
        assertEquals(written, read)
    }
}
