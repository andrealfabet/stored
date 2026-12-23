package io.github.andrealfabet.stored.ui.settings

import androidx.annotation.StringRes
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import io.github.andrealfabet.stored.R
import io.github.andrealfabet.stored.domain.UndoResult
import io.github.andrealfabet.stored.ui.designsystem.ButtonVariant
import io.github.andrealfabet.stored.ui.designsystem.StoredButton
import io.github.andrealfabet.stored.ui.designsystem.StoredTheme
import io.github.andrealfabet.stored.ui.designsystem.secure.SecureAlertDialog
import io.github.andrealfabet.stored.ui.editor.formatChangedAt
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/** Test tag of "Kembalikan" in the "Batalkan import?" dialog. */
const val UNDO_IMPORT_CONFIRM_TAG = "undo_import_confirm"

/** How long a failure message stays in Settings. */
private const val FAILURE_MILLIS = 4_000L

/** The "Batalkan import terakhir" row: [since] is when the snapshot was made; [onClick] is null while it runs. */
class UndoImportAction(
    val since: Long,
    val onClick: (() -> Unit)?,
)

/**
 * "Batalkan import terakhir" in Settings (REQ-30.1 to REQ-30.3, REQ-30.6). [createdAt] is
 * [io.github.andrealfabet.stored.data.backup.SnapshotStore.createdAt], read without decrypting anything; the row
 * shows only while it is not null. [undo] is [io.github.andrealfabet.stored.domain.UndoImport].
 */
class UndoImportViewModel(
    private val createdAt: suspend () -> Long?,
    private val undo: suspend () -> UndoResult,
) : ViewModel() {
    var since by mutableStateOf<Long?>(null)
        private set

    /** The "Batalkan import?" dialog is open. */
    var confirming by mutableStateOf(false)
        private set

    var undoing by mutableStateOf(false)
        private set

    /** "Vault belum dikembalikan. Coba lagi." or "Snapshot tidak bisa dibuka.", for a few seconds. */
    @get:StringRes
    var failure by mutableStateOf<Int?>(null)
        private set

    /** The vault is back as before the import; Settings goes to the list, which says "Import dibatalkan". */
    var done by mutableStateOf(false)
        private set

    private var failureTimer: Job? = null

    init {
        viewModelScope.launch { since = createdAt() }
    }

    /** The row, or null when there is no snapshot. */
    val action: UndoImportAction?
        get() = since?.let { UndoImportAction(it, if (undoing) null else ::onAsk) }

    fun onAsk() {
        if (!undoing && since != null) confirming = true
    }

    fun onDismiss() {
        confirming = false
    }

    /** "Kembalikan". */
    fun onConfirm() {
        if (!confirming || undoing) return
        confirming = false
        undoing = true
        viewModelScope.launch {
            when (undo()) {
                UndoResult.Undone -> done = true
                UndoResult.Failed -> fail(R.string.undo_import_failed)
                UndoResult.Unreadable -> fail(R.string.undo_import_unreadable)
            }
            undoing = false
            since = createdAt()
        }
    }

    private fun fail(
        @StringRes message: Int,
    ) {
        failureTimer?.cancel()
        failure = message
        failureTimer =
            viewModelScope.launch {
                delay(FAILURE_MILLIS)
                failure = null
            }
    }
}

/** REQ-30.2: secure dialog; "Kembalikan" ignores touches through other apps' overlays. */
@Composable
internal fun UndoImportDialog(
    since: Long,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit,
) {
    SecureAlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.undo_import_title), style = StoredTheme.typography.heading) },
        text = {
            Text(
                stringResource(R.string.undo_import_body, formatChangedAt(since)),
                style = StoredTheme.typography.body,
            )
        },
        confirmButton = {
            StoredButton(
                text = stringResource(R.string.undo_import_confirm),
                onClick = onConfirm,
                variant = ButtonVariant.Danger,
                filterObscuredTouches = true,
                modifier = Modifier.testTag(UNDO_IMPORT_CONFIRM_TAG),
            )
        },
        dismissButton = {
            StoredButton(stringResource(R.string.action_cancel), onDismiss, variant = ButtonVariant.Text)
        },
    )
}
