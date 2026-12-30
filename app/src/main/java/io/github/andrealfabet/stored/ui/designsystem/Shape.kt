package io.github.andrealfabet.stored.ui.designsystem

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/** Corner radii from the Fondasi sheet. */
@Immutable
data class StoredShapes(
    /** Entry avatar. */
    val small: RoundedCornerShape = RoundedCornerShape(12.dp),
    /** Fields. */
    val field: RoundedCornerShape = RoundedCornerShape(14.dp),
    /** Buttons, snackbar, notes. */
    val medium: RoundedCornerShape = RoundedCornerShape(16.dp),
    /** Cards and list groups. */
    val large: RoundedCornerShape = RoundedCornerShape(20.dp),
)

/** Spacing in multiples of 4 dp; pages use a 16 dp margin, card content 16 dp. */
object StoredSpacing {
    val xxs: Dp = 4.dp
    val xs: Dp = 8.dp
    val s: Dp = 12.dp
    val m: Dp = 16.dp
    val l: Dp = 24.dp
    val xl: Dp = 32.dp
    val xxl: Dp = 40.dp
    val pageMargin: Dp = m

    /** Minimum touch target (REQ-10.4). */
    val minTouch: Dp = 48.dp
    val buttonHeight: Dp = 56.dp
    val listRowHeight: Dp = 72.dp
}

val LocalStoredShapes = staticCompositionLocalOf { StoredShapes() }
