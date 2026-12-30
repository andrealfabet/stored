package io.github.andrealfabet.stored.security

import android.content.ClipboardManager
import android.content.Context
import android.os.SystemClock
import androidx.activity.ComponentActivity
import androidx.test.core.app.ActivityScenario
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

/** Task 19.2 on the real clipboard: sensitive flag and token (REQ-19.1), token read with focus, clear. */
@RunWith(AndroidJUnit4::class)
class AndroidSystemClipboardTest {
    private val context: Context = ApplicationProvider.getApplicationContext()
    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private val manager = context.getSystemService(ClipboardManager::class.java)
    private val clipboard = AndroidSystemClipboard(context)
    private lateinit var scenario: ActivityScenario<ComponentActivity>

    @Before
    fun focus() {
        // Reading the clipboard needs focus from API 29.
        scenario = ActivityScenario.launch(ComponentActivity::class.java)
        val deadline = SystemClock.uptimeMillis() + 10_000
        var focused = false
        while (!focused && SystemClock.uptimeMillis() < deadline) {
            scenario.onActivity { focused = it.hasWindowFocus() }
            if (!focused) SystemClock.sleep(100)
        }
        assertTrue("Activity took focus", focused)
    }

    @After
    fun tearDown() {
        onMain { clipboard.clear() }
        scenario.close()
    }

    @Test
    fun secretIsMarkedSensitiveAndCarriesTheToken() {
        onMain { clipboard.writeSecret("k7#Qm2vX!pL9".toCharArray(), "token-1") }
        val clip = onMain { manager.primaryClip }!!
        assertEquals("k7#Qm2vX!pL9", clip.getItemAt(0).text.toString())
        val extras = clip.description.extras!!
        assertTrue(extras.getBoolean(AndroidSystemClipboard.sensitiveKey()))
        assertEquals("token-1", extras.getString(AndroidSystemClipboard.TOKEN_KEY))
        assertEquals(ClipToken.Readable("token-1"), onMain { clipboard.readToken() })
    }

    @Test
    fun anotherAppsClipHasNoToken() {
        onMain { manager.setPrimaryClip(android.content.ClipData.newPlainText("note", "hello")) }
        assertEquals(ClipToken.Readable(null), onMain { clipboard.readToken() })
    }

    @Test
    fun clearEmptiesTheClipboard() {
        onMain { clipboard.writeSecret("pw".toCharArray(), "t") }
        onMain { clipboard.clear() }
        assertEquals(ClipToken.Unknown, onMain { clipboard.readToken() })
    }

    private fun <T> onMain(block: () -> T): T {
        var result: Result<T>? = null
        instrumentation.runOnMainSync { result = runCatching(block) }
        return result!!.getOrThrow()
    }
}
