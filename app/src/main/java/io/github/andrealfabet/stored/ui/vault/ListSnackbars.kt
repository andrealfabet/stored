package io.github.andrealfabet.stored.ui.vault

import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import io.github.andrealfabet.stored.R
import io.github.andrealfabet.stored.ui.designsystem.StoredSnackbar

/** "<judul> dihapus" with "Urungkan", where the Tambah button sits (ui-07). */
@Composable
internal fun UndoSnackbar(
    undo: UndoDelete,
    onUndo: () -> Unit,
    modifier: Modifier,
) {
    val count = undo.ids.size
    val message =
        when {
            count > 1 -> pluralStringResource(R.plurals.undo_deleted_many, count, count)
            undo.title != null -> stringResource(R.string.undo_deleted_one, undo.title)
            else -> stringResource(R.string.undo_deleted_unknown)
        }
    BottomSnackbar(message, onUndo, modifier)
}

/** A snackbar with "Urungkan", where the Tambah button sits (ui-07). */
@Composable
internal fun BottomSnackbar(
    message: String,
    onUndo: () -> Unit,
    modifier: Modifier,
) {
    StoredSnackbar(
        message,
        modifier.safeDrawingPadding().fillMaxWidth().padding(start = 16.dp, end = 16.dp, bottom = 24.dp),
        actionLabel = stringResource(R.string.undo_action),
        onAction = onUndo,
    )
}
