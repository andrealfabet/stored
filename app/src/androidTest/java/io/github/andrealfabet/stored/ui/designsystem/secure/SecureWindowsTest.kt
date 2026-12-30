package io.github.andrealfabet.stored.ui.designsystem.secure

import android.view.WindowManager
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.ui.platform.LocalView
import androidx.test.ext.junit.runners.AndroidJUnit4
import io.github.andrealfabet.stored.ui.a11y.storedComposeRule
import io.github.andrealfabet.stored.ui.designsystem.StoredTheme
import org.junit.Assert.assertNotEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/** Task 10.4: every wrapper's own window carries FLAG_SECURE (REQ-7.2, ADR-5). */
@RunWith(AndroidJUnit4::class)
class SecureWindowsTest {
    @get:Rule
    val compose = storedComposeRule()

    private var flags: Int? = null

    /** Reads the flags of the window this content is drawn in. */
    @Composable
    private fun CaptureWindowFlags() {
        val view = LocalView.current
        SideEffect {
            val params = view.rootView.layoutParams as? WindowManager.LayoutParams
            if (params != null) flags = params.flags
        }
        Text("content")
    }

    private fun assertSecure() {
        compose.waitUntil(5_000) { flags != null }
        val f = checkNotNull(flags)
        assertNotEquals("FLAG_SECURE missing", 0, f and WindowManager.LayoutParams.FLAG_SECURE)
    }

    @Test
    fun dialogWindowIsSecure() {
        compose.setContent { StoredTheme { SecureDialog(onDismissRequest = {}) { CaptureWindowFlags() } } }
        assertSecure()
    }

    @Test
    fun alertDialogWindowIsSecure() {
        compose.setContent {
            StoredTheme {
                SecureAlertDialog(onDismissRequest = {}, confirmButton = {}, text = { CaptureWindowFlags() })
            }
        }
        assertSecure()
    }

    @Test
    fun popupWindowIsSecure() {
        compose.setContent { StoredTheme { SecurePopup { CaptureWindowFlags() } } }
        assertSecure()
    }

    @OptIn(ExperimentalMaterial3Api::class)
    @Test
    fun bottomSheetWindowIsSecure() {
        compose.setContent { StoredTheme { SecureBottomSheet(onDismissRequest = {}) { CaptureWindowFlags() } } }
        assertSecure()
    }
}
