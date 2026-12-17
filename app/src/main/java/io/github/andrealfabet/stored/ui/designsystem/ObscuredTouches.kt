package io.github.andrealfabet.stored.ui.designsystem

import android.view.View
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.ui.platform.LocalView
import java.util.WeakHashMap

/**
 * Turns on `View.filterTouchesWhenObscured` for the window that hosts the caller while it is composed
 * (REQ-7.3): touches that arrive while another app's window covers this one (tapjacking overlays) are
 * dropped before Compose sees them. Several callers in one window are counted, so the flag goes back to
 * its old value only when the last one leaves.
 */
@Composable
fun FilterTouchesWhenObscured() {
    val view = LocalView.current
    DisposableEffect(view) {
        ObscuredTouchCounter.acquire(view)
        onDispose { ObscuredTouchCounter.release(view) }
    }
}

internal object ObscuredTouchCounter {
    private class Entry(
        val previous: Boolean,
        var count: Int,
    )

    private val entries = WeakHashMap<View, Entry>()

    fun acquire(view: View) {
        val entry = entries.getOrPut(view) { Entry(view.filterTouchesWhenObscured, 0) }
        entry.count++
        view.filterTouchesWhenObscured = true
    }

    fun release(view: View) {
        val entry = entries[view] ?: return
        entry.count--
        if (entry.count <= 0) {
            entries.remove(view)
            view.filterTouchesWhenObscured = entry.previous
        }
    }
}
