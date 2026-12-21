package io.github.andrealfabet.stored.security

import android.content.Context
import android.os.ParcelFileDescriptor
import android.os.PowerManager
import android.os.SystemClock
import androidx.lifecycle.ProcessLifecycleOwner
import androidx.test.core.app.ActivityScenario
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import io.github.andrealfabet.stored.MainActivity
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

/**
 * REQ-6.3 on a real device, for the case the spec promises: Stored in the foreground when the screen goes off
 * (ADR-6, STR-16). An activity is kept open so the process is not cached; a cached process may never get
 * ACTION_SCREEN_OFF, which is why this test was flaky before STR-16. The timeout is the default 30 s, so only
 * the screen-off paths can lock within the wait.
 *
 * Needs a device without a PIN, pattern or fingerprint screen lock (like the CI emulators): the test cannot
 * dismiss a secure keyguard after it turns the screen off, so the next test's activity would open behind it,
 * not in the foreground (seen on an Infinix Note 50 during STR-16).
 */
@RunWith(AndroidJUnit4::class)
class AutoLockObserverDeviceTest {
    private val context: Context = ApplicationProvider.getApplicationContext()
    private val scope = CoroutineScope(Dispatchers.Main + SupervisorJob())
    private val power = context.getSystemService(PowerManager::class.java)
    private val instrumentation = InstrumentationRegistry.getInstrumentation()

    @After
    fun tearDown() {
        // Wake and dismiss the keyguard, or later UI tests find no window to draw in.
        shell("input keyevent KEYCODE_WAKEUP")
        shell("wm dismiss-keyguard")
        scope.cancel()
    }

    private fun observer(locked: CountDownLatch) =
        AutoLockObserver(
            { locked.countDown() },
            InMemorySecurityPrefs(),
            scope,
            SystemClock::elapsedRealtime,
            power::isInteractive,
        )

    @Test
    fun screenOffInTheForegroundLocks() {
        shell("input keyevent KEYCODE_WAKEUP")
        ActivityScenario.launch(MainActivity::class.java).use {
            val locked = CountDownLatch(1)
            val o = observer(locked)
            instrumentation.runOnMainSync { o.install(context) }

            shell("input keyevent KEYCODE_SLEEP")

            assertTrue("screen off in the foreground did not lock", locked.await(10, TimeUnit.SECONDS))
        }
    }

    /** The STR-16 path alone: no receiver, only the process going to ON_STOP while the screen is off. */
    @Test
    fun leavingTheForegroundWithTheScreenOffLocks() {
        shell("input keyevent KEYCODE_WAKEUP")
        ActivityScenario.launch(MainActivity::class.java).use {
            val locked = CountDownLatch(1)
            val o = observer(locked)
            instrumentation.runOnMainSync { ProcessLifecycleOwner.get().lifecycle.addObserver(o) }

            shell("input keyevent KEYCODE_SLEEP")

            assertTrue("ON_STOP with the screen off did not lock", locked.await(10, TimeUnit.SECONDS))
            instrumentation.runOnMainSync { ProcessLifecycleOwner.get().lifecycle.removeObserver(o) }
        }
    }

    private fun shell(command: String) {
        val output = instrumentation.uiAutomation.executeShellCommand(command)
        // Reading to the end waits for the command to finish.
        ParcelFileDescriptor.AutoCloseInputStream(output).use { it.readBytes() }
    }
}
