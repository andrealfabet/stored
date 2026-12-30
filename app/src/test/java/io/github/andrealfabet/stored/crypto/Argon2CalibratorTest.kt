package io.github.andrealfabet.stored.crypto

import org.junit.Assert.assertEquals
import org.junit.Test

class Argon2CalibratorTest {
    /**
     * Fake device: a derivation costs [msPerIterationAt64MiB] per iteration at 64 MiB and half that at
     * 32 MiB. [noise] is added to successive runs in turn, so the median is what counts.
     */
    private class FakeDevice(
        private val msPerIterationAt64MiB: Long,
        private val noise: List<Long> = listOf(0),
    ) {
        var now = 0L
        val runs = mutableListOf<Argon2Params>()
        val clock = NanoClock { now }

        fun run(params: Argon2Params) {
            val perIteration = msPerIterationAt64MiB * params.memoryKiB / Argon2Calibrator.MEMORY_KIB
            val ms = perIteration * params.iterations + noise[runs.size % noise.size]
            runs += params
            now += ms * 1_000_000
        }

        fun calibrate() = Argon2Calibrator(clock, ::run).calibrate()
    }

    @Test
    fun fastDeviceRaisesIterationsUntilWindow() {
        // 55 ms per iteration: t = 5 is 275 ms, t = 6 is 330 ms.
        assertEquals(Argon2Params(64 * 1024, 6, 1), FakeDevice(55).calibrate())
    }

    @Test
    fun mediumDeviceStopsAtFirstValueInWindow() {
        // 120 ms per iteration: t = 2 is 240 ms, t = 3 is 360 ms.
        assertEquals(Argon2Params(64 * 1024, 3, 1), FakeDevice(120).calibrate())
    }

    @Test
    fun deviceAlreadyInWindowKeepsTwoIterations() {
        assertEquals(Argon2Params(64 * 1024, 2, 1), FakeDevice(200).calibrate())
    }

    @Test
    fun slowDeviceFallsBackTo32MiB() {
        // 64 MiB, t = 2 is 600 ms; 32 MiB, t = 2 is 300 ms.
        assertEquals(Argon2Params(32 * 1024, 2, 1), FakeDevice(300).calibrate())
    }

    @Test
    fun slowDeviceCanStillRaiseIterationsAt32MiB() {
        // 64 MiB, t = 2 is 520 ms; 32 MiB: t = 2 is 260 ms, t = 3 is 390 ms.
        assertEquals(Argon2Params(32 * 1024, 3, 1), FakeDevice(260).calibrate())
    }

    @Test
    fun verySlowDeviceAcceptsFloor() {
        // 32 MiB, t = 2 still takes 1000 ms.
        assertEquals(Argon2Params(32 * 1024, 2, 1), FakeDevice(1000).calibrate())
    }

    @Test
    fun veryFastDeviceIsCappedAtTenIterations() {
        val device = FakeDevice(10)
        assertEquals(Argon2Params(64 * 1024, 10, 1), device.calibrate())
        assertEquals(10, device.runs.maxOf { it.iterations })
    }

    @Test
    fun usesMedianOfThreeRuns() {
        // 150 ms per iteration, so t = 2 is 300 ms; one 2-second outlier per group must not push it to 32 MiB.
        assertEquals(Argon2Params(64 * 1024, 2, 1), FakeDevice(150, listOf(0, 2000, 10)).calibrate())
    }

    @Test
    fun overshootKeepsLastValueUnderWindow() {
        // t = 2 is 200 ms; the t = 3 group carries a 400 ms spike (two of three runs), median 700 ms.
        val device = FakeDevice(100, listOf(0, 0, 0, 400, 400, 0))
        assertEquals(Argon2Params(64 * 1024, 2, 1), device.calibrate())
    }

    @Test
    fun measuresEachCandidateThreeTimes() {
        val device = FakeDevice(120)
        device.calibrate()
        assertEquals(6, device.runs.size)
    }
}
