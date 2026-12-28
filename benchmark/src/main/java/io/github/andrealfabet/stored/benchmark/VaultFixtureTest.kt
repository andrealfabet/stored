package io.github.andrealfabet.stored.benchmark

import android.os.Build
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.filters.SdkSuppress
import androidx.test.uiautomator.By
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/** Task 33.2: the setup every benchmark relies on ends with the whole sample vault in the list (REQ-33.8). */
@RunWith(AndroidJUnit4::class)
@SdkSuppress(minSdkVersion = Build.VERSION_CODES.S)
class VaultFixtureTest {
    @get:Rule
    val animations = WindowAnimationsOff()

    @Test
    fun listHoldsEverySampleEntry() {
        val fixture = VaultFixture()
        fixture.prepareLargeVault()
        // Select mode counts the rows of the list itself.
        fixture.ui.longPress(By.text(VaultFixture.HISTORY_TITLE))
        fixture.ui.tap(By.text("Pilih semua"))
        fixture.ui.find(By.text("${VaultFixture.ENTRIES} dipilih"))
        fixture.ui.tap(By.desc("Batal pilih"))
    }
}
