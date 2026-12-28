package io.github.andrealfabet.stored.benchmark

import android.os.Build
import androidx.benchmark.macro.MacrobenchmarkScope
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

    private val fixture = VaultFixture()
    private val ui = fixture.ui

    /** Without a vault the first screen would be onboarding, not the lock screen. */
    @Before
    fun prepareVault() = fixture.prepareLargeVault()

    /** Cold start to the lock screen; also decides which classes come first in the dex files. */
    @Test
    fun startup() =
        rule.collect(packageName = TARGET_PACKAGE, includeInStartupProfile = true) {
            startToLockScreen()
        }

    /** Unlock, scroll, copy, "Lihat password", "Edit entri" and "Riwayat versi". */
    @Test
    fun mainJourney() =
        rule.collect(packageName = TARGET_PACKAGE) {
            startToLockScreen()
            fixture.unlock()
            scrollDownAndBack()
            copyAndReveal()
            editAndHistory()
        }

    private fun MacrobenchmarkScope.startToLockScreen() {
        pressHome()
        startActivityAndWait()
        ui.find(By.text("Stored terkunci"))
    }

    private fun scrollDownAndBack() {
        repeat(FLINGS) { ui.flingList(Direction.DOWN) }
        var left = MAX_FLINGS_BACK
        while (ui.findOrNull(ENTRY, SETTLE_MILLIS) == null && left-- > 0) ui.flingList(Direction.UP)
        ui.find(ENTRY)
    }

    private fun copyAndReveal() {
        ui.tap(ENTRY)
        ui.find(COPIED)
        // Past the double-tap window, so the next two taps are a double tap of their own.
        ui.waitGone(COPIED, StoredUi.STEP_MILLIS)
        ui.doubleTap(ENTRY)
        ui.press("Tutup")
        ui.waitGone(By.text("Tutup"), StoredUi.STEP_MILLIS)
    }

    private fun editAndHistory() {
        ui.swipeLeft(ENTRY)
        ui.find(By.text("Edit entri"))
        ui.tap(By.desc(HISTORY))
        ui.find(By.descStartsWith("Versi ${VaultFixture.HISTORY_VERSIONS}"))
        ui.tap(BACK)
        ui.find(By.text("Edit entri"))
        ui.tap(BACK)
        ui.find(ENTRY)
    }

    private companion object {
        val ENTRY = By.text(VaultFixture.HISTORY_TITLE)
        val COPIED = By.text("Disalin")
        val BACK = By.desc("Kembali")
        const val HISTORY = "Riwayat versi"
        const val FLINGS = 3
        const val MAX_FLINGS_BACK = 15
        const val SETTLE_MILLIS = 1_000L
    }
}
