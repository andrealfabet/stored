package io.github.andrealfabet.stored.ui.backup

import androidx.annotation.StringRes
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.foundation.text.input.clearText
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import io.github.andrealfabet.stored.R
import io.github.andrealfabet.stored.data.backup.DocumentInfo
import io.github.andrealfabet.stored.domain.HeaderCheck
import io.github.andrealfabet.stored.domain.ImportResult
import io.github.andrealfabet.stored.domain.OpenResult
import io.github.andrealfabet.stored.domain.OpenedBackup
import kotlinx.coroutines.launch

/** Where the "Import backup" screen is (spec 4 design section 6). */
sealed interface ImportPhase {
    /** The system file picker is open, or about to be. */
    data object Picking : ImportPhase

    /** Reading the header of the chosen file. */
    data object Checking : ImportPhase

    /** The header was refused (REQ-28.2): a message and no password field. */
    data class Rejected(
        val file: DocumentInfo?,
        @param:StringRes val message: Int,
    ) : ImportPhase

    /**
     * `ui-13`. [wrongPassword] shows "Password salah atau file rusak." under the field (REQ-28.5); [failure] is any
     * other message: a corrupt file (REQ-28.6) or an import that changed nothing (REQ-29.3, REQ-29.5).
     */
    data class Password(
        val file: DocumentInfo,
        val wrongPassword: Boolean = false,
        @param:StringRes val failure: Int? = null,
    ) : ImportPhase

    /** "Membuka file…" (REQ-28.4). */
    data class Opening(
        val file: DocumentInfo,
    ) : ImportPhase

    /** `ui-14` (REQ-29.1). Only counts and a date: the payload itself stays in the ViewModel. */
    data class Summary(
        val createdAt: Long,
        val entries: Int,
        val versions: Int,
        val currentEntries: Int,
    ) : ImportPhase

    /** Snapshot and replacement running; nothing can be pressed (REQ-31.4). */
    data object Applying : ImportPhase

    /** The vault was replaced; the screen goes to the list. */
    data object Imported : ImportPhase

    /** The first picker closed without a file: back to Settings (REQ-28.1). */
    data object Left : ImportPhase
}

/** The use cases the import screen calls; tests replace them. */
class ImportSteps(
    /** [io.github.andrealfabet.stored.domain.OpenBackup.readHeader]. */
    val readHeader: suspend (uri: String) -> HeaderCheck,
    /** Name and size for the file card, also when the header is refused. */
    val fileInfo: suspend (uri: String) -> DocumentInfo?,
    /** [io.github.andrealfabet.stored.domain.OpenBackup.open]; wipes the password. */
    val open: suspend (uri: String, password: CharArray) -> OpenResult,
    /** [io.github.andrealfabet.stored.domain.ImportBackup.apply]; wipes the backup. */
    val apply: suspend (OpenedBackup) -> ImportResult,
    /** Live entries now, for "Vault saat ini (N entri) …". */
    val currentEntries: suspend () -> Int,
)

/**
 * State of `ui-13` and `ui-14` (REQ-28, REQ-29). The password lives in a [TextFieldState] the screen edits; it is
 * copied into a `CharArray` only for "Buka file", and that copy is wiped by the open step. The opened backup is held
 * here and never put in the UI state; it is wiped on Batal, Kembali, after the import, and in [onCleared], which also
 * runs when a lock drops the vault branch (REQ-31.1).
 */
class ImportViewModel(
    private val steps: ImportSteps,
) : ViewModel() {
    val password = TextFieldState()

    var phase by mutableStateOf<ImportPhase>(ImportPhase.Picking)
        private set

    /** True when the picker should open; the screen clears it with [onPickerShown]. Opens at once (REQ-28.1). */
    var pickerRequested by mutableStateOf(true)
        private set

    /** The summary on screen, kept while the import runs so `ui-14` stays in place (REQ-31.4). */
    var lastSummary: ImportPhase.Summary? = null
        private set

    private var uri: String? = null
    private var file: DocumentInfo? = null
    private var opened: OpenedBackup? = null

    /** Kembali and every button are off while a step runs (REQ-31.4). */
    val busy: Boolean
        get() =
            phase == ImportPhase.Checking ||
                phase is ImportPhase.Opening ||
                phase == ImportPhase.Applying ||
                phase == ImportPhase.Imported

    /** "Buka file" is on when the field is not empty (REQ-28.3). */
    val canOpen: Boolean get() = phase is ImportPhase.Password && password.text.isNotEmpty()

    fun onPickerShown() {
        pickerRequested = false
    }

    /** "Ganti" on the file card. */
    fun onChangeFile() {
        if (!busy && phase !is ImportPhase.Summary) pickerRequested = true
    }

    /** The picker closed: [picked] is null when nothing was chosen. */
    fun onPicked(picked: String?) {
        if (busy || phase is ImportPhase.Summary) return
        if (picked == null) {
            // Closing the first picker leaves; closing "Ganti" keeps the file already chosen.
            if (uri == null) phase = ImportPhase.Left
            return
        }
        uri = picked
        file = null
        password.clearText()
        phase = ImportPhase.Checking
        viewModelScope.launch {
            val info = steps.fileInfo(picked)
            file = info
            phase =
                when (steps.readHeader(picked)) {
                    is HeaderCheck.Ok -> {
                        if (info == null) {
                            ImportPhase.Rejected(null, R.string.import_unsafe)
                        } else {
                            ImportPhase.Password(info)
                        }
                    }

                    HeaderCheck.NotStored -> {
                        ImportPhase.Rejected(info, R.string.import_not_stored)
                    }

                    HeaderCheck.Unsupported -> {
                        ImportPhase.Rejected(info, R.string.import_unsupported)
                    }

                    HeaderCheck.Unsafe -> {
                        ImportPhase.Rejected(info, R.string.import_unsafe)
                    }
                }
        }
    }

    /** "Buka file" (REQ-28.4). Wrong passwords may be retried without limit (REQ-28.5). */
    fun onOpen() {
        val current = phase as? ImportPhase.Password
        val target = uri
        if (current == null || target == null || !canOpen) return
        phase = ImportPhase.Opening(current.file)
        val typed = password.text.toCharArray()
        viewModelScope.launch {
            phase =
                when (val result = steps.open(target, typed)) {
                    is OpenResult.Opened -> summaryOf(result.backup)
                    OpenResult.WrongPassword -> ImportPhase.Password(current.file, wrongPassword = true)
                    OpenResult.Corrupt -> ImportPhase.Password(current.file, failure = R.string.import_corrupt)
                    OpenResult.Unsafe -> ImportPhase.Password(current.file, failure = R.string.import_unsafe)
                }
        }
    }

    private suspend fun summaryOf(backup: OpenedBackup): ImportPhase {
        opened = backup
        password.clearText()
        val summary = ImportPhase.Summary(backup.createdAt, backup.entries, backup.versions, steps.currentEntries())
        lastSummary = summary
        return summary
    }

    /** "Ganti vault dengan backup" (REQ-29.3 to REQ-29.6). */
    fun onReplace() {
        if (phase !is ImportPhase.Summary) return
        val backup = opened ?: return
        opened = null
        phase = ImportPhase.Applying
        viewModelScope.launch {
            phase =
                when (steps.apply(backup)) {
                    ImportResult.Imported -> ImportPhase.Imported

                    // The backup is wiped either way: to try again the file is opened again.
                    ImportResult.SnapshotFailed -> failedImport(R.string.import_snapshot_failed)

                    ImportResult.Failed -> failedImport(R.string.import_failed)
                }
        }
    }

    private fun failedImport(
        @StringRes message: Int,
    ): ImportPhase = file?.let { ImportPhase.Password(it, failure = message) } ?: ImportPhase.Rejected(null, message)

    /** "Batal" or Kembali: the opened backup is wiped and nothing changes (REQ-29.2). */
    fun onLeave(): Boolean {
        if (busy) return false
        dropBackup()
        password.clearText()
        return true
    }

    private fun dropBackup() {
        opened?.wipe()
        opened = null
    }

    override fun onCleared() {
        dropBackup()
        password.clearText()
    }
}

private fun CharSequence.toCharArray(): CharArray = CharArray(length) { this[it] }
