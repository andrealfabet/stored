package io.github.andrealfabet.stored.ui.a11y

import android.view.View
import android.view.ViewGroup
import androidx.compose.ui.node.RootForTest
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getAllSemanticsNodes
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.ComposeAccessibilityValidator
import com.google.android.apps.common.testing.accessibility.framework.AccessibilityCheckResult.AccessibilityCheckResultType
import com.google.android.apps.common.testing.accessibility.framework.AccessibilityViewCheckResult
import com.google.android.apps.common.testing.accessibility.framework.checks.TextContrastCheck
import com.google.android.apps.common.testing.accessibility.framework.integrations.espresso.AccessibilityValidator

/**
 * Fails on a touch target under 48 dp, a missing label, low text contrast (Accessibility Test Framework) or
 * something clickable without a role, which the framework does not look for (REQ-35.1). Accepted findings are in
 * [A11yExceptions] only.
 */
internal class StoredA11yValidator : ComposeAccessibilityValidator {
    private val framework =
        AccessibilityValidator()
            .setRunChecksFromRootView(true)
            // Compose does not tell the framework its text colours, so contrast is read from a picture.
            .setCaptureScreenshots(true)
            .setSuppressingResultMatcher(A11yExceptions.results)
            .setThrowExceptionForErrors(false)

    override fun check(view: View) {
        val results = framework.checkAndReturnResults(view).filter { it.fails() }.map { it.describe() }
        val roleless =
            composeRoots(view)
                .flatMap { it.semanticsOwner.getAllSemanticsNodes(mergingEnabled = true) }
                .filter { it.isRoleless() && !A11yExceptions.isRolelessAllowed(it) }
                .map { "Clickable without a role: ${it.config}" }
        val findings = results + roleless
        if (findings.isNotEmpty()) throw AssertionError("Accessibility findings:\n" + findings.joinToString("\n"))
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

    private fun composeRoots(view: View): List<RootForTest> {
        val children = (view as? ViewGroup)?.let { group -> List(group.childCount) { group.getChildAt(it) } }.orEmpty()
        return listOfNotNull(view as? RootForTest) + children.flatMap { composeRoots(it) }
    }
}
