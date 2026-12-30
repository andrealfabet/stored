package io.github.andrealfabet.stored.ui.a11y

import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.test.platform.app.InstrumentationRegistry
import com.google.android.apps.common.testing.accessibility.framework.AccessibilityViewCheckResult
import com.google.android.apps.common.testing.accessibility.framework.checks.TextContrastCheck
import com.google.android.apps.common.testing.accessibility.framework.checks.TouchTargetSizeCheck
import io.github.andrealfabet.stored.R
import io.github.andrealfabet.stored.ui.designsystem.StoredColors
import io.github.andrealfabet.stored.ui.settings.ABOUT_ROW_TAG
import io.github.andrealfabet.stored.ui.vault.SORT_CHIP_TAG
import org.hamcrest.Description
import org.hamcrest.Matcher
import org.hamcrest.TypeSafeMatcher

/** Every accepted accessibility finding, each as narrow as it can be and with its reason (ADR-43, REQ-35.1). */
internal object A11yExceptions {
    val results: Matcher<AccessibilityViewCheckResult> =
        object : TypeSafeMatcher<AccessibilityViewCheckResult>() {
            override fun matchesSafely(item: AccessibilityViewCheckResult) =
                isFieldFrame(item) || isCoveredChip(item) || isAboutRowUnderMessage(item)

            override fun describeTo(description: Description) {
                description.appendText("a finding accepted in A11yExceptions")
            }
        }

    private val notTextColors = StoredColors().let { setOf(it.line.toArgb(), it.background.toArgb()) }

    /**
     * The framework guesses a text field's text colour from its picture and takes the field's frame or the page
     * behind its rounded corners instead, because they cover more pixels than the text. Only a guess of exactly
     * those colours is accepted. The real text colours are checked by StoredColorsContrastTest.
     */
    private fun isFieldFrame(item: AccessibilityViewCheckResult): Boolean {
        val metadata = item.metadata
        return item.accessibilityHierarchyCheck == TextContrastCheck::class.java &&
            item.element?.accessibilityClassName?.toString() == "android.widget.EditText" &&
            metadata != null &&
            metadata.containsKey(TextContrastCheck.KEY_FOREGROUND_COLOR) &&
            metadata.getInt(TextContrastCheck.KEY_FOREGROUND_COLOR) in notTextColors
    }

    /**
     * A row scrolled partly under the top of the entry list is reported with a widened touch area that covers the
     * lower part of the 48 dp sort chip above the list. Taps there still reach the chip:
     * EntryListSortTest.chipTakesTapsOnItsLowerEdgeOverAScrolledList.
     */
    private fun isCoveredChip(item: AccessibilityViewCheckResult) =
        item.accessibilityHierarchyCheck == TouchTargetSizeCheck::class.java &&
            item.element?.testTag == SORT_CHIP_TAG

    /**
     * The messages of Settings lie over the end of the page for four seconds and can cover part of its last row,
     * which is then reported with only the height left uncovered. Accepted while such a message is on screen; the
     * row's own height is checked by AboutScreenTest.
     */
    private fun isAboutRowUnderMessage(item: AccessibilityViewCheckResult): Boolean {
        val row = item.element
        return item.accessibilityHierarchyCheck == TouchTargetSizeCheck::class.java &&
            row?.testTag == ABOUT_ROW_TAG &&
            row.window.allViews.any { it.text?.toString() in settingsMessages }
    }

    private val settingsMessages: Set<String> by lazy {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        listOf(R.string.backup_saved, R.string.undo_import_failed, R.string.undo_import_unreadable)
            .map { context.getString(it) }
            .toSet()
    }

    /**
     * The drag handle and the scrim of Material's ModalBottomSheet. Both have a label and an action, but Material
     * sets no role and offers no way to add one.
     */
    fun isRolelessAllowed(node: SemanticsNode): Boolean {
        val labels = node.config.getOrNull(SemanticsProperties.ContentDescription).orEmpty()
        return labels.isNotEmpty() && labels.all { it in sheetLabels }
    }

    private val sheetLabels: Set<String> by lazy {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        listOf("m3c_bottom_sheet_drag_handle_description", "close_sheet")
            .map { context.resources.getIdentifier(it, "string", context.packageName) }
            .filter { it != 0 }
            .map { context.getString(it) }
            .toSet()
    }
}
