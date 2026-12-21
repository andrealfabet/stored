package io.github.andrealfabet.stored.ui.settings

import android.view.View
import android.view.ViewGroup
import android.view.WindowManager
import android.view.inspector.WindowInspector
import androidx.compose.ui.test.assertIsOff
import androidx.compose.ui.test.assertIsOn
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.fragment.app.FragmentActivity
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import io.github.andrealfabet.stored.data.AutoLockTimeout
import io.github.andrealfabet.stored.data.ClipboardClear
import io.github.andrealfabet.stored.data.KeyBlobRead
import io.github.andrealfabet.stored.security.FakeBiometricGate
import io.github.andrealfabet.stored.security.TestVault
import io.github.andrealfabet.stored.ui.designsystem.StoredTheme
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith

/** Tasks 13.1 and 13.3: ui-11 Security section over a real SessionManager and prefs (REQ-9.1, REQ-9.4, REQ-9.5). */
@RunWith(AndroidJUnit4::class)
class SecuritySettingsScreenTest {
    @get:Rule(order = 0)
    val tmp = TemporaryFolder()

    @get:Rule(order = 1)
    val compose = createAndroidComposeRule<FragmentActivity>()

    private val gate = FakeBiometricGate()
    private lateinit var vault: TestVault

    private fun show() {
        vault = TestVault(tmp.newFolder("vault"))
        runBlocking {
            vault.session.start()
            vault.session.createVault("482913".toCharArray())
            vault.prefs.update { it.copy(autoLockTimeout = AutoLockTimeout.MINUTE_1) }
        }
        compose.setContent {
            StoredTheme { SecuritySettingsRoute(vault.session, gate, vault.prefs, onBack = {}, onChangePin = {}) }
        }
    }

    private fun prefs() = runBlocking { vault.prefs.current() }

    @Test
    fun showsTheSecurityRowsWithStoredValues() {
        show()
        compose.onNodeWithText("Pengaturan").assertExists()
        compose.onNodeWithText("KEAMANAN").assertExists()
        compose.onNodeWithText("Ganti PIN").assertExists()
        compose.onNodeWithText("1 menit").assertExists()
        compose.onNodeWithTag("settings_biometric_switch").assertIsOff()
        compose.onNodeWithTag("settings_wipe_switch").assertIsOff()
        compose.onNodeWithText("Mati. Jika aktif, data hilang permanen.").assertExists()
    }

    @Test
    fun clipboardClearChoiceIsShownAndSaved() {
        show()
        compose.onNodeWithText("Hapus clipboard").assertExists()
        compose.onNodeWithText("Setelah password disalin").assertExists()
        compose.onNodeWithTag("settings_clipboard_clear").performClick()
        compose.onNodeWithTag("clipboard_clear_SECONDS_15").performClick()
        compose.waitUntil(5_000) { prefs().clipboardClear == ClipboardClear.SECONDS_15 }
        compose.onNodeWithText("15 detik").assertExists()
    }

    @Test
    fun autoLockChoiceIsSaved() {
        show()
        compose.onNodeWithTag("settings_auto_lock").performClick()
        compose.onNodeWithTag("auto_lock_IMMEDIATE").performClick()
        compose.waitUntil(5_000) { prefs().autoLockTimeout == AutoLockTimeout.IMMEDIATE }
        compose.onNodeWithText("Langsung").assertExists()
    }

    @Test
    fun fingerprintSwitchEnrolsAndDeletes() {
        show()
        compose.onNodeWithTag("settings_biometric_switch").performClick()
        compose.waitUntil(5_000) { prefs().biometricEnabled }
        compose.onNodeWithTag("settings_biometric_switch").assertIsOn()
        assertNotNull((vault.blobs.read() as KeyBlobRead.Present).blob.bio)
        assertEquals(1, gate.prompts)

        compose.onNodeWithTag("settings_biometric_switch").performClick()
        compose.waitUntil(5_000) { !prefs().biometricEnabled }
        assertNull((vault.blobs.read() as KeyBlobRead.Present).blob.bio)
    }

    @Test
    fun cancelledPromptLeavesFingerprintOff() {
        gate.next = FakeBiometricGate.Outcome.Cancelled
        show()
        compose.onNodeWithTag("settings_biometric_switch").performClick()
        compose.waitUntil(5_000) { gate.prompts == 1 }
        compose.waitForIdle()
        compose.onNodeWithTag("settings_biometric_switch").assertIsOff()
        assertFalse(prefs().biometricEnabled)
    }

    // Task 13.3: confirmation dialog for the wipe option (REQ-7.2, REQ-7.3, REQ-9.5).

    /** Window views of this process whose layout params say FLAG_SECURE and that hold a view filtering touches. */
    private fun secureFilteringDialogWindows(): Int {
        var found = 0
        instrumentation.runOnMainSync {
            found =
                WindowInspector.getGlobalWindowViews().count { root ->
                    val params = root.layoutParams as? WindowManager.LayoutParams
                    params != null &&
                        params.type == WindowManager.LayoutParams.TYPE_APPLICATION &&
                        params.flags and WindowManager.LayoutParams.FLAG_SECURE != 0 &&
                        filtersTouches(root)
                }
        }
        return found
    }

    private fun filtersTouches(view: View): Boolean =
        view.filterTouchesWhenObscured ||
            (view is ViewGroup && (0 until view.childCount).any { filtersTouches(view.getChildAt(it)) })

    private val instrumentation get() = InstrumentationRegistry.getInstrumentation()

    @Test
    fun wipeOptionNeedsConfirmationInASecureDialog() {
        show()
        compose.onNodeWithTag("settings_wipe_switch").performClick()
        compose.onNodeWithText("Hapus vault setelah 10 kali gagal?").assertExists()
        assertFalse("not saved while the dialog is open", prefs().wipeAfterTenEnabled)
        val dialogs = secureFilteringDialogWindows()
        assertEquals("REQ-7.2, REQ-7.3: secure dialog window filtering obscured touches", 1, dialogs)

        compose.onNodeWithTag("wipe_confirm").performClick()
        compose.waitUntil(5_000) { prefs().wipeAfterTenEnabled }
        compose.onNodeWithTag("settings_wipe_switch").assertIsOn()
        compose.onNodeWithText("Hapus vault setelah 10 kali gagal?").assertDoesNotExist()
    }

    @Test
    fun cancellingTheDialogKeepsTheOptionOff() {
        show()
        compose.onNodeWithTag("settings_wipe_switch").performClick()
        compose.onNodeWithText("Batal").performClick()
        compose.waitForIdle()
        assertFalse(prefs().wipeAfterTenEnabled)
        compose.onNodeWithTag("settings_wipe_switch").assertIsOff()
        compose.onNodeWithText("Hapus vault setelah 10 kali gagal?").assertDoesNotExist()
    }
}
