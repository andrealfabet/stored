package io.github.andrealfabet.stored.ui.vault

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.LocalPinnableContainer
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import io.github.andrealfabet.stored.R
import io.github.andrealfabet.stored.ui.designsystem.StoredIcons
import io.github.andrealfabet.stored.ui.designsystem.StoredTheme

/** How a row takes part in drag to reorder: its handlers, and whether it is the lifted one. */
internal class RowDrag(
    val handlers: RowDragHandlers?,
    val lifted: Boolean,
)

/** ui-16: the lifted row follows the finger, tilted, with an ink line and a shadow. */
private fun Modifier.lifted(
    offset: () -> Float,
    line: Color,
): Modifier {
    val shape = RoundedCornerShape(18.dp)
    return graphicsLayer {
        translationY = offset()
        rotationZ = LIFT_TILT
        shadowElevation = 14.dp.toPx()
        this.shape = shape
        clip = true
    }.border(1.5.dp, line, shape)
}

/** ui-16: the lifted row, a copy that only draws, drawn over the list at [top] px (the finger's place). */
@Composable
internal fun LiftedRow(
    row: EntryListRow,
    top: () -> Float,
    modifier: Modifier = Modifier,
) {
    val c = StoredTheme.colors
    Row(
        modifier
            .fillMaxWidth()
            .height(entryRowHeight())
            .lifted(top, c.ink)
            .background(c.surface)
            .padding(start = 22.dp, end = 16.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        Avatar(row)
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(row.title, style = StoredTheme.typography.bodyStrong, color = c.ink, maxLines = 1)
            Text(
                row.subtitle ?: stringResource(R.string.entry_no_username),
                style = StoredTheme.typography.secondary,
                color = c.ink3,
                maxLines = 1,
            )
        }
        Icon(StoredIcons.DragHandle, contentDescription = null, tint = c.ink2, modifier = Modifier.size(22.dp))
    }
}

/** ui-16: the empty slot where the lifted row will land. */
@Composable
internal fun DropSlot() {
    val c = StoredTheme.colors
    Box(
        Modifier
            .fillMaxWidth()
            .height(entryRowHeight())
            .padding(horizontal = 8.dp, vertical = 6.dp)
            .clip(RoundedCornerShape(14.dp))
            .background(c.background)
            .border(2.dp, c.outline, RoundedCornerShape(14.dp)),
    )
}

/** A lazy list drops rows that scroll out of view; the lifted row must stay, or its drag would end. */
@Composable
internal fun KeepComposedWhile(lifted: Boolean) {
    val pinnable = LocalPinnableContainer.current
    DisposableEffect(lifted, pinnable) {
        val handle = if (lifted) pinnable?.pin() else null
        onDispose { handle?.release() }
    }
}

private const val LIFT_TILT = -1f
