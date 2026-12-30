package io.github.andrealfabet.stored.crypto

import org.junit.Assert.assertEquals
import org.junit.Test

/** Task 28.3: Argon2id costs for a backup file (REQ-27.3, ADR-25). */
class BackupKdfCalibratorTest {
    private val runs = mutableListOf<Argon2Params>()

    /** A clock where the timed derivation takes [millis]. */
    private fun calibrator(millis: Long): BackupKdfCalibrator {
        var now = 0L
        return BackupKdfCalibrator(clock = { now }, runKdf = {
            runs += it
            now += millis * 1_000_000L
        })
    }

    @Test
    fun samplesTheMinimumCostsOnce() {
        val c = calibrator(250)
        val first = c.calibrate()
        val second = c.calibrate()
        assertEquals(listOf(Argon2Params(64 * 1024, 3, 1)), runs)
        assertEquals(first, second)
    }

    @Test
    fun scalesIterationsToAboutOneSecond() {
        // 3 iterations took 250 ms, so 12 take about 1 s.
        assertEquals(Argon2Params(64 * 1024, 12, 1), calibrator(250).calibrate())
        assertEquals(6, calibrator(500).calibrate().iterations)
        assertEquals(4, calibrator(800).calibrate().iterations)
    }

    @Test
    fun neverBelowTheMinimum() {
        assertEquals(3, calibrator(1_000).calibrate().iterations)
        assertEquals(3, calibrator(5_000).calibrate().iterations)
    }

    @Test
    fun neverAboveWhatAFileMayCarry() {
        assertEquals(32, calibrator(10).calibrate().iterations)
        assertEquals(32, calibrator(0).calibrate().iterations)
    }
}
