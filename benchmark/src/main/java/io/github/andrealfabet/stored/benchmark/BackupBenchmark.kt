package io.github.andrealfabet.stored.benchmark

import androidx.benchmark.macro.BaselineProfileMode
import androidx.benchmark.macro.CompilationMode
import androidx.benchmark.macro.ExperimentalMetricApi
import androidx.benchmark.macro.TraceSectionMetric
import androidx.benchmark.macro.junit4.MacrobenchmarkRule
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.After
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/**
 * REQ-33.5: backup, opening a backup and importing it, with 1,001 entries and 5,050 versions. Target: each under 3
 * seconds outside Argon2id (REQ-NF.12), which `summarizeBenchmarks` works out as the outer section minus the Argon2id
 * sections inside it.
 */
@RunWith(AndroidJUnit4::class)
@OptIn(ExperimentalMetricApi::class)
class BackupBenchmark {
    @get:Rule
    val rule = MacrobenchmarkRule()

    @get:Rule
    val animations = WindowAnimationsOff()

    @get:Rule
    val upright = UprightScreen()

    private val fixture = VaultFixture()

    @Before
    fun prepareVault() = fixture.prepareLargeVault()

    @After
    fun removeSample() = fixture.removeSample()

    /** Every iteration is a new process, so each one includes the calibration (ADR-25). */
    @Test
    fun exportVault() =
        measure(
            "stored.backup.export",
            "stored.backup.export.calibrate",
            "stored.backup.export.argon2",
            setup = { fixture.fillBackupForm() },
        ) {
            fixture.saveBackup()
        }

    /**
     * The sample vault is replaced by itself: the heaviest case, as the current vault is saved as a snapshot first, and
     * every iteration leaves the vault as it found it.
     */
    @Test
    fun openAndImportBackup() {
        fixture.pushSample()
        measure(
            "stored.backup.open",
            "stored.backup.open.argon2",
            "stored.backup.import",
            setup = { fixture.pickSample() },
        ) {
            fixture.openAndImport()
        }
    }

    private fun measure(
        vararg sections: String,
        setup: () -> Unit,
        block: () -> Unit,
    ) = rule.measureRepeated(
        packageName = TARGET_PACKAGE,
        metrics = sections.map { TraceSectionMetric(it) },
        compilationMode = CompilationMode.Partial(BaselineProfileMode.Require),
        iterations = ITERATIONS,
        setupBlock = {
            startToList(fixture)
            setup()
        },
    ) {
        block()
    }
}
