package io.github.andrealfabet.stored.security

import android.content.ClipData
import android.content.ClipDescription
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.PersistableBundle
import android.os.SystemClock
import android.provider.Settings
import androidx.activity.ComponentActivity
import androidx.test.core.app.ActivityScenario
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Test
import org.junit.runner.RunWith

/**
 * Task 19.1, spike for spec 2 ADR-14: can Stored clear the clipboard while another app has focus?
 *
 * Since API 29 only the focused app (or the default IME) may read the clipboard, so ClipboardGuard cannot check
 * the clip before clearing it from the background. These tests check the two ways ADR-14 relies on:
 * `clearPrimaryClip()` and, as the fallback, `setPrimaryClip` with an empty sensitive clip. Each test also checks
 * that Stored really was in the background (its read there returned nothing), so a pass is not an accident of focus.
 * The clipboard is read back only after Stored has focus again.
 */
@RunWith(AndroidJUnit4::class)
class ClipboardBackgroundSpikeTest {
    private val context: Context = ApplicationProvider.getApplicationContext()
    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private val clipboard = context.getSystemService(ClipboardManager::class.java)
    private var scenario: ActivityScenario<ComponentActivity>? = null

    @After
    fun tearDown() {
        scenario?.close()
    }

    @Test
    fun clearPrimaryClipWorksFromTheBackground() {
        val readInBackground = copyThenGoToBackground()

        onMain { clipboard.clearPrimaryClip() }

        assertNull("Stored could still read the clipboard, so it was not in the background", readInBackground)
        assertEquals(null, readWithFocus())
    }

    @Test
    fun emptySensitiveClipReplacesTheSecretFromTheBackground() {
        val readInBackground = copyThenGoToBackground()

        onMain { clipboard.setPrimaryClip(sensitiveClip("")) }

        assertNull("Stored could still read the clipboard, so it was not in the background", readInBackground)
        assertEquals("", readWithFocus())
    }

    /** Copies a marked secret with focus, opens the system Settings app, and returns what Stored can read then. */
    private fun copyThenGoToBackground(): String? {
        assumeTrue("Clipboard read limits start at API 29", Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q)
        focusOurActivity()
        onMain { clipboard.setPrimaryClip(sensitiveClip(SECRET)) }
        assertEquals(SECRET, onMain { readText() })

        val settings = Intent(Settings.ACTION_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        context.startActivity(settings)
        waitUntil("Settings took focus") { onMain { !activityHasFocus() } }
        // Let the window manager hand focus to Settings before reading.
        SystemClock.sleep(SETTLE_MILLIS)
        return onMain { readText() }
    }

    private fun readWithFocus(): String? {
        scenario?.close()
        focusOurActivity()
        return onMain { readText() }
    }

    private fun focusOurActivity() {
        scenario = ActivityScenario.launch(ComponentActivity::class.java)
        waitUntil("Stored took focus") { onMain { activityHasFocus() } }
    }

    private fun activityHasFocus(): Boolean {
        var focused = false
        scenario?.onActivity { focused = it.hasWindowFocus() }
        return focused
    }

    private fun readText(): String? =
        clipboard.primaryClip
            ?.takeIf { it.itemCount > 0 }
            ?.getItemAt(0)
            ?.text
            ?.toString()

    private fun sensitiveClip(text: String): ClipData =
        ClipData.newPlainText("Stored", text).apply {
            description.extras =
                PersistableBundle().apply {
                    val key =
                        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                            ClipDescription.EXTRA_IS_SENSITIVE
                        } else {
                            "android.content.extra.IS_SENSITIVE"
                        }
                    putBoolean(key, true)
                }
        }

    private fun <T> onMain(block: () -> T): T {
        var result: Result<T>? = null
        instrumentation.runOnMainSync { result = runCatching(block) }
        return result!!.getOrThrow()
    }

    private fun waitUntil(
        what: String,
        condition: () -> Boolean,
    ) {
        val deadline = SystemClock.uptimeMillis() + TIMEOUT_MILLIS
        while (!condition()) {
            assertTrue("Timed out: $what", SystemClock.uptimeMillis() < deadline)
            SystemClock.sleep(POLL_MILLIS)
        }
    }

    private companion object {
        const val SECRET = "spike-secret-19.1"
        const val TIMEOUT_MILLIS = 10_000L
        const val POLL_MILLIS = 100L
        const val SETTLE_MILLIS = 1_000L
    }
}
