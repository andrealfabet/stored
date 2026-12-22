package io.github.andrealfabet.stored.ui.vault

import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.ui.input.pointer.AwaitPointerEventScope
import androidx.compose.ui.input.pointer.PointerInputChange
import androidx.compose.ui.input.pointer.PointerInputScope
import androidx.compose.ui.input.pointer.changedToUp
import androidx.compose.ui.input.pointer.isOutOfBounds

/**
 * One gesture detector per row (ADR-12):
 * - finger up before the long-press timeout, and not taken by a scroll: [onTap] at once. Unlike
 *   `combinedClickable`, it never waits for a possible second tap, so copying is not delayed (REQ-14.1); telling a
 *   double tap apart is the ViewModel's job, from the [TapTiming] passed along.
 * - held past the timeout: [onLongPressStart] (haptic), then, if released without moving past touch slop,
 *   [onLongPress] (select mode, REQ-17.1). Moving past the slop is a drag (task 22.2) and does nothing here.
 *   After a long press the events are consumed, so the swipe around the row does not move.
 */
internal suspend fun PointerInputScope.detectRowGestures(
    onTap: (TapTiming) -> Unit,
    onLongPressStart: () -> Unit,
    onLongPress: () -> Unit,
) = awaitEachGesture {
    val down = awaitFirstDown()
    var ended = false
    val up =
        withTimeoutOrNull(viewConfiguration.longPressTimeoutMillis) {
            awaitTapUp(down, viewConfiguration.touchSlop).also { ended = true }
        }
    when {
        up != null -> {
            up.consume()
            onTap(TapTiming(down.uptimeMillis, up.uptimeMillis, viewConfiguration.doubleTapTimeoutMillis))
        }

        // Moved, or taken by a scroll or a swipe, before the timeout.
        ended -> {
            Unit
        }

        else -> {
            onLongPressStart()
            if (releasedInPlace(down, viewConfiguration.touchSlop)) onLongPress()
        }
    }
}

/**
 * The up of [down]'s pointer if it lifts before moving more than [slop] and without anyone consuming it; null
 * as soon as it moves that far, is consumed (scroll, swipe), or leaves the row.
 */
private suspend fun AwaitPointerEventScope.awaitTapUp(
    down: PointerInputChange,
    slop: Float,
): PointerInputChange? {
    var up: PointerInputChange? = null
    var gone = false
    while (up == null && !gone) {
        val change = awaitPointerEvent().changes.firstOrNull { it.id == down.id }
        gone =
            change == null ||
            change.isConsumed ||
            change.isOutOfBounds(size, extendedTouchPadding) ||
            (change.position - down.position).getDistance() > slop
        if (!gone && change?.changedToUp() == true) up = change
    }
    return up
}

/** True if the pointer of [down] lifts without moving more than [slop] from where it went down. */
private suspend fun AwaitPointerEventScope.releasedInPlace(
    down: PointerInputChange,
    slop: Float,
): Boolean {
    var released = false
    var change: PointerInputChange? = down
    while (change != null && !released) {
        change = awaitPointerEvent().changes.firstOrNull { it.id == down.id }
        // Read before consuming: changedToUp() is false for a consumed change.
        released = change?.changedToUp() == true
        change?.consume()
        if (change != null && (change.position - down.position).getDistance() > slop) change = null
    }
    return released && change != null
}
