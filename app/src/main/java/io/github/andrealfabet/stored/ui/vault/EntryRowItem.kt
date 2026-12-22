package io.github.andrealfabet.stored.ui.vault

import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.waitForUpOrCancellation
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
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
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

private val CARD_RADIUS = 20.dp

/**
 * 72 dp row in the white card: avatar letter, title, "username · host", and the copy glyph, or the amber
 * "Disalin" mark for [copied] (ui-06, REQ-14.2). A tap copies on the finger's up ([detectTapOnUp], ADR-12);
 * TalkBack users get the same through the row's click action "Salin password <judul>".
 */
@Composable
internal fun EntryRowItem(
    row: EntryListRow,
    first: Boolean,
    last: Boolean,
    copied: Boolean,
    onTap: (TapTiming?) -> Unit,
    onReveal: () -> Unit,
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
            .background(if (copied) c.amberTint else c.surface)
            .testTag(entryRowTag(row.id)),
    ) {
        val copyLabel = stringResource(R.string.entry_copy_password, row.title)
        val revealLabel = stringResource(R.string.reveal_action)
        val tap by rememberUpdatedState(onTap)
        Row(
            Modifier
                .fillMaxWidth()
                .height(72.dp)
                .pointerInput(Unit) { detectTapOnUp { tap(it) } }
                .rowActions(copyLabel, revealLabel, onCopy = { onTap(null) }, onReveal = onReveal)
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

/**
 * One TalkBack stop per row: click = "Salin password <judul>"; "Lihat password" is a custom action, because
 * TalkBack's own double tap only activates (ADR-12, REQ-21.2).
 */
private fun Modifier.rowActions(
    copyLabel: String,
    revealLabel: String,
    onCopy: () -> Unit,
    onReveal: () -> Unit,
): Modifier =
    semantics(mergeDescendants = true) {
        role = Role.Button
        onClick(label = copyLabel) {
            onCopy()
            true
        }
        customActions =
            listOf(
                CustomAccessibilityAction(revealLabel) {
                    onReveal()
                    true
                },
            )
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
