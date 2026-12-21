package io.github.andrealfabet.stored

import android.view.WindowManager
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Assert.assertNotEquals
import org.junit.Test
import org.junit.runner.RunWith

/** REQ-7.1: the Activity window is secure from its first frame. */
@RunWith(AndroidJUnit4::class)
class MainActivityTest {
    @Test
    fun windowHasFlagSecure() {
        ActivityScenario.launch(MainActivity::class.java).use { scenario ->
            scenario.onActivity { activity ->
                val flags = activity.window.attributes.flags
                assertNotEquals(0, flags and WindowManager.LayoutParams.FLAG_SECURE)
            }
        }
    }
}
