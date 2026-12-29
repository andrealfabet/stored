package io.github.andrealfabet.stored.ui.a11y

import android.graphics.Bitmap
import android.graphics.Canvas
import android.view.View
import android.view.ViewGroup
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.node.RootForTest
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getAllSemanticsNodes
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.ComposeAccessibilityValidator
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.round
import com.google.android.apps.common.testing.accessibility.framework.AccessibilityCheckResult.AccessibilityCheckResultType
import com.google.android.apps.common.testing.accessibility.framework.AccessibilityViewCheckResult
import com.google.android.apps.common.testing.accessibility.framework.Parameters
import com.google.android.apps.common.testing.accessibility.framework.checks.TextContrastCheck
import com.google.android.apps.common.testing.accessibility.framework.integrations.espresso.AccessibilityValidator
import com.google.android.apps.common.testing.accessibility.framework.utils.contrast.BitmapImage

/**
 * Fails on a touch target under 48 dp, a missing label, low text contrast (Accessibility Test Framework) or
 * something clickable without a role, which the framework does not look for (REQ-35.1). Accepted findings are in
 * [A11yExceptions] only.
 */
internal class StoredA11yValidator : ComposeAccessibilityValidator {
    private val framework =
        AccessibilityValidator()
            .setRunChecksFromRootView(true)
            // Replaced by pictureOf().
            .setCaptureScreenshots(false)
            .setSuppressingResultMatcher(A11yExceptions.results)
            .setThrowExceptionForErrors(false)

    override fun check(view: View) {
        val results = resultsFor(view.rootView).filter { it.fails() }.map { it.describe() }
        val roleless =
            nodesIn(view, merged = true)
                .filter { it.isRoleless() && !A11yExceptions.isRolelessAllowed(it) }
                .map { "Clickable without a role: ${it.config}" }
        val findings = results + roleless
        if (findings.isNotEmpty()) throw AssertionError("Accessibility findings:\n" + findings.joinToString("\n"))
    }

    /**
     * Compose does not tell the framework its text colours, so contrast is read from a picture, which has to show
     * each element where the framework thinks it is. Shortly after a dialog opens that can be the element's place
     * inside the window instead of on the screen, so the check runs again when the picture turns out to be misplaced.
     */
    private fun resultsFor(root: View): List<AccessibilityViewCheckResult> {
        var offset = IntOffset.Zero
        repeat(MAX_RUNS) {
            framework.setParameters(Parameters().apply { putScreenCapture(BitmapImage(pictureOf(root, offset))) })
            val results = framework.checkAndReturnResults(root)
            val reported = reportedOffset(results, root)
            if (reported == offset) return results
            offset = reported
        }
        error("The place of the window keeps changing, last seen at $offset")
    }

    private fun pictureOf(
        root: View,
        offset: IntOffset,
    ): Bitmap {
        val bitmap = Bitmap.createBitmap(offset.x + root.width, offset.y + root.height, Bitmap.Config.ARGB_8888)
        root.draw(Canvas(bitmap).apply { translate(offset.x.toFloat(), offset.y.toFloat()) })
        return bitmap
    }

    /** How far the places in [results] are from those inside the window. */
    private fun reportedOffset(
        results: List<AccessibilityViewCheckResult>,
        root: View,
    ): IntOffset {
        val inWindow = nodesIn(root, merged = false).filter { it.text() != null }.associateBy { it.text() }
        val offsets =
            results.mapNotNull { it.element }.distinct().mapNotNull { element ->
                val node = inWindow[element.text?.toString()] ?: return@mapNotNull null
                val reported = element.boundsInScreen
                (Offset(reported.left.toFloat(), reported.top.toFloat()) - node.boundsInWindow.topLeft).round()
            }
        // A text that is shown twice gives a wrong offset for one of them, so the most frequent offset counts.
        val counts = offsets.filter { it.x >= 0 && it.y >= 0 }.groupingBy { it }.eachCount()
        return counts.maxByOrNull { it.value }?.key ?: IntOffset.Zero
    }

    // Contrast read from a picture is only ever a warning. The other warnings are not part of REQ-35.1.
    private fun AccessibilityViewCheckResult.fails(): Boolean {
        val lowContrast =
            type == AccessibilityCheckResultType.WARNING &&
                accessibilityHierarchyCheck == TextContrastCheck::class.java
        return type == AccessibilityCheckResultType.ERROR || lowContrast
    }

    private fun AccessibilityViewCheckResult.describe(): String {
        val e = element
        return "${accessibilityHierarchyCheck?.simpleName}: $message " +
            "[tag=${e?.testTag}, text=${e?.text}, label=${e?.contentDescription}, bounds=${e?.boundsInScreen}]"
    }

    private fun SemanticsNode.isRoleless() =
        SemanticsActions.OnClick in config &&
            config.getOrNull(SemanticsProperties.Role) == null &&
            SemanticsActions.SetText !in config

    private fun SemanticsNode.text() = config.getOrNull(SemanticsProperties.Text)?.singleOrNull()?.text

    private fun nodesIn(
        view: View,
        merged: Boolean,
    ) = composeRoots(view).flatMap { it.semanticsOwner.getAllSemanticsNodes(mergingEnabled = merged) }

    private fun composeRoots(view: View): List<RootForTest> {
        val children = (view as? ViewGroup)?.let { group -> List(group.childCount) { group.getChildAt(it) } }.orEmpty()
        return listOfNotNull(view as? RootForTest) + children.flatMap { composeRoots(it) }
    }

    private companion object {
        const val MAX_RUNS = 4
    }
}
