package io.github.andrealfabet.stored.benchmark

import android.os.Build
import androidx.benchmark.macro.junit4.BaselineProfileRule
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.filters.SdkSuppress
import androidx.test.uiautomator.By
import androidx.test.uiautomator.Direction
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/**
 * Records the Baseline Profile and the Startup Profile (REQ-32.1, spec 5 ADR-34) over the fake sample vault of
 * [VaultFixture] (REQ-32.4). Run it with `./gradlew :app:generateBaselineProfile`; the output under
 * `app/src/release/generated/baselineProfiles/` is committed as it is, never edited by hand (REQ-32.3).
 */
@RunWith(AndroidJUnit4::class)
@SdkSuppress(minSdkVersion = Build.VERSION_CODES.TIRAMISU)
class BaselineProfileGenerator {
    @get:Rule
    val rule = BaselineProfileRule()

    @get:Rule
    val animations = WindowAnimationsOff()

    @get:Rule
    val upright = UprightScreen()

    private val fixture = VaultFixture()
    private val ui = fixture.ui

    /** Without a vault the first screen would be onboarding, not the lock screen. */
    @Before
    fun prepareVault() = fixture.prepareLargeVault()

    /** Cold start to the lock screen; also decides which classes come first in the dex files. */
    @Test
    fun startup() =
        rule.collect(packageName = TARGET_PACKAGE, includeInStartupProfile = true) {
            startToLockScreen(ui)
        }

    /** Unlock, scroll, copy, "Lihat password", "Edit entri" and "Riwayat versi". */
    @Test
    fun mainJourney() =
        rule.collect(packageName = TARGET_PACKAGE) {
            startToLockScreen(ui)
            fixture.unlock()
            scrollDownAndBack()
            copyAndReveal()
            editAndHistory()
        }

    private fun scrollDownAndBack() {
        repeat(FLINGS) { ui.flingList(Direction.DOWN) }
        // The list may still be about to leave the top, where the first entry would count as already back.
        ui.waitGone(Screens.ENTRY, StoredUi.STEP_MILLIS)
        ui.flingTo(Screens.ENTRY, Direction.UP)
        ui.waitStill(Screens.ENTRY)
    }

    private fun copyAndReveal() {
        ui.tap(Screens.ENTRY)
        ui.find(Screens.COPIED)
        // Past the double-tap window, so the next two taps are a double tap of their own.
        ui.waitGone(Screens.COPIED, StoredUi.STEP_MILLIS)
        ui.doubleTap(Screens.ENTRY)
        ui.press("Tutup")
        ui.waitGone(By.text("Tutup"), StoredUi.STEP_MILLIS)
    }

    private fun editAndHistory() {
        ui.openEditForm()
        ui.tap(Screens.HISTORY_ROW)
        ui.find(Screens.NEWEST_VERSION)
        ui.tap(Screens.BACK)
        ui.find(Screens.EDIT_TITLE)
        ui.tap(Screens.BACK)
        ui.find(Screens.ENTRY)
    }

    private companion object {
        const val FLINGS = 3
    }
}
