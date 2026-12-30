package io.github.andrealfabet.stored.ui.settings

import androidx.compose.ui.test.assertHasNoClickAction
import androidx.compose.ui.test.assertHeightIsAtLeast
import androidx.compose.ui.test.assertIsOff
import androidx.compose.ui.test.assertIsOn
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.unit.dp
import androidx.fragment.app.FragmentActivity
import androidx.test.ext.junit.runners.AndroidJUnit4
import io.github.andrealfabet.stored.data.AutoLockTimeout
import io.github.andrealfabet.stored.data.ClipboardClear
import io.github.andrealfabet.stored.data.KeyBlobRead
import io.github.andrealfabet.stored.security.FakeBiometricGate
import io.github.andrealfabet.stored.security.TestVault
import io.github.andrealfabet.stored.ui.a11y.storedAndroidComposeRule
import io.github.andrealfabet.stored.ui.designsystem.StoredTheme
import io.github.andrealfabet.stored.ui.secureDialogWindows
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
    val compose = storedAndroidComposeRule<FragmentActivity>()

    private val gate = FakeBiometricGate()
    private lateinit var vault: TestVault

    private var backups = 0

    private fun show(data: DataActions? = null) {
        vault = TestVault(tmp.newFolder("vault"))
        runBlocking {
            vault.session.start()
            vault.session.createVault("482913".toCharArray())
            vault.prefs.update { it.copy(autoLockTimeout = AutoLockTimeout.MINUTE_1) }
        }
        compose.setContent {
            StoredTheme {
                SecuritySettingsRoute(vault.session, gate, vault.prefs, onBack = {}, onChangePin = {}, data = data)
            }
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

    @Test
    fun wipeOptionNeedsConfirmationInASecureDialog() {
        show()
        compose.onNodeWithTag("settings_wipe_switch").performClick()
        compose.onNodeWithText("Hapus vault setelah 10 kali gagal?").assertExists()
        assertFalse("not saved while the dialog is open", prefs().wipeAfterTenEnabled)
        val dialogs = secureDialogWindows(filteringTouches = true)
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

    /** Task 29.3: ui-11 "Data" (REQ-26.1). */
    @Test
    fun dataSectionOpensBackupAndShowsImportInactive() {
        show(DataActions(onBackup = { backups++ }))
        compose.onNodeWithText("DATA").performScrollTo().assertExists()
        compose.onNodeWithText("Ekspor terenkripsi ke file .stored").assertExists()
        compose.onNodeWithText("Pulihkan vault dari file .stored").assertExists()
        compose.onNodeWithTag("settings_import").assertHasNoClickAction()
        compose.onNodeWithTag("settings_backup").assertHeightIsAtLeast(48.dp).performClick()
        compose.runOnIdle { assertEquals(1, backups) }
    }

    @Test
    fun noDataSectionWithoutItsActions() {
        show()
        compose.onNodeWithText("DATA").assertDoesNotExist()
    }
}
