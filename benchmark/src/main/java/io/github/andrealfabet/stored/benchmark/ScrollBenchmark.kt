package io.github.andrealfabet.stored.benchmark

import android.os.Build
import androidx.benchmark.macro.BaselineProfileMode
import androidx.benchmark.macro.CompilationMode
import androidx.benchmark.macro.FrameTimingMetric
import androidx.benchmark.macro.junit4.MacrobenchmarkRule
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.filters.SdkSuppress
import androidx.test.uiautomator.Direction
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/**
 * REQ-33.3: frame times while the list of 1,001 entries goes from top to bottom and back. Targets: p95 of
 * `frameOverrunMs` at most 0 and p99 of `frameDurationCpuMs` under 16 ms (REQ-NF.6, spec 5 ADR-36).
 */
@RunWith(AndroidJUnit4::class)
@SdkSuppress(minSdkVersion = Build.VERSION_CODES.S)
class ScrollBenchmark {
    @get:Rule
    val rule = MacrobenchmarkRule()

    @get:Rule
    val animations = WindowAnimationsOff()

    private val fixture = VaultFixture()
    private val ui = fixture.ui

    @Before
    fun prepareVault() = fixture.prepareLargeVault()

    @Test
    fun scrollWholeListAndBack() {
        var open = false
        rule.measureRepeated(
            packageName = TARGET_PACKAGE,
            metrics = listOf(FrameTimingMetric()),
            compilationMode = CompilationMode.Partial(BaselineProfileMode.Require),
            iterations = ITERATIONS,
            setupBlock = {
                if (!open) startToList(fixture)
                open = true
            },
        ) {
            ui.flingTo(Screens.LAST_ENTRY, Direction.DOWN)
            ui.flingTo(Screens.ENTRY, Direction.UP)
        }
    }
}
