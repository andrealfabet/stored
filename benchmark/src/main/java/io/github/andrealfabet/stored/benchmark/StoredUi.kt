package io.github.andrealfabet.stored.benchmark

import androidx.test.uiautomator.By
import androidx.test.uiautomator.BySelector
import androidx.test.uiautomator.Direction
import androidx.test.uiautomator.StaleObjectException
import androidx.test.uiautomator.UiDevice
import androidx.test.uiautomator.UiObject2
import androidx.test.uiautomator.Until
import java.util.regex.Pattern

/**
 * Drives Stored and the system file picker, and nothing else: every action first checks which app is in front, so a
 * scenario never taps into another app. Elements are found by their Indonesian texts, as a user finds them.
 */
@Suppress("TooManyFunctions") // One small function per gesture; scenarios read as a list of them.
class StoredUi(
    private val device: UiDevice,
) {
    /** Cold start; every new process starts Locked (REQ-6.4). Never turns the screen off. */
    fun restart() {
        device.executeShellCommand("am force-stop $TARGET_PACKAGE")
        // Clears the task too: a file picker left open by a stopped scenario would come back on top of Stored.
        device.executeShellCommand("am start -W --activity-clear-task -n $TARGET_PACKAGE/.MainActivity")
        check(device.wait(Until.hasObject(By.pkg(TARGET_PACKAGE)), STEP_MILLIS)) { "Stored did not start" }
    }

    /** Waits for the element of Stored that [selector] describes. */
    fun find(
        selector: BySelector,
        timeoutMillis: Long = STEP_MILLIS,
    ): UiObject2 =
        checkNotNull(findOrNull(selector, timeoutMillis)) {
            "Not on screen: $selector (in front: ${device.currentPackageName})"
        }

    fun findOrNull(
        selector: BySelector,
        timeoutMillis: Long,
    ): UiObject2? = device.wait(Until.findObject(By.copy(selector).pkg(TARGET_PACKAGE)), timeoutMillis)

    /** Whether [selector] is on Stored's screen right now. */
    fun isShown(selector: BySelector): Boolean = device.hasObject(By.copy(selector).pkg(TARGET_PACKAGE))

    fun waitGone(
        selector: BySelector,
        timeoutMillis: Long,
    ) {
        val gone = device.wait(Until.gone(By.copy(selector).pkg(TARGET_PACKAGE)), timeoutMillis)
        check(gone) { "Still on screen: $selector" }
    }

    fun tap(selector: BySelector) = act(STORED, { find(selector) }) { it.click() }

    fun longPress(selector: BySelector) = act(STORED, { find(selector) }) { it.longClick() }

    /** Taps the button [text] once it is enabled. The text itself is a child of the button and always "enabled". */
    fun press(text: String) = tap(By.clickable(true).enabled(true).hasDescendant(By.text(text)))

    /** Puts [text] in the field labelled [label]. */
    fun type(
        label: String,
        text: String,
    ) = act(STORED, { fieldAt(find(By.desc(label))) }) { it.text = text }

    /** Compose reports the label and the editable field as two nodes in the same place. */
    private fun fieldAt(label: UiObject2): UiObject2 {
        val place = label.visibleBounds
        val fields = device.findObjects(By.pkg(TARGET_PACKAGE).clazz(EDIT_TEXT))
        return checkNotNull(fields.firstOrNull { it.visibleBounds == place }) { "No text field at $place" }
    }

    /** Two quick taps: the first copies, the second opens "Lihat password" (ADR-12). */
    fun doubleTap(selector: BySelector) =
        act(STORED, { find(selector) }) {
            val at = it.visibleCenter
            device.click(at.x, at.y)
            device.click(at.x, at.y)
        }

    /** Swipes the row holding [selector] to the left, which opens "Edit entri" (REQ-16.1). */
    fun swipeLeft(selector: BySelector) =
        act(STORED, { find(selector) }) {
            val y = it.visibleCenter.y
            // Away from both edges, where the system's back gesture starts.
            val margin = device.displayWidth / EDGE_FRACTION
            device.swipe(device.displayWidth - margin, y, margin, y, SWIPE_STEPS)
        }

    /**
     * Flings the list once; [direction] is where the content goes to, as in [UiObject2.fling]. That function itself
     * waits 5 seconds each time for a scroll event that Compose does not send, hence the swipe at a finger's speed.
     */
    fun flingList(direction: Direction) =
        act(STORED, { find(By.scrollable(true)) }) {
            it.setGestureMarginPercentage(LIST_MARGIN)
            it.swipe(Direction.reverse(direction), 1f, FLING_PIXELS_PER_SECOND)
        }

    /** Types [pin] on Stored's own keypad. */
    fun enterPin(pin: String) = pin.forEach { tap(By.text(it.toString())) }

    /** Chooses [fileName] in the system file picker, going to "Downloads" unless it is already listed. */
    fun pickDownload(fileName: String) {
        check(device.wait(Until.hasObject(By.pkg(PICKER)), STEP_MILLIS)) { "The file picker did not open" }
        if (device.wait(Until.hasObject(By.pkg(PICKER).text(fileName)), SHORT_MILLIS) != true) {
            tapInPicker(By.pkg(PICKER).desc(SHOW_ROOTS))
            tapInPicker(By.pkg(PICKER).text(DOWNLOADS))
        }
        tapInPicker(By.pkg(PICKER).text(fileName))
    }

    /** Saves under [fileName] in "Downloads", in the system's "save as" picker. */
    fun saveToDownloads(fileName: String) {
        check(device.wait(Until.hasObject(By.pkg(PICKER)), STEP_MILLIS)) { "The file picker did not open" }
        tapInPicker(By.pkg(PICKER).desc(SHOW_ROOTS))
        // The folder in the drawer, not the title of the folder that is open behind it.
        tapInPicker(By.pkg(PICKER).res("android:id/title").text(DOWNLOADS))
        act(PICKER, { findInPicker(By.pkg(PICKER).clazz(EDIT_TEXT)) }) { it.text = fileName }
        tapInPicker(By.pkg(PICKER).res("android:id/button1").enabled(true))
    }

    private fun tapInPicker(selector: BySelector) = act(PICKER, { findInPicker(selector) }) { it.click() }

    private fun findInPicker(selector: BySelector): UiObject2 {
        val found = device.wait(Until.findObject(selector), STEP_MILLIS)
        return checkNotNull(found) { "Not in the file picker: $selector" }
    }

    /**
     * Runs [action] on what [find] returns, with [app] in front. A screen that redraws in between makes the element
     * stale before anything was touched, so it is looked up again.
     */
    private fun act(
        app: Pattern,
        find: () -> UiObject2,
        action: (UiObject2) -> Unit,
    ) {
        var attempt = 1
        while (true) {
            val target = find()
            requireInFront(app)
            try {
                return action(target)
            } catch (e: StaleObjectException) {
                if (attempt++ == MAX_ATTEMPTS) throw e
            }
        }
    }

    private fun requireInFront(app: Pattern) {
        val current = device.currentPackageName.orEmpty()
        check(app.matcher(current).matches()) { "Expected $app in front, but it is $current" }
    }

    companion object {
        const val STEP_MILLIS = 15_000L
        const val SHORT_MILLIS = 3_000L
        private const val MAX_ATTEMPTS = 5
        private const val EDGE_FRACTION = 6
        private const val SWIPE_STEPS = 20
        private const val LIST_MARGIN = 0.2f

        private const val FLING_PIXELS_PER_SECOND = 10_000
        private const val EDIT_TEXT = "android.widget.EditText"

        private val STORED = Pattern.compile(Pattern.quote(TARGET_PACKAGE))

        /** DocumentsUI, as Google ships it or as AOSP does. */
        private val PICKER = Pattern.compile("com\\.(google\\.)?android\\.documentsui")

        // DocumentsUI follows the device language: English or Indonesian.
        private val SHOW_ROOTS = Pattern.compile("Show roots|Tampilkan root")
        private val DOWNLOADS = Pattern.compile("Downloads?|Download|Hasil download")
    }
}
