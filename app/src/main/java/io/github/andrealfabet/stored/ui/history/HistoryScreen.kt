package io.github.andrealfabet.stored.ui.history

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.andrealfabet.stored.R
import io.github.andrealfabet.stored.ui.designsystem.StoredIconButton
import io.github.andrealfabet.stored.ui.designsystem.StoredIcons
import io.github.andrealfabet.stored.ui.designsystem.StoredSnackbar
import io.github.andrealfabet.stored.ui.designsystem.StoredSpacing
import io.github.andrealfabet.stored.ui.designsystem.StoredTheme

/**
 * ui-10 "Riwayat versi" (REQ-22.3): Kembali, the title with the entry's title under it, the versions newest first
 * and the closing note. While the history loads only the top bar shows; once the entry is gone [onGone] takes the
 * user back to the list (REQ-22.5).
 */
@Composable
fun HistoryScreen(
    vm: HistoryViewModel,
    onBack: () -> Unit,
    onGone: () -> Unit,
) {
    val state by vm.state.collectAsStateWithLifecycle()
    val message by vm.message.collectAsStateWithLifecycle()
    // The system back goes the same way as Kembali, so a restore reaches the form (ADR-22).
    BackHandler(onBack = onBack)
    LaunchedEffect(state) { if (state == HistoryUiState.Gone) onGone() }
    val content = state as? HistoryUiState.Content
    Box(
        Modifier
            .fillMaxSize()
            .background(StoredTheme.colors.background)
            .safeDrawingPadding(),
    ) {
        Column(Modifier.fillMaxSize()) {
            HistoryTopBar(content?.entryTitle, onBack)
            if (content != null) HistoryList(content, vm::onRestore)
        }
        message?.let {
            StoredSnackbar(
                messageText(it),
                Modifier.align(Alignment.BottomCenter).fillMaxWidth().padding(16.dp, 0.dp, 16.dp, 24.dp),
            )
        }
    }
}

@Composable
private fun messageText(message: HistoryMessage): String =
    when (message) {
        is HistoryMessage.Restored -> {
            pluralStringResource(R.plurals.history_restored_message, message.versionNo, message.versionNo)
        }

        is HistoryMessage.Same -> {
            pluralStringResource(R.plurals.history_same_message, message.versionNo, message.versionNo)
        }

        HistoryMessage.Failed -> {
            stringResource(R.string.history_failed_message)
        }
    }

@Composable
private fun HistoryList(
    content: HistoryUiState.Content,
    onRestore: (Int) -> Unit,
) {
    val last = content.items.lastIndex
    LazyColumn(
        Modifier.fillMaxSize(),
        // Room at the bottom so the snackbar does not cover the last card's "Pulihkan".
        contentPadding = PaddingValues(start = StoredSpacing.m, end = StoredSpacing.m, top = 4.dp, bottom = 96.dp),
        verticalArrangement = Arrangement.spacedBy(CARD_GAP),
    ) {
        itemsIndexed(content.items, key = { _, item -> item.versionNo }) { index, item ->
            HistoryCard(
                item,
                first = index == 0,
                last = index == last,
                restoring = content.restoring,
                onRestore = onRestore,
            )
        }
        item(key = "note") {
            Text(
                stringResource(R.string.history_note),
                style = StoredTheme.typography.caption.copy(lineHeight = 19.sp),
                color = StoredTheme.colors.ink3,
                modifier = Modifier.padding(start = TIMELINE_INDENT, top = 4.dp),
            )
        }
    }
}

/** 64 dp bar: Kembali, "Riwayat versi" and, once known, the entry's title. */
@Composable
private fun HistoryTopBar(
    entryTitle: String?,
    onBack: () -> Unit,
) {
    val c = StoredTheme.colors
    Row(
        Modifier
            .fillMaxWidth()
            .heightIn(min = 64.dp)
            .padding(horizontal = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        StoredIconButton(StoredIcons.Back, stringResource(R.string.action_back), onBack, tint = c.ink)
        Column(Modifier.weight(1f)) {
            Text(
                stringResource(R.string.history_title),
                style = StoredTheme.typography.title,
                color = c.ink,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.semantics { heading() },
            )
            if (entryTitle != null) {
                Text(
                    entryTitle,
                    style = StoredTheme.typography.caption,
                    color = c.ink3,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}
