package io.github.andrealfabet.stored.ui.backup

import androidx.compose.foundation.text.input.setTextAndPlaceCursorAtEnd
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.ViewModelStore
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import io.github.andrealfabet.stored.R
import io.github.andrealfabet.stored.data.EntryFields
import io.github.andrealfabet.stored.data.backup.BackupEntry
import io.github.andrealfabet.stored.data.backup.BackupPayload
import io.github.andrealfabet.stored.data.backup.BackupVersion
import io.github.andrealfabet.stored.data.backup.DocumentInfo
import io.github.andrealfabet.stored.domain.HeaderCheck
import io.github.andrealfabet.stored.domain.ImportResult
import io.github.andrealfabet.stored.domain.OpenResult
import io.github.andrealfabet.stored.domain.OpenedBackup
import io.github.andrealfabet.stored.domain.SortMode
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

/** Task 30.2: state of the "Import backup" screen (REQ-28.1 to REQ-28.7, REQ-29.1 to REQ-29.6, REQ-31.1, REQ-31.4). */
@OptIn(ExperimentalCoroutinesApi::class)
class ImportViewModelTest {
    private var header: HeaderCheck = HeaderCheck.Ok(FILE)
    private var info: DocumentInfo? = FILE
    private val passwords = mutableListOf<String>()
    private var openGate: CompletableDeferred<Unit>? = null
    private var importResult: ImportResult = ImportResult.Imported
    private val applied = mutableListOf<OpenedBackup>()
    private val opened = mutableListOf<BackupPayload>()

    private val steps =
        ImportSteps(
            readHeader = { header },
            fileInfo = { info },
            open = { _, password ->
                openGate?.await()
                val typed = String(password)
                passwords += typed
                password.fill('\u0000')
                when (typed) {
                    PASSWORD -> OpenResult.Opened(OpenedBackup(payload().also { opened += it }))
                    CORRUPT -> OpenResult.Corrupt
                    else -> OpenResult.WrongPassword
                }
            },
            apply = { backup ->
                applied += backup
                backup.wipe()
                importResult
            },
            currentEntries = { 128 },
        )

    @Before
    fun setUp() = Dispatchers.setMain(UnconfinedTestDispatcher())

    @After
    fun tearDown() = Dispatchers.resetMain()

    private fun payload() =
        BackupPayload(
            CREATED_AT,
            "0.4.0",
            SortMode.AZ,
            listOf(
                BackupEntry(
                    "e1",
                    1,
                    0,
                    listOf(
                        BackupVersion("v1", 1, 1, EntryFields("Mail", null, null), "pw-1".toByteArray(), null),
                        BackupVersion("v2", 2, 2, EntryFields("Mail", null, null), "pw-2".toByteArray(), null),
                    ),
                ),
            ),
        )

    private fun picked(vm: ImportViewModel = ImportViewModel(steps)): ImportViewModel {
        assertTrue("the picker opens at once", vm.pickerRequested)
        vm.onPickerShown()
        vm.onPicked(URI)
        return vm
    }

    private fun ImportViewModel.type(text: String) = password.setTextAndPlaceCursorAtEnd(text)

    private fun summary(vm: ImportViewModel = ImportViewModel(steps)): ImportViewModel {
        picked(vm)
        vm.type(PASSWORD)
        vm.onOpen()
        assertTrue(vm.phase is ImportPhase.Summary)
        return vm
    }

    private val ByteArray.isZero get() = all { it == 0.toByte() }

    @Test
    fun closingTheFirstPickerLeaves() {
        val vm = ImportViewModel(steps)
        vm.onPickerShown()
        vm.onPicked(null)
        assertEquals(ImportPhase.Left, vm.phase)
    }

    @Test
    fun closingThePickerOfGantiKeepsTheFile() {
        val vm = picked()
        vm.type("abc")
        vm.onChangeFile()
        assertTrue(vm.pickerRequested)
        vm.onPickerShown()
        vm.onPicked(null)
        assertEquals(ImportPhase.Password(FILE), vm.phase)
        assertEquals("abc", vm.password.text.toString())
    }

    @Test
    fun validHeaderAsksForThePassword() {
        val vm = picked()
        assertEquals(ImportPhase.Password(FILE), vm.phase)
        assertFalse("Buka file needs a password", vm.canOpen)
        vm.type("x")
        assertTrue(vm.canOpen)
    }

    @Test
    fun everyRefusedHeaderHasItsMessageAndNoPasswordStep() {
        val cases =
            mapOf(
                HeaderCheck.NotStored to R.string.import_not_stored,
                HeaderCheck.Unsupported to R.string.import_unsupported,
                HeaderCheck.Unsafe to R.string.import_unsafe,
            )
        for ((check, message) in cases) {
            header = check
            val vm = picked()
            assertEquals(ImportPhase.Rejected(FILE, message), vm.phase)
            vm.type(PASSWORD)
            vm.onOpen()
            assertTrue(passwords.isEmpty())
        }
    }

    @Test
    fun wrongPasswordThenRightOne() {
        val vm = picked()
        vm.type("salah-ketik-123")
        vm.onOpen()
        assertEquals(ImportPhase.Password(FILE, wrongPassword = true), vm.phase)
        assertEquals("the typed text stays for another try", "salah-ketik-123", vm.password.text.toString())

        vm.type(PASSWORD)
        vm.onOpen()
        assertEquals(ImportPhase.Summary(CREATED_AT, entries = 1, versions = 2, currentEntries = 128), vm.phase)
        assertEquals(listOf("salah-ketik-123", PASSWORD), passwords)
        assertEquals("the field is emptied once the file is open", "", vm.password.text.toString())
    }

    @Test
    fun corruptFileHasItsOwnMessage() {
        val vm = picked()
        vm.type(CORRUPT)
        vm.onOpen()
        assertEquals(ImportPhase.Password(FILE, failure = R.string.import_corrupt), vm.phase)
    }

    @Test
    fun openingIsBusy() {
        openGate = CompletableDeferred()
        val vm = picked()
        vm.type(PASSWORD)
        vm.onOpen()
        assertEquals(ImportPhase.Opening(FILE), vm.phase)
        assertTrue(vm.busy)
        assertFalse("Kembali does nothing while the file opens", vm.onLeave())
        checkNotNull(openGate).complete(Unit)
        assertTrue(vm.phase is ImportPhase.Summary)
    }

    @Test
    fun cancelWipesTheOpenedBackupAndAppliesNothing() {
        val vm = summary()
        assertTrue(vm.onLeave())
        assertTrue(applied.isEmpty())
        assertTrue(
            opened
                .single()
                .entries
                .single()
                .versions
                .all { it.password.isZero },
        )
    }

    @Test
    fun replaceAppliesTheOpenedBackup() {
        val vm = summary()
        vm.onReplace()
        assertEquals(ImportPhase.Imported, vm.phase)
        assertEquals(1, applied.size)
        assertTrue(vm.busy)
    }

    @Test
    fun failedImportsSayWhyAndAskForThePasswordAgain() {
        importResult = ImportResult.SnapshotFailed
        val vm = summary()
        vm.onReplace()
        assertEquals(ImportPhase.Password(FILE, failure = R.string.import_snapshot_failed), vm.phase)

        importResult = ImportResult.Failed
        vm.type(PASSWORD)
        vm.onOpen()
        vm.onReplace()
        assertEquals(ImportPhase.Password(FILE, failure = R.string.import_failed), vm.phase)
    }

    @Test
    fun clearingTheViewModelWipesTheBackupAndThePassword() {
        // What the back stack, or a lock dropping the vault branch, does to the screen's ViewModel.
        val viewModels = ViewModelStore()
        val factory = viewModelFactory { initializer { ImportViewModel(steps) } }
        val vm = summary(ViewModelProvider.create(viewModels, factory)[ImportViewModel::class])
        vm.type("still typed")
        viewModels.clear()
        assertEquals("", vm.password.text.toString())
        assertTrue(
            opened
                .single()
                .entries
                .single()
                .versions
                .all { it.password.isZero },
        )
    }

    private companion object {
        const val URI = "content://docs/stored-backup-2026-12-01.stored"
        const val PASSWORD = "backup-rahasia-2026"
        const val CORRUPT = "rusak-tapi-benar"
        const val CREATED_AT = 1_764_599_400_000L
        val FILE = DocumentInfo("stored-backup-2026-12-01.stored", 48_000)
    }
}
