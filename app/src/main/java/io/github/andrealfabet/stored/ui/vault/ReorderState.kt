package io.github.andrealfabet.stored.ui.vault

import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.scrollBy
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyListItemInfo
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import io.github.andrealfabet.stored.R
import io.github.andrealfabet.stored.ui.designsystem.StoredIcons
import io.github.andrealfabet.stored.ui.designsystem.StoredTheme
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch

/**
 * Drag to reorder over a [LazyListState], with no library (ADR-13, REQ-18.5, REQ-18.6).
 *
 * While a row is dragged the order lives only here, in [order]: the lifted row follows the finger ([pointerAt],
 * [liftedTop]), and when its centre is over another row the dragged row takes that place, so the other rows
 * shift. Near the top or bottom edge ([edge] px) the list scrolls by itself. Nothing is written while
 * dragging; [end] returns the new order once, for one `applyManualOrder` transaction.
 */
@Stable
class ReorderState(
    private val list: LazyListState,
    private val scope: CoroutineScope,
    private val edge: Float,
) {
    /** The row being dragged, if any. */
    var draggingId by mutableStateOf<String?>(null)
        private set

    /**
     * Top of the lifted row in the list's own coordinates: where the finger put it. It is drawn there over the list,
     * apart from its slot, so it moves smoothly while the slots below it change.
     */
    var liftedTop by mutableFloatStateOf(0f)
        private set

    /** The order shown while dragging, then until the stored order catches up. Null: show the rows as they come. */
    var order by mutableStateOf<List<String>?>(null)
        private set

    private var startOrder: List<String> = emptyList()
    private var autoScroll: Job? = null
    private var lastY: Float? = null

    /** Starts dragging [id] among [ids], the order on screen. */
    fun start(
        id: String,
        ids: List<String>,
    ) {
        val item = list.layoutInfo.visibleItemsInfo.firstOrNull { it.key == id } ?: return
        startOrder = ids
        order = ids
        liftedTop = top(item)
        draggingId = id
        autoScroll = scope.launch { scrollNearEdges() }
    }

    /**
     * Where the finger is, in the list's own coordinates, from every pointer event the list sees. The list does not
     * move while a row is dragged (only its content does), so these positions are steady, unlike the dragged row's.
     */
    fun pointerAt(y: Float) {
        val previous = lastY
        lastY = y
        if (draggingId != null && previous != null) {
            liftedTop += y - previous
            swapIfPastNeighbour()
        }
    }

    /**
     * The finger lifted. Returns the new order if it differs from the one at the start, else null. The new order
     * stays on screen until [settled] says the stored rows show it.
     */
    fun end(): List<String>? {
        autoScroll?.cancel()
        lastY = null
        val result = order?.takeIf { it != startOrder }
        draggingId = null
        if (result == null) order = null
        return result
    }

    /**
     * The stored rows now come in [ids]. Once they show the dropped order, or the set of rows changed (an add or a
     * delete), the temporary order is no longer needed.
     */
    fun settled(ids: List<String>) {
        val shown = order ?: return
        if (draggingId == null && (ids == shown || ids.toSet() != shown.toSet())) order = null
    }

    /** Height of the lifted row, from its slot. */
    fun liftedHeight(): Int =
        list.layoutInfo.visibleItemsInfo
            .firstOrNull { it.key == draggingId }
            ?.size ?: 0

    /** An item's top in the list's own coordinates (item offsets start after the top content padding). */
    private fun top(item: LazyListItemInfo): Float = (item.offset - list.layoutInfo.viewportStartOffset).toFloat()

    /**
     * The dragged row takes the slot under the lifted row's centre. Slots are found by index, not by row: a slot's
     * place does not change when rows swap, so a layout that is one frame behind cannot undo the last swap.
     */
    private fun swapIfPastNeighbour() {
        val ids = order ?: return
        val centre = liftedTop + liftedHeight() / 2f
        val slot =
            list.layoutInfo.visibleItemsInfo.firstOrNull { centre >= top(it) && centre < top(it) + it.size } ?: return
        val from = ids.indexOf(draggingId)
        val to = slot.index
        if (from >= 0 && to != from && to in ids.indices) {
            order = ids.toMutableList().apply { add(to, removeAt(from)) }
        }
    }

    /**
     * Scrolls while the lifted row sits in the top or bottom edge zone and the list can still move that way. Outside
     * the zones it waits for the row to move, asking for no frames.
     */
    private suspend fun scrollNearEdges() {
        snapshotFlow { edgeSpeed() }.collectLatest { speed ->
            while (speed != 0f) {
                withFrameNanos { }
                list.scrollBy(speed)
                // The rows moved under the lifted one, which stays with the finger.
                swapIfPastNeighbour()
            }
        }
    }

    /** Px per frame to scroll: negative up, positive down, 0 outside the edge zones or when the list cannot move. */
    private fun edgeSpeed(): Float {
        if (draggingId == null) return 0f
        val height = list.layoutInfo.viewportSize.height
        val bottom = liftedTop + liftedHeight()
        val speed =
            when {
                liftedTop < edge -> liftedTop - edge
                bottom > height - edge -> bottom - (height - edge)
                else -> 0f
            } / EDGE_SLOWDOWN
        val canScroll = if (speed < 0f) list.canScrollBackward else list.canScrollForward
        return if (canScroll) speed else 0f
    }

    private companion object {
        /** Scroll by this fraction of how deep the row is into the edge zone, per frame. */
        const val EDGE_SLOWDOWN = 4f
    }
}

/** "Seret ke atas atau ke bawah, lalu lepas" while a row is lifted (ui-16). */
@Composable
internal fun ReorderHint(modifier: Modifier) {
    val c = StoredTheme.colors
    Row(
        modifier
            .padding(bottom = 28.dp)
            .heightIn(min = 40.dp)
            .clip(RoundedCornerShape(20.dp))
            .background(c.ink)
            .padding(horizontal = 16.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Icon(StoredIcons.Sort, contentDescription = null, tint = c.amber, modifier = Modifier.size(18.dp))
        Text(stringResource(R.string.reorder_hint), style = StoredTheme.typography.secondary, color = c.surface)
    }
}

/** [ReorderState] over [list], scrolling by itself within 48 dp of the list's edges. */
@Composable
internal fun rememberReorderState(list: LazyListState): ReorderState {
    val scope = rememberCoroutineScope()
    val edge = with(LocalDensity.current) { 48.dp.toPx() }
    return remember(list) { ReorderState(list, scope, edge) }
}
