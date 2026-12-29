package io.github.andrealfabet.stored.ui.history

import androidx.annotation.StringRes
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.github.andrealfabet.stored.R
import io.github.andrealfabet.stored.domain.FieldDiff
import io.github.andrealfabet.stored.domain.HistoryField
import io.github.andrealfabet.stored.domain.HistoryItem
import io.github.andrealfabet.stored.ui.designsystem.StoredSpacing
import io.github.andrealfabet.stored.ui.designsystem.StoredTheme
import io.github.andrealfabet.stored.ui.editor.formatChangedAt

/** Test tag of the readable part of a card: one TalkBack focus (REQ-25.4). */
const val HISTORY_CARD_TAG = "history_card"

private val CARD_SHAPE = RoundedCornerShape(18.dp)
private val DOT = 12.dp
private val DOT_TOP = 22.dp
private val GUTTER_GAP = 14.dp
private val LINE = 2.dp

/** Space between two cards; the timeline line runs through it. */
val CARD_GAP = 12.dp

/**
 * One version in the ui-10 timeline: dot and line on the left as decoration (REQ-25.3), then the card. Everything
 * the card says is read as one TalkBack label (REQ-25.4); it never holds a password (REQ-23.5).
 */
@Composable
fun HistoryCard(
    item: HistoryItem,
    modifier: Modifier = Modifier,
    first: Boolean = false,
    last: Boolean = false,
    restoring: Boolean = false,
    onRestore: (versionNo: Int) -> Unit = {},
) {
    val c = StoredTheme.colors
    Row(
        modifier
            .fillMaxWidth()
            .timeline(c.line, first, last),
        horizontalArrangement = Arrangement.spacedBy(GUTTER_GAP),
    ) {
        TimelineDot(filled = item.current)
        Column(
            Modifier
                .weight(1f)
                .clip(CARD_SHAPE)
                .background(c.surface)
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            CardText(item)
            // Every version but the current one; off when unreadable or while a restore runs (REQ-24.1, ADR-23).
            if (!item.current) {
                RestoreButton(item.versionNo, enabled = item.canRestore && !restoring, onClick = onRestore)
            }
        }
    }
}

@Composable
private fun CardText(item: HistoryItem) {
    val label = cardLabel(item)
    Column(
        Modifier
            .fillMaxWidth()
            .testTag(HISTORY_CARD_TAG)
            .clearAndSetSemantics { contentDescription = label },
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        CardHeader(item)
        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            for (marker in markers(item)) MarkerChip(stringResource(marker.text), marker.danger)
            item.restoredFrom?.let { MarkerChip(stringResource(R.string.history_restored_from, it)) }
        }
        for (diff in item.diffs) {
            Text(
                diffLine(diff, R.string.history_diff),
                style = StoredTheme.typography.caption.copy(lineHeight = 20.sp),
                color = StoredTheme.colors.ink2,
            )
        }
    }
}

@Composable
private fun CardHeader(item: HistoryItem) {
    val c = StoredTheme.colors
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(
            stringResource(R.string.history_version, item.versionNo),
            style = StoredTheme.typography.title.copy(fontSize = 17.sp, lineHeight = 22.sp),
            color = c.ink,
        )
        if (item.current) {
            Box(
                Modifier
                    .heightIn(min = 24.dp)
                    .clip(CircleShape)
                    .background(c.amber)
                    .padding(horizontal = 10.dp),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    stringResource(R.string.history_current),
                    style = StoredTheme.typography.fieldLabel.copy(fontSize = 12.sp, lineHeight = 16.sp),
                    color = c.ink,
                )
            }
        }
        Spacer(Modifier.weight(1f))
        Text(formatChangedAt(item.at), style = StoredTheme.typography.caption, color = c.ink3)
    }
}

/** 40 dp outlined "Pulihkan" inside a 48 dp touch target, read as "Pulihkan versi N" (REQ-24.1, REQ-25.3). */
@Composable
private fun RestoreButton(
    versionNo: Int,
    enabled: Boolean,
    onClick: (Int) -> Unit,
) {
    val c = StoredTheme.colors
    val label = stringResource(R.string.history_restore_label, versionNo)
    Box(
        Modifier
            .heightIn(min = StoredSpacing.minTouch)
            .clickable(enabled = enabled, role = Role.Button) { onClick(versionNo) }
            .semantics { contentDescription = label },
        contentAlignment = Alignment.Center,
    ) {
        Box(
            Modifier
                .heightIn(min = 40.dp)
                .clip(StoredTheme.shapes.small)
                .background(if (enabled) Color.Transparent else c.field)
                .border(1.5.dp, if (enabled) c.outline else Color.Transparent, StoredTheme.shapes.small)
                .padding(horizontal = 16.dp),
            contentAlignment = Alignment.Center,
        ) {
            Text(
                stringResource(R.string.history_restore),
                style = StoredTheme.typography.fieldLabel.copy(fontSize = 14.sp, lineHeight = 20.sp),
                color = if (enabled) c.ink else c.disabledInk,
                modifier = Modifier.clearAndSetSemantics { },
            )
        }
    }
}

@Composable
private fun MarkerChip(
    text: String,
    danger: Boolean = false,
) {
    val c = StoredTheme.colors
    Box(
        Modifier
            .heightIn(min = 26.dp)
            .clip(CircleShape)
            .background(if (danger) c.dangerTint else c.field)
            .padding(horizontal = 10.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text,
            style = StoredTheme.typography.caption.copy(fontWeight = FontWeight.Medium),
            color = if (danger) c.danger else c.ink2,
        )
    }
}

/** Filled for the current version, a ring for the others; decoration only. */
@Composable
private fun TimelineDot(filled: Boolean) {
    val c = StoredTheme.colors
    Box(
        Modifier
            .padding(top = DOT_TOP)
            .size(DOT)
            .clip(CircleShape)
            .background(if (filled) c.ink else c.surface)
            .border(LINE, c.ink, CircleShape)
            .clearAndSetSemantics { },
    )
}

/** The vertical line through the dots: from the first dot down to the last, across the gap between cards. */
private fun Modifier.timeline(
    color: Color,
    first: Boolean,
    last: Boolean,
) = drawBehind {
    val x = DOT.toPx() / 2
    val dotCenter = DOT_TOP.toPx() + DOT.toPx() / 2
    val top = if (first) dotCenter else 0f
    val bottom = if (last) dotCenter else size.height + CARD_GAP.toPx()
    if (bottom > top) drawLine(color, Offset(x, top), Offset(x, bottom), strokeWidth = LINE.toPx())
}

/** Width of the dot column, so the closing note lines up with the cards. */
val TIMELINE_INDENT = DOT + GUTTER_GAP
