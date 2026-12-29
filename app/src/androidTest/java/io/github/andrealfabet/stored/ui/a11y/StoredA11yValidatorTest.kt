package io.github.andrealfabet.stored.ui.a11y

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.test.isRoot
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.tryPerformAccessibilityChecks
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.filters.SdkSuppress
import io.github.andrealfabet.stored.ui.designsystem.StoredTheme
import io.github.andrealfabet.stored.ui.designsystem.secure.SecureDialog
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/** Task 35.1: the checks behind [storedComposeRule] do fail, once per kind of finding (REQ-35.1). */
@RunWith(AndroidJUnit4::class)
@SdkSuppress(minSdkVersion = 34)
class StoredA11yValidatorTest {
    @get:Rule
    val compose = storedComposeRule()

    private fun findingsFor(content: @Composable () -> Unit): String {
        var shown by mutableStateOf(true)
        compose.setContent {
            StoredTheme { Box(Modifier.background(Color.White).padding(40.dp)) { if (shown) content() } }
        }
        val error =
            assertThrows(AssertionError::class.java) {
                compose.onAllNodes(isRoot()).onFirst().tryPerformAccessibilityChecks()
            }
        // The rule checks again after the test, so the bad element has to go.
        compose.runOnIdle { shown = false }
        return error.message.orEmpty()
    }

    @Composable
    private fun Tappable(
        label: String,
        modifier: Modifier,
        role: Role?,
    ) = Box(modifier.clickable(role = role) {}.semantics { contentDescription = label })

    private fun assertFinds(
        kind: String,
        content: @Composable () -> Unit,
    ) {
        val message = findingsFor(content)
        assertTrue(message, kind in message)
    }

    @Test
    fun smallTouchTargetFails() {
        assertFinds("TouchTargetSizeCheck") {
            // Compose widens a lone small target to 48 dp, so neighbours have to take that room.
            Column { repeat(3) { Tappable("Kecil $it", Modifier.size(24.dp), Role.Button) } }
        }
    }

    @Test
    fun missingLabelFails() {
        assertFinds("SpeakableTextPresentCheck") {
            Box(Modifier.size(56.dp).clickable(role = Role.Button) {})
        }
    }

    @Test
    fun lowTextContrastFails() {
        assertFinds("TextContrastCheck") {
            Text("Teks pudar sekali", color = Color(0xFFCCCCCC), fontSize = 16.sp)
        }
    }

    /** A dialog is a window that does not start at the screen's corner. */
    @Test
    fun lowTextContrastInADialogFails() {
        assertFinds("text=Teks pudar di dialog") {
            SecureDialog(onDismissRequest = {}) {
                Box(Modifier.background(Color.White).padding(40.dp)) {
                    Text("Teks pudar di dialog", color = Color(0xFFCCCCCC), fontSize = 16.sp)
                }
            }
        }
    }

    @Test
    fun clickableWithoutRoleFails() {
        assertFinds("Clickable without a role") { Tappable("Tanpa peran", Modifier.size(56.dp), role = null) }
    }
}
