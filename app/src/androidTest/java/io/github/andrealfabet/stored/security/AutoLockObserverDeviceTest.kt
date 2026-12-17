package io.github.andrealfabet.stored.security

import android.content.Context
import android.os.ParcelFileDescriptor
import android.os.SystemClock
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import io.github.andrealfabet.stored.data.InMemorySecurityPrefs
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import org.junit.After
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit

/** REQ-6.3: turning the screen off locks at once, through the real ACTION_SCREEN_OFF broadcast. */
@RunWith(AndroidJUnit4::class)
class AutoLockObserverDeviceTest {
    private val context: Context = ApplicationProvider.getApplicationContext()
    private val scope = CoroutineScope(Dispatchers.Main + SupervisorJob())

    @After
    fun tearDown() {
        // Wake and dismiss the keyguard, or later UI tests find no window to draw in.
        shell("input keyevent KEYCODE_WAKEUP")
        shell("wm dismiss-keyguard")
        scope.cancel()
    }

    @Test
    fun screenOffLocks() {
        val locked = CountDownLatch(1)
        val observer =
            AutoLockObserver({ locked.countDown() }, InMemorySecurityPrefs(), scope, SystemClock::elapsedRealtime)
        InstrumentationRegistry.getInstrumentation().runOnMainSync { observer.install(context) }

        shell("input keyevent KEYCODE_WAKEUP")
        shell("input keyevent KEYCODE_SLEEP")

        assertTrue("screen off did not lock", locked.await(10, TimeUnit.SECONDS))
    }

    private fun shell(command: String) {
        val output = InstrumentationRegistry.getInstrumentation().uiAutomation.executeShellCommand(command)
        // Reading to the end waits for the command to finish.
        ParcelFileDescriptor.AutoCloseInputStream(output).use { it.readBytes() }
    }
}
