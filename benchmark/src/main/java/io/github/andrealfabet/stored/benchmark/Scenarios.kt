package io.github.andrealfabet.stored.benchmark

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
    maxFlings: Int = 60,
) {
    var left = maxFlings
    while (!isShown(end) && left-- > 0) flingList(direction)
    find(end)
}
