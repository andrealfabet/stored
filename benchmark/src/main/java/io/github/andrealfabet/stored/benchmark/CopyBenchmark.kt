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

/** REQ-33.4: section `stored.copy`, one tap on a row to a filled clipboard. Target: under 100 ms (REQ-NF.7). */
@RunWith(AndroidJUnit4::class)
@SdkSuppress(minSdkVersion = Build.VERSION_CODES.S)
@OptIn(ExperimentalMetricApi::class)
class CopyBenchmark {
    @get:Rule
    val rule = MacrobenchmarkRule()

    @get:Rule
    val animations = WindowAnimationsOff()

    private val fixture = VaultFixture()
    private val ui = fixture.ui

    @Before
    fun prepareVault() = fixture.prepareLargeVault()

    @Test
    fun tapToCopy() {
        var open = false
        rule.measureRepeated(
            packageName = TARGET_PACKAGE,
            metrics = listOf(TraceSectionMetric("stored.copy")),
            compilationMode = CompilationMode.Partial(BaselineProfileMode.Require),
            iterations = ITERATIONS,
            setupBlock = {
                if (!open) startToList(fixture)
                open = true
                // Past the double-tap window of the tap before, which would open "Lihat password".
                ui.waitGone(Screens.COPIED, StoredUi.STEP_MILLIS)
            },
        ) {
            ui.tap(Screens.ENTRY)
            ui.find(Screens.COPIED)
        }
    }
}
