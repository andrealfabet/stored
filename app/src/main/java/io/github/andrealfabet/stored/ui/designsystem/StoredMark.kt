package io.github.andrealfabet.stored.ui.designsystem

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.Dp
import io.github.andrealfabet.stored.R

/**
 * The app mark (option G padlock) as a squircle: the launcher foreground on amber. The adaptive-icon
 * foreground is drawn on a 108 dp canvas with a 72 dp visible area, so it is scaled by 108/72.
 */
@Composable
fun StoredMark(
    size: Dp,
    modifier: Modifier = Modifier,
) {
    Box(
        modifier
            .size(size)
            .clip(RoundedCornerShape(size * SQUIRCLE_RADIUS))
            .background(StoredTheme.colors.amber),
        contentAlignment = Alignment.Center,
    ) {
        Image(
            painter = painterResource(R.drawable.ic_launcher_foreground),
            contentDescription = null,
            modifier = Modifier.requiredSize(size * ADAPTIVE_SCALE),
        )
    }
}

private const val SQUIRCLE_RADIUS = 0.28f
private const val ADAPTIVE_SCALE = 1.5f
