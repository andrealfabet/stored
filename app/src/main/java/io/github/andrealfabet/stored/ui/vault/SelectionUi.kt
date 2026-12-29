package io.github.andrealfabet.stored.ui.vault

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import io.github.andrealfabet.stored.R
import io.github.andrealfabet.stored.ui.designsystem.ButtonVariant
import io.github.andrealfabet.stored.ui.designsystem.StoredButton
import io.github.andrealfabet.stored.ui.designsystem.StoredIconButton
import io.github.andrealfabet.stored.ui.designsystem.StoredIcons
import io.github.andrealfabet.stored.ui.designsystem.StoredTheme
import io.github.andrealfabet.stored.ui.designsystem.secure.SecureAlertDialog

/** Test tag of the confirm button of "Hapus N entri?". */
const val SELECT_CONFIRM_TAG = "select_confirm"

/** What select mode needs from the screen (ui-08, REQ-17). */
class SelectionUi(
    val selected: Set<String>,
    val onCancel: () -> Unit,
    val onSelectAll: () -> Unit,
    val onDelete: () -> Unit,
)

/** Top bar of select mode: "Batal pilih", "N dipilih", "Pilih semua" (REQ-17.2). */
@Composable
internal fun SelectionBar(
    count: Int,
    onCancel: () -> Unit,
    onSelectAll: () -> Unit,
) {
    Row(
        Modifier.fillMaxWidth().heightIn(min = 64.dp).padding(start = 4.dp, end = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        StoredIconButton(
            icon = StoredIcons.Close,
            contentDescription = stringResource(R.string.select_cancel),
            onClick = onCancel,
            tint = StoredTheme.colors.ink,
        )
        Text(
            pluralStringResource(R.plurals.select_count, count, count),
            style = StoredTheme.typography.title,
            color = StoredTheme.colors.ink,
            modifier = Modifier.weight(1f),
        )
        StoredButton(stringResource(R.string.select_all), onSelectAll, variant = ButtonVariant.Text)
    }
}

/** Bottom bar with the danger button "Hapus N entri" (REQ-17.2). */
@Composable
internal fun DeleteSelectedBar(
    count: Int,
    onDelete: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val c = StoredTheme.colors
    Column(modifier.fillMaxWidth().background(c.background)) {
        Box(Modifier.fillMaxWidth().height(1.dp).background(c.line))
        StoredButton(
            text = pluralStringResource(R.plurals.select_delete, count, count),
            onClick = onDelete,
            variant = ButtonVariant.Danger,
            icon = StoredIcons.Trash,
            modifier = Modifier.fillMaxWidth().padding(start = 16.dp, end = 16.dp, top = 16.dp, bottom = 24.dp),
        )
    }
}

/** 22 dp check box of a row in select mode: grey ring, or ink with a white check. */
@Composable
internal fun SelectBox(checked: Boolean) {
    val c = StoredTheme.colors
    val shape = RoundedCornerShape(7.dp)
    if (checked) {
        Box(Modifier.size(22.dp).clip(shape).background(c.ink), contentAlignment = Alignment.Center) {
            Icon(StoredIcons.Check, contentDescription = null, tint = c.surface, modifier = Modifier.size(16.dp))
        }
    } else {
        Box(Modifier.size(22.dp).border(2.dp, c.dotEmpty, shape))
    }
}

/**
 * "Hapus N entri?" (REQ-17.4) in a [SecureAlertDialog]; the confirm button drops touches through overlays, so a
 * tapjacking overlay cannot confirm it.
 */
@Composable
internal fun ConfirmDeleteSelected(
    count: Int,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit,
) {
    SecureAlertDialog(
        onDismissRequest = onDismiss,
        title = {
            val title = pluralStringResource(R.plurals.select_delete_title, count, count)
            Text(title, style = StoredTheme.typography.heading)
        },
        text = {
            val body = pluralStringResource(R.plurals.select_delete_body, count, count)
            Text(body, style = StoredTheme.typography.body)
        },
        confirmButton = {
            StoredButton(
                text = stringResource(R.string.editor_delete_action),
                onClick = onConfirm,
                variant = ButtonVariant.Danger,
                filterObscuredTouches = true,
                modifier = Modifier.testTag(SELECT_CONFIRM_TAG),
            )
        },
        dismissButton = {
            StoredButton(stringResource(R.string.action_cancel), onDismiss, variant = ButtonVariant.Text)
        },
    )
}
