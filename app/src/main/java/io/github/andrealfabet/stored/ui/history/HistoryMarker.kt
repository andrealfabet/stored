package io.github.andrealfabet.stored.ui.history

import androidx.annotation.StringRes
import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import io.github.andrealfabet.stored.R
import io.github.andrealfabet.stored.domain.FieldDiff
import io.github.andrealfabet.stored.domain.HistoryField
import io.github.andrealfabet.stored.domain.HistoryItem
import io.github.andrealfabet.stored.ui.editor.formatChangedAt

/** A marker chip of a card; [danger] for "Password tidak bisa dibaca". */
internal class HistoryMarker(
    @param:StringRes val text: Int,
    val danger: Boolean = false,
)

/** Markers in a fixed order: Dibuat, then the changed fields, then an unreadable password (REQ-23.2, REQ-23.7). */
internal fun markers(item: HistoryItem): List<HistoryMarker> =
    buildList {
        if (item.created) add(HistoryMarker(R.string.history_created))
        for (field in HistoryField.entries) if (field in item.changes) add(HistoryMarker(changedText(field)))
        if (item.unreadable) add(HistoryMarker(R.string.history_unreadable, danger = true))
    }

@StringRes
private fun changedText(field: HistoryField): Int =
    when (field) {
        HistoryField.Title -> R.string.history_changed_title
        HistoryField.Url -> R.string.history_changed_url
        HistoryField.Username -> R.string.history_changed_username
        HistoryField.Password -> R.string.history_changed_password
    }

@StringRes
private fun fieldName(field: HistoryField): Int =
    when (field) {
        HistoryField.Title -> R.string.field_title
        HistoryField.Url -> R.string.field_url
        HistoryField.Username -> R.string.field_username
        HistoryField.Password -> R.string.field_password
    }

/** "Username: budi-dev → dev.budi"; an empty value is "(kosong)" (REQ-23.4). */
@Composable
internal fun diffLine(
    diff: FieldDiff,
    @StringRes format: Int,
): String {
    val empty = stringResource(R.string.history_empty_value)
    return stringResource(
        format,
        stringResource(fieldName(diff.field)),
        diff.old?.takeIf { it.isNotEmpty() } ?: empty,
        diff.new?.takeIf { it.isNotEmpty() } ?: empty,
    )
}

/** "Versi 3, 2 Nov 2026, 09:15, Username diubah, Username: budi-dev menjadi dev.budi" (REQ-25.4). */
@Composable
internal fun cardLabel(item: HistoryItem): String {
    val parts = mutableListOf(stringResource(R.string.history_version, item.versionNo), formatChangedAt(item.at))
    if (item.current) parts += stringResource(R.string.history_current)
    for (marker in markers(item)) parts += stringResource(marker.text)
    item.restoredFrom?.let { parts += stringResource(R.string.history_restored_from, it) }
    for (diff in item.diffs) parts += diffLine(diff, R.string.history_diff_spoken)
    return parts.joinToString(", ")
}
