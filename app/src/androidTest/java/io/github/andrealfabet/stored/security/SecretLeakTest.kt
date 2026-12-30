package io.github.andrealfabet.stored.security

import android.app.Activity
import android.app.Instrumentation
import android.content.ContentValues
import android.content.Intent
import android.content.IntentFilter
import android.net.Uri
import android.os.Bundle
import android.os.ParcelFileDescriptor
import android.provider.MediaStore
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.doubleClick
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTextReplacement
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeLeft
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import io.github.andrealfabet.stored.MainActivity
import io.github.andrealfabet.stored.ui.a11y.storedAndroidComposeRule
import io.github.andrealfabet.stored.ui.backup.BACKUP_SAVE_TAG
import io.github.andrealfabet.stored.ui.backup.IMPORT_OPEN_TAG
import io.github.andrealfabet.stored.ui.backup.IMPORT_REPLACE_TAG
import io.github.andrealfabet.stored.ui.editor.EDITOR_SAVE_TAG
import io.github.andrealfabet.stored.ui.vault.REVEAL_TAG
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File

/**
 * Task 34.4: a whole session in the real MainActivity with fake secrets. After every screen the Activity is recreated,
 * and no secret may be in its saved state, the device log, a notification or a file name (REQ-34.5, ADR-41).
 * Toasts need no check: the build rejects them. Only the system file picker is replaced.
 */
@RunWith(AndroidJUnit4::class)
class SecretLeakTest {
    @get:Rule
    val compose = storedAndroidComposeRule<MainActivity>()

    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private val resolver = instrumentation.targetContext.contentResolver

    /** What the picker answers: a document of our own in Download, deleted at the end. */
    private lateinit var document: Uri
    private val pickers = mutableListOf<Instrumentation.ActivityMonitor>()
    private val leaks = mutableListOf<String>()
    private var ownsVault = false
    private val scanner =
        LeakScanner(
            mapOf(
                // The first digits, so a PIN that is still being typed is found too.
                "PIN" to PIN.take(PIN_PART),
                "password" to PASSWORD,
                "title" to TITLE,
                "username" to USERNAME,
                "URL" to URL,
                "backup password" to BACKUP_PASSWORD,
            ),
        )

    @Before
    fun setUp() {
        scanner.start()
        val name = ContentValues().apply { put(MediaStore.MediaColumns.DISPLAY_NAME, "leak-test.stored") }
        document = checkNotNull(resolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, name))
        for (action in listOf(Intent.ACTION_CREATE_DOCUMENT, Intent.ACTION_OPEN_DOCUMENT)) {
            val filter = IntentFilter(action)
            filter.addCategory(Intent.CATEGORY_OPENABLE)
            filter.addDataType("*/*")
            val answer = Instrumentation.ActivityResult(Activity.RESULT_OK, Intent().setData(document))
            pickers += instrumentation.addMonitor(filter, answer, true)
        }
    }

    @After
    fun tearDown() {
        scanner.stop()
        pickers.forEach(instrumentation::removeMonitor)
        resolver.delete(document, null, null)
        if (ownsVault) runBlocking { compose.activity.session.wipeVault() }
    }

    /** Without this, a scanner that looks in the wrong place would pass every screen. */
    @Test
    fun scannerFindsPlantedSecrets() {
        compose.runOnUiThread {
            compose.activity.savedStateRegistry.registerSavedStateProvider("leak-test") {
                Bundle().apply {
                    putString("a", TITLE)
                    putCharArray("b", PASSWORD.toCharArray())
                    putByteArray("c", URL.toByteArray())
                }
            }
        }
        compose.activityRule.scenario.recreate()
        val planted = setOf("saved state: title", "saved state: password", "saved state: URL")
        assertEquals(planted, scanner.inSavedState().toSet())

        val log = instrumentation.uiAutomation.executeShellCommand("log -t leak-test $USERNAME")
        // Reading to the end waits until the line is written.
        assertEquals("", ParcelFileDescriptor.AutoCloseInputStream(log).bufferedReader().use { it.readText() })
        assertTrue(scanner.inLog().toString(), scanner.inLog().any { it.startsWith("log: username") })

        val file = File(instrumentation.targetContext.noBackupFilesDir, "$TITLE.tmp")
        file.createNewFile()
        try {
            assertEquals(listOf("file name: title"), scanner.inFileNames())
        } finally {
            file.delete()
        }
    }

    @Test
    fun noSecretLeavesTheApp() {
        createVault()
        addEntry()
        useList()
        editEntry()
        changePin()
        backUp()
        import()
        lockAndUnlock()
        assertEquals("REQ-34.5", emptyList<String>(), leaks.distinct())
    }

    private fun createVault() {
        await(hasText("Buat PIN"), "This test needs a device without a Stored vault")
        typePin(PIN)
        check("Buat PIN")
        await(hasText("Buat PIN"))
        ownsVault = true
        typePin(PIN)
        compose.onNodeWithText("Lanjut").performClick()
        await(hasText("Ulangi PIN"))
        typePin(PIN)
        compose.onNodeWithText("Lanjut").performClick()
        await(hasText("Nanti saja") or hasText("Vault masih kosong"))
        if (isShown(hasText("Nanti saja"))) compose.onNodeWithText("Nanti saja").performClick()
        await(hasText("Vault masih kosong"))
    }

    private fun addEntry() {
        compose.onNodeWithText("Tambah entri").performClick()
        fillForm()
        check("Tambah entri")
        home()
        compose.onNodeWithText("Tambah entri").performClick()
        fillForm()
        compose.onNodeWithTag(EDITOR_SAVE_TAG).performClick()
        await(row)
    }

    private fun fillForm() {
        await(hasContentDescription("Judul"))
        for ((label, text) in listOf("Judul" to TITLE, "URL" to URL, "Username" to USERNAME, "Password" to PASSWORD)) {
            compose.onNodeWithContentDescription(label).performTextInput(text)
        }
    }

    private fun useList() {
        check("daftar")
        await(row)
        compose.onNode(row).performClick()
        await(hasText("Disalin"))
        check("salin")
        await(row)
        compose.onNode(row).performTouchInput { doubleClick() }
        await(hasTestTag(REVEAL_TAG))
        check("Lihat password")
        await(row)
        compose.onNodeWithContentDescription("Cari").performTextInput(TITLE)
        check("cari")
        home()
    }

    private fun editEntry() {
        openEditor()
        compose.onNodeWithContentDescription("Password").performTextReplacement("$PASSWORD-2")
        check("Edit entri")
        home()
        openEditor()
        compose.onNodeWithContentDescription("Password").performTextReplacement("$PASSWORD-2")
        compose.onNodeWithTag(EDITOR_SAVE_TAG).performClick()
        await(row)
        openEditor()
        compose.onNodeWithContentDescription("Riwayat versi").performClick()
        await(hasContentDescription("Pulihkan versi 1"))
        check("Riwayat versi")
        home()
    }

    private fun openEditor() {
        await(row)
        compose.onNode(row).performTouchInput { swipeLeft() }
        await(hasText("· diubah", substring = true))
    }

    private fun changePin() {
        openSettings("Ganti PIN")
        await(hasText("PIN lama"))
        typePin(PIN.dropLast(1))
        check("Ganti PIN")
        home()
    }

    private fun backUp() {
        openSettings("Backup vault")
        fillBackupForm()
        check("Backup vault")
        home()
        openSettings("Backup vault")
        fillBackupForm()
        compose.onNodeWithTag(BACKUP_SAVE_TAG).performSemanticsAction(SemanticsActions.OnClick)
        await(hasText("Backup tersimpan"))
        val written = checkNotNull(resolver.openInputStream(document)).use { it.readBytes().size }
        assertTrue("The backup was written", written > 0)
        check("Backup tersimpan")
        home()
    }

    private fun fillBackupForm() {
        await(hasContentDescription("Ulangi password backup"))
        compose.onNodeWithContentDescription("Password backup").performTextInput(BACKUP_PASSWORD)
        compose.onNodeWithContentDescription("Ulangi password backup").performTextInput(BACKUP_PASSWORD)
        compose
            .onNodeWithText("Saya sudah menyimpan password backup ini di tempat aman")
            .performSemanticsAction(SemanticsActions.OnClick)
    }

    private fun import() {
        openSettings("Import backup")
        await(hasContentDescription("Password backup"))
        compose.onNodeWithContentDescription("Password backup").performTextInput(BACKUP_PASSWORD)
        check("Import backup")
        home()
        openBackupFile()
        check("File berhasil dibuka")
        home()
        openBackupFile()
        compose.onNodeWithTag(IMPORT_REPLACE_TAG).performClick()
        await(hasText("Vault dipulihkan dari backup"))
        await(row)
        check("setelah import")
        home()
    }

    private fun openBackupFile() {
        openSettings("Import backup")
        await(hasContentDescription("Password backup"))
        compose.onNodeWithContentDescription("Password backup").performTextInput(BACKUP_PASSWORD)
        compose.onNodeWithTag(IMPORT_OPEN_TAG).performSemanticsAction(SemanticsActions.OnClick)
        await(hasText("File berhasil dibuka"))
    }

    private fun lockAndUnlock() {
        compose.runOnUiThread { compose.activity.session.lock() }
        await(hasText("Stored terkunci"))
        typePin(PIN.dropLast(1))
        check("Stored terkunci")
        await(hasText("Stored terkunci"))
        typePin(PIN)
        await(row)
        check("setelah buka kunci")
    }

    private fun openSettings(item: String) {
        compose.onNodeWithContentDescription("Pengaturan").performClick()
        await(hasText(item))
        compose.onNodeWithText(item).performScrollTo().performClick()
    }

    /** Recreates the Activity on the [screen] that is open and looks everywhere; all screens are reported together. */
    private fun check(screen: String) {
        compose.waitForIdle()
        scanner.forgetSavedState()
        compose.activityRule.scenario.recreate()
        leaks += scanner.everywhere().map { "$screen: $it" }
    }

    /** Navigation restores its back stack after a recreate, so the open screen depends on where [check] ran. */
    private fun home() {
        repeat(MAX_DEPTH) {
            await(hasContentDescription("Pengaturan") or hasContentDescription("Kembali"))
            compose.waitForIdle()
            if (isShown(hasContentDescription("Pengaturan"))) return
            compose.onNodeWithContentDescription("Kembali").performClick()
        }
        await(hasContentDescription("Pengaturan"))
    }

    private fun typePin(digits: String) = digits.forEach { compose.onNodeWithTag("pin_key_$it").performClick() }

    private fun isShown(matcher: SemanticsMatcher) = compose.onAllNodes(matcher).fetchSemanticsNodes().isNotEmpty()

    private fun await(
        matcher: SemanticsMatcher,
        message: String = "Not on screen: ${matcher.description}",
    ) = compose.waitUntil(message, WAIT_MILLIS) { isShown(matcher) }

    /** The only entry. By tag: the search field may hold the same title. */
    private val row =
        SemanticsMatcher("entry row") {
            it.config
                .getOrNull(SemanticsProperties.TestTag)
                .orEmpty()
                .startsWith("entry_row_")
        }

    private companion object {
        const val PIN = "73918264"
        const val PIN_PART = 6
        const val PASSWORD = "Zq7!SandiPalsu#91"
        const val TITLE = "Zq7JudulPalsu91"
        const val USERNAME = "zq7.pengguna.palsu91"
        const val URL = "zq7-situs-palsu91.example"
        const val BACKUP_PASSWORD = "zq7-backup-palsu-91"
        const val MAX_DEPTH = 4
        const val WAIT_MILLIS = 30_000L
    }
}
