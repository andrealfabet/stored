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
import io.github.andrealfabet.stored.domain.ExportResult
import kotlinx.coroutines.launch
import java.time.LocalDate

/** Where the "Backup vault" screen is (REQ-26). */
enum class BackupPhase {
    Editing,

    /** Checking that the backup password is not the PIN. */
    Checking,

    /** The system file picker is open. */
    Picking,

    /** "Membuat backup…": nothing can be pressed, Kembali included (REQ-31.4). */
    Working,

    /** Done; the screen goes back to Settings with "Backup tersimpan". */
    Saved,
}

/**
 * State of `ui-12`. The two passwords live in [TextFieldState]s the screen edits directly, so they never pass
 * through a `String` here; each step copies the password into a `CharArray` that the step wipes. Both fields are
 * cleared in [onCleared], whichever way the screen goes away, a lock included (REQ-31.1).
 *
 * [isPin] is [io.github.andrealfabet.stored.security.SessionManager.matchesPin]; [export] is
 * [io.github.andrealfabet.stored.domain.ExportBackup]. Both wipe the array they get.
 */
class BackupViewModel(
    private val isPin: suspend (CharArray) -> Boolean,
    private val export: suspend (uri: String, password: CharArray) -> ExportResult,
    private val today: () -> LocalDate = LocalDate::now,
) : ViewModel() {
    val password = TextFieldState()
    val repeat = TextFieldState()

    var confirmed by mutableStateOf(false)
        private set

    var phase by mutableStateOf(BackupPhase.Editing)
        private set

    /** "Password backup harus berbeda dari PIN." (REQ-26.4). */
    var sameAsPin by mutableStateOf(false)
        private set

    /** "Backup gagal dibuat. Coba lagi." or "Backup gagal: ada data yang tidak bisa dibaca.". */
    @get:StringRes
    var failure by mutableStateOf<Int?>(null)
        private set

    /** Set when the picker should open, with the name to offer; the screen clears it with [onPickerShown]. */
    var pickerName by mutableStateOf<String?>(null)
        private set

    val longEnough: Boolean get() = password.text.length >= MIN_LENGTH

    val matches: Boolean get() = repeat.text.isNotEmpty() && password.text.contentEquals(repeat.text)

    /** REQ-26.3: 12 characters or more, typed the same twice, and the box ticked. */
    val canSave: Boolean get() = phase == BackupPhase.Editing && longEnough && matches && confirmed

    val busy: Boolean get() = phase == BackupPhase.Checking || phase == BackupPhase.Working

    fun onConfirmedChange(checked: Boolean) {
        if (phase == BackupPhase.Editing) confirmed = checked
    }

    fun onSave() {
        if (!canSave) return
        phase = BackupPhase.Checking
        sameAsPin = false
        failure = null
        val candidate = password.text.toCharArray()
        viewModelScope.launch {
            if (isPin(candidate)) {
                sameAsPin = true
                phase = BackupPhase.Editing
            } else {
                phase = BackupPhase.Picking
                pickerName = "stored-backup-${today()}.stored"
            }
        }
    }

    fun onPickerShown() {
        pickerName = null
    }

    /** The picker closed: [uri] is null when nothing was chosen, and the fields stay as they were (REQ-26.6). */
    fun onPicked(uri: String?) {
        if (phase != BackupPhase.Picking) return
        if (uri == null) {
            phase = BackupPhase.Editing
            return
        }
        phase = BackupPhase.Working
        val typed = password.text.toCharArray()
        viewModelScope.launch {
            when (export(uri, typed)) {
                ExportResult.Saved -> phase = BackupPhase.Saved
                ExportResult.Failed -> fail(R.string.backup_failed)
                ExportResult.Unreadable -> fail(R.string.backup_unreadable)
            }
        }
    }

    private fun fail(
        @StringRes message: Int,
    ) {
        failure = message
        phase = BackupPhase.Editing
    }

    override fun onCleared() {
        password.clearText()
        repeat.clearText()
    }

    companion object {
        const val MIN_LENGTH = 12
    }
}

private fun CharSequence.toCharArray(): CharArray = CharArray(length) { this[it] }
