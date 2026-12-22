package io.github.andrealfabet.stored.ui.vault

import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.pointer.AwaitPointerEventScope
import androidx.compose.ui.input.pointer.PointerInputChange
import androidx.compose.ui.input.pointer.PointerInputScope
import androidx.compose.ui.input.pointer.changedToUp
import androidx.compose.ui.input.pointer.isOutOfBounds

/** What a row's gestures lead to. [toRoot] maps a point of the row to the window, so a drag survives row moves. */
internal class RowGestureHandlers(
    val onTap: (TapTiming) -> Unit,
    val onLongPressStart: () -> Unit,
    val onLongPress: () -> Unit,
    /** Null while dragging is not allowed (select mode); a long press then never starts a drag. */
    val drag: () -> RowDragHandlers?,
    val toRoot: (Offset) -> Offset,
)

/**
 * A drag of the row after a long press (ADR-13, REQ-18.5): its start and its end. The moves in between are read
 * by the list ([ReorderState.pointerAt]), because the row itself moves while dragged.
 */
internal class RowDragHandlers(
    val onStart: () -> Unit,
    val onEnd: () -> Unit,
)

/**
 * One gesture detector per row (ADR-12):
 * - finger up before the long-press timeout, and not taken by a scroll: [RowGestureHandlers.onTap] at once.
 *   Unlike `combinedClickable`, it never waits for a possible second tap, so copying is not delayed (REQ-14.1);
 *   telling a double tap apart is the ViewModel's job, from the [TapTiming] passed along.
 * - held past the timeout: [RowGestureHandlers.onLongPressStart] (haptic). Released without moving past touch
 *   slop, it is a long press (select mode, REQ-17.1). Moving past the slop starts a drag (ADR-13). After a long
 *   press every event is consumed, so neither the swipe around the row nor the list scroll moves.
 */
internal suspend fun PointerInputScope.detectRowGestures(handlers: RowGestureHandlers) =
    awaitEachGesture {
        val down = awaitFirstDown()
        var ended = false
        val up =
            withTimeoutOrNull(viewConfiguration.longPressTimeoutMillis) {
                awaitTapUp(down, viewConfiguration.touchSlop).also { ended = true }
            }
        when {
            up != null -> {
                up.consume()
                handlers.onTap(TapTiming(down.uptimeMillis, up.uptimeMillis, viewConfiguration.doubleTapTimeoutMillis))
            }

            // Moved, or taken by a scroll or a swipe, before the timeout.
            ended -> {
                Unit
            }

            else -> {
                handlers.onLongPressStart()
                afterLongPress(down, viewConfiguration.touchSlop, handlers)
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

/**
 * Follows [down]'s pointer after a long press until it lifts, consuming every event. Lifted within [slop]: a long
 * press. Past [slop]: a drag, if allowed.
 */
private suspend fun AwaitPointerEventScope.afterLongPress(
    down: PointerInputChange,
    slop: Float,
    handlers: RowGestureHandlers,
) {
    val startInRoot = handlers.toRoot(down.position)
    val drag = handlers.drag()
    var moved = false
    var dragging = false
    var lifted = false
    while (!lifted) {
        val change = awaitPointerEvent().changes.firstOrNull { it.id == down.id } ?: break
        // Read before consuming: changedToUp() is false for a consumed change.
        lifted = change.changedToUp()
        change.consume()
        val inRoot = handlers.toRoot(change.position)
        moved = moved || (inRoot - startInRoot).getDistance() > slop
        if (moved && !dragging && drag != null) {
            dragging = true
            drag.onStart()
        }
    }
    when {
        dragging -> drag?.onEnd()
        lifted && !moved -> handlers.onLongPress()
        else -> Unit
    }
}
