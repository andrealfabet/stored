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
 * REQ-33.2: PIN unlock of the sample vault, from a cold start each time. Targets: the KDF takes 300 to 500 ms
 * (REQ-5.5) and the rest under 300 ms (REQ-NF.2).
 */
@RunWith(AndroidJUnit4::class)
@SdkSuppress(minSdkVersion = Build.VERSION_CODES.S)
@OptIn(ExperimentalMetricApi::class)
class UnlockBenchmark {
    @get:Rule
    val rule = MacrobenchmarkRule()

    @get:Rule
    val animations = WindowAnimationsOff()

    private val fixture = VaultFixture()
    private val ui = fixture.ui

    @Before
    fun prepareVault() = fixture.prepareLargeVault()

    @Test
    fun unlockWithPin() =
        rule.measureRepeated(
            packageName = TARGET_PACKAGE,
            metrics =
                listOf(
                    TraceSectionMetric(UnlockToFrameMetric.PIN_KDF),
                    TraceSectionMetric(UnlockToFrameMetric.OPEN),
                    UnlockToFrameMetric(),
                ),
            compilationMode = CompilationMode.Partial(BaselineProfileMode.Require),
            iterations = ITERATIONS,
            setupBlock = { startToLockScreen(ui) },
        ) {
            fixture.unlock()
        }
}
