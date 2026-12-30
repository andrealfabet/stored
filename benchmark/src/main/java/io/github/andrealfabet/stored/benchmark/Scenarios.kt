package io.github.andrealfabet.stored.benchmark

import android.os.SystemClock
import androidx.benchmark.macro.MacrobenchmarkScope
import androidx.test.uiautomator.By
import androidx.test.uiautomator.BySelector
import androidx.test.uiautomator.Direction

/** Cold start to the lock screen, which every new process shows first (REQ-6.4). */
internal fun MacrobenchmarkScope.startToLockScreen(ui: StoredUi) {
    killProcess()
    pressHome()
    startActivityAndWait()
    ui.find(By.text("Stored terkunci"))
}

/** Cold start, then the PIN: the list of the sample vault is on screen. */
internal fun MacrobenchmarkScope.startToList(fixture: VaultFixture) {
    startToLockScreen(fixture.ui)
    fixture.unlock()
}

/** From the list to "Edit entri" of the entry with 50 versions. */
internal fun StoredUi.openEditForm() {
    swipeLeft(Screens.ENTRY)
    find(Screens.EDIT_TITLE)
}

/** Flings the list until [end] shows, at most [maxFlings] times. */
internal fun StoredUi.flingTo(
    end: BySelector,
    direction: Direction,
    maxFlings: Int = 200,
) {
    var left = maxFlings
    while (!isShown(end) && left-- > 0) flingList(direction)
    find(end)
}

/** Waits until [selector] stops moving: a tap on a list that still glides only stops it. */
internal fun StoredUi.waitStill(selector: BySelector) {
    var before = find(selector).visibleBounds
    repeat(MAX_CHECKS) {
        SystemClock.sleep(CHECK_MILLIS)
        val now = find(selector).visibleBounds
        if (now == before) return
        before = now
    }
    error("Still moving: $selector")
}

private const val MAX_CHECKS = 50
private const val CHECK_MILLIS = 200L
