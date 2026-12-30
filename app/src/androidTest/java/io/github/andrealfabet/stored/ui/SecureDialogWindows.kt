package io.github.andrealfabet.stored.ui

import android.view.View
import android.view.ViewGroup
import android.view.WindowManager
import android.view.inspector.WindowInspector
import androidx.test.platform.app.InstrumentationRegistry

/**
 * Counts this process's dialog windows (TYPE_APPLICATION) whose layout params say FLAG_SECURE (REQ-7.2). With
 * [filteringTouches], counts only those holding a view that drops touches through overlays (REQ-7.3).
 */
fun secureDialogWindows(filteringTouches: Boolean): Int {
    var found = 0
    InstrumentationRegistry.getInstrumentation().runOnMainSync {
        found =
            WindowInspector.getGlobalWindowViews().count { root ->
                val params = root.layoutParams as? WindowManager.LayoutParams
                params != null &&
                    params.type == WindowManager.LayoutParams.TYPE_APPLICATION &&
                    params.flags and WindowManager.LayoutParams.FLAG_SECURE != 0 &&
                    (!filteringTouches || filtersTouches(root))
            }
    }
    return found
}

private fun filtersTouches(view: View): Boolean =
    view.filterTouchesWhenObscured ||
        (view is ViewGroup && (0 until view.childCount).any { filtersTouches(view.getChildAt(it)) })
