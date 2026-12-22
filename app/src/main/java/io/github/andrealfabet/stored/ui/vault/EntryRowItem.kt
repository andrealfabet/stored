package io.github.andrealfabet.stored.ui.vault

import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.waitForUpOrCancellation
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.SwipeToDismissBox
import androidx.compose.material3.SwipeToDismissBoxDefaults
import androidx.compose.material3.SwipeToDismissBoxState
import androidx.compose.material3.SwipeToDismissBoxValue
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.PointerInputScope
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.github.andrealfabet.stored.R
import io.github.andrealfabet.stored.ui.designsystem.StoredIcons
import io.github.andrealfabet.stored.ui.designsystem.StoredTheme
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

private val CARD_RADIUS = 20.dp

/** What a row can do: tap (copy or, on a second tap, reveal), and the swipe actions edit and delete. */
class RowCallbacks(
    val onTap: (TapTiming?) -> Unit = {},
    val onReveal: () -> Unit = {},
    val onEdit: () -> Unit = {},
    val onDelete: () -> Unit = {},
)

/**
 * 72 dp row in the white card: avatar letter, title, "username · host", and the copy glyph, or the amber
 * "Disalin" mark for [copied] (ui-06, REQ-14.2). A tap copies on the finger's up ([detectTapOnUp], ADR-12).
 * Swiping left past the threshold edits, right deletes (ui-07, REQ-16.1 to REQ-16.3). TalkBack users get all of
 * it as actions on the row (REQ-16.9).
 */
@Composable
internal fun EntryRowItem(
    row: EntryListRow,
    first: Boolean,
    last: Boolean,
    copied: Boolean,
    actions: RowCallbacks,
) {
    val c = StoredTheme.colors
    val shape =
        RoundedCornerShape(
            topStart = if (first) CARD_RADIUS else 0.dp,
            topEnd = if (first) CARD_RADIUS else 0.dp,
            bottomStart = if (last) CARD_RADIUS else 0.dp,
            bottomEnd = if (last) CARD_RADIUS else 0.dp,
        )
    Column(
        Modifier
            .fillMaxWidth()
            .clip(shape)
            .background(c.surface)
            .testTag(entryRowTag(row.id)),
    ) {
        SwipeRow(onEdit = actions.onEdit, onDelete = actions.onDelete) {
            RowContent(row, copied, actions)
        }
        if (!last) {
            Box(
                Modifier
                    .padding(start = 70.dp)
                    .fillMaxWidth()
                    .height(1.dp)
                    .background(c.line),
            )
        }
    }
}

@Composable
private fun RowContent(
    row: EntryListRow,
    copied: Boolean,
    actions: RowCallbacks,
) {
    val c = StoredTheme.colors
    val labels =
        RowLabels(
            copy = stringResource(R.string.entry_copy_password, row.title),
            reveal = stringResource(R.string.reveal_action),
            edit = stringResource(R.string.row_edit),
            delete = stringResource(R.string.row_delete),
        )
    val tap by rememberUpdatedState(actions.onTap)
    Row(
        Modifier
            .fillMaxWidth()
            .height(72.dp)
            .background(if (copied) c.amberTint else c.surface)
            .pointerInput(Unit) { detectTapOnUp { tap(it) } }
            .rowActions(labels, actions)
            .padding(horizontal = 16.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        Avatar(row)
        RowText(row, Modifier.weight(1f))
        if (copied) {
            CopiedMark()
        } else {
            Icon(StoredIcons.Copy, contentDescription = null, tint = c.dotEmpty, modifier = Modifier.size(20.dp))
        }
    }
}

/**
 * [SwipeToDismissBox] with ui-07's backgrounds. Swiping left past the threshold calls [onEdit] and springs back;
 * swiping right calls [onDelete], and the row leaves with the data. Released before the threshold, it springs
 * back and nothing happens (REQ-16.3).
 */
@Composable
private fun SwipeRow(
    onEdit: () -> Unit,
    onDelete: () -> Unit,
    content: @Composable () -> Unit,
) {
    // Not rememberSaveable: the list keeps saved state per key, so a row back from Urungkan would come back
    // already swiped away and be deleted again.
    val threshold = SwipeToDismissBoxDefaults.positionalThreshold
    val state = remember { SwipeToDismissBoxState(SwipeToDismissBoxValue.Settled, threshold) }
    val scope = rememberCoroutineScope()
    // Act once per swipe, even if the box reports the settled swipe again on a later composition.
    var handled by remember { mutableStateOf(false) }
    LaunchedEffect(state.currentValue) {
        if (state.currentValue == SwipeToDismissBoxValue.Settled) handled = false
    }
    SwipeToDismissBox(
        state = state,
        backgroundContent = { SwipeBackground(state.dismissDirection) },
        onDismiss = { value ->
            if (value != SwipeToDismissBoxValue.Settled && !handled) {
                handled = true
                if (value == SwipeToDismissBoxValue.EndToStart) {
                    scope.launch { state.reset() }
                    onEdit()
                } else {
                    onDelete()
                }
            }
        },
    ) { content() }
    // A delete that did not happen (vault locked meanwhile) leaves the row in place: bring it back.
    LaunchedEffect(state.currentValue) {
        if (state.currentValue == SwipeToDismissBoxValue.StartToEnd) {
            delay(SWIPE_BACK_MILLIS)
            state.reset()
        }
    }
}

/** Ink "Edit" on the right while swiping left, danger "Hapus" on the left while swiping right (ui-07). */
@Composable
private fun SwipeBackground(direction: SwipeToDismissBoxValue) {
    val c = StoredTheme.colors
    val look =
        when (direction) {
            SwipeToDismissBoxValue.EndToStart -> {
                SwipeLook(c.ink, StoredIcons.Edit, R.string.row_edit, Alignment.CenterEnd)
            }

            SwipeToDismissBoxValue.StartToEnd -> {
                SwipeLook(c.danger, StoredIcons.Trash, R.string.row_delete, Alignment.CenterStart)
            }

            SwipeToDismissBoxValue.Settled -> {
                return
            }
        }
    Box(Modifier.fillMaxSize().background(look.color).padding(horizontal = 28.dp), contentAlignment = look.alignment) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Icon(look.icon, contentDescription = null, tint = c.surface, modifier = Modifier.size(20.dp))
            Text(
                stringResource(look.label),
                style = StoredTheme.typography.bodyStrong.copy(fontSize = 15.sp),
                color = c.surface,
            )
        }
    }
}

private data class SwipeLook(
    val color: Color,
    val icon: ImageVector,
    val label: Int,
    val alignment: Alignment,
)

private class RowLabels(
    val copy: String,
    val reveal: String,
    val edit: String,
    val delete: String,
)

/** If a swiped-away row is still there after this long, its delete did not happen. */
private const val SWIPE_BACK_MILLIS = 1_000L

/**
 * One TalkBack stop per row: click = "Salin password <judul>"; "Lihat password", "Edit" and "Hapus" are custom
 * actions, because TalkBack's own double tap only activates and swiping is not available (ADR-12, REQ-16.9,
 * REQ-21.2).
 */
private fun Modifier.rowActions(
    labels: RowLabels,
    actions: RowCallbacks,
): Modifier =
    semantics(mergeDescendants = true) {
        role = Role.Button
        onClick(label = labels.copy) {
            actions.onTap(null)
            true
        }
        customActions =
            listOf(
                CustomAccessibilityAction(labels.reveal) {
                    actions.onReveal()
                    true
                },
                CustomAccessibilityAction(labels.edit) {
                    actions.onEdit()
                    true
                },
                CustomAccessibilityAction(labels.delete) {
                    actions.onDelete()
                    true
                },
            )
    }

/** Avatar letter on its tint (ui-06). */
@Composable
internal fun Avatar(row: EntryListRow) {
    val avatars = StoredTheme.colors.avatars
    val (background, letter) = avatars[row.tint % avatars.size]
    Box(
        Modifier.size(40.dp).clip(RoundedCornerShape(12.dp)).background(background),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            row.initial,
            style = StoredTheme.typography.heading.copy(fontSize = 17.sp, fontWeight = FontWeight.SemiBold),
            color = letter,
        )
    }
}

/** Title and "username · host" (or "Tanpa username"), one line each. */
@Composable
private fun RowText(
    row: EntryListRow,
    modifier: Modifier,
) {
    val c = StoredTheme.colors
    Column(modifier, verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Text(
            row.title,
            style = StoredTheme.typography.bodyStrong,
            color = c.ink,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        Text(
            row.subtitle ?: stringResource(R.string.entry_no_username),
            style = StoredTheme.typography.secondary,
            color = c.ink3,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

/** Amber "Disalin" pill that takes the copy glyph's place for 1.5 s (REQ-14.2). */
@Composable
private fun CopiedMark() {
    val c = StoredTheme.colors
    Row(
        Modifier
            .height(28.dp)
            .clip(RoundedCornerShape(14.dp))
            .background(c.amber)
            .padding(start = 8.dp, end = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Icon(StoredIcons.Check, contentDescription = null, tint = c.ink, modifier = Modifier.size(16.dp))
        Text(
            stringResource(R.string.entry_copied),
            style = StoredTheme.typography.secondary.copy(fontSize = 13.sp, fontWeight = FontWeight.SemiBold),
            color = c.ink,
        )
    }
}

/**
 * Says "Password <judul> disalin" to TalkBack when [copiedTitle] appears (REQ-14.2). A separate live region, because
 * one inside the row would be merged into the row's own semantics.
 */
@Composable
internal fun CopyAnnouncer(copiedTitle: String?) {
    val text = copiedTitle?.let { stringResource(R.string.entry_copied_announce, it) }.orEmpty()
    Box(
        Modifier.size(1.dp).semantics {
            liveRegion = LiveRegionMode.Polite
            contentDescription = text
        },
    )
}

/**
 * Calls [onTap] as soon as the finger lifts, if it lifts before the long-press timeout and was not taken by a scroll
 * (ADR-12). Unlike `combinedClickable`, it never waits for a possible second tap, so copying is not delayed
 * (REQ-14.1). Telling a double tap apart is the ViewModel's job, from the [TapTiming] passed along.
 */
private suspend fun PointerInputScope.detectTapOnUp(onTap: (TapTiming) -> Unit) =
    awaitEachGesture {
        val down = awaitFirstDown()
        val up = withTimeoutOrNull(viewConfiguration.longPressTimeoutMillis) { waitForUpOrCancellation() }
        if (up != null) {
            up.consume()
            onTap(TapTiming(down.uptimeMillis, up.uptimeMillis, viewConfiguration.doubleTapTimeoutMillis))
        }
    }
