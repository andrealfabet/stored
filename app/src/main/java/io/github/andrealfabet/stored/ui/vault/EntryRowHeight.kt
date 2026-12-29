package io.github.andrealfabet.stored.ui.vault

import androidx.compose.runtime.Composable
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import io.github.andrealfabet.stored.ui.designsystem.StoredSpacing
import io.github.andrealfabet.stored.ui.designsystem.StoredTheme

/** 72 dp, more when a large system font size makes the two lines taller (REQ-35.2). */
@Composable
internal fun entryRowHeight(): Dp {
    val t = StoredTheme.typography
    val lines = with(LocalDensity.current) { t.bodyStrong.lineHeight.toDp() + t.secondary.lineHeight.toDp() }
    return maxOf(StoredSpacing.listRowHeight, lines + LINE_GAP + ROW_PADDING * 2)
}

private val LINE_GAP = 2.dp
private val ROW_PADDING = 10.dp
