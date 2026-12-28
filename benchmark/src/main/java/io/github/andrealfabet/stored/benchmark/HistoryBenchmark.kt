package io.github.andrealfabet.stored.benchmark

import android.os.Build
import androidx.benchmark.macro.BaselineProfileMode
import androidx.benchmark.macro.CompilationMode
import androidx.benchmark.macro.ExperimentalMetricApi
import androidx.benchmark.macro.TraceSectionMetric
import androidx.benchmark.macro.junit4.MacrobenchmarkRule
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.filters.SdkSuppress
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/**
 * REQ-33.4: section `stored.history`, opening "Riwayat versi" of an entry with 50 versions, which decrypts all 50
 * passwords (spec 3 ADR-20). Target: under 300 ms (REQ-NF.10).
 */
@RunWith(AndroidJUnit4::class)
@SdkSuppress(minSdkVersion = Build.VERSION_CODES.S)
@OptIn(ExperimentalMetricApi::class)
class HistoryBenchmark {
    @get:Rule
    val rule = MacrobenchmarkRule()

    @get:Rule
    val animations = WindowAnimationsOff()

    private val fixture = VaultFixture()
    private val ui = fixture.ui

    @Before
    fun prepareVault() = fixture.prepareLargeVault()

    @Test
    fun openHistoryOfFiftyVersions() {
        var open = false
        rule.measureRepeated(
            packageName = TARGET_PACKAGE,
            metrics = listOf(TraceSectionMetric("stored.history")),
            compilationMode = CompilationMode.Partial(BaselineProfileMode.Require),
            iterations = ITERATIONS,
            setupBlock = {
                if (open) {
                    ui.tap(Screens.BACK)
                    ui.find(Screens.EDIT_TITLE)
                } else {
                    startToList(fixture)
                    ui.openEditForm()
                }
                open = true
            },
        ) {
            ui.tap(Screens.HISTORY_ROW)
            ui.find(Screens.NEWEST_VERSION)
        }
    }
}
