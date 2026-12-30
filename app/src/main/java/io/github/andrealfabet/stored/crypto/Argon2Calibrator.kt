package io.github.andrealfabet.stored.crypto

import java.security.SecureRandom

/** Monotonic nanosecond clock, injectable so calibration can be tested with a fake. */
fun interface NanoClock {
    fun nanoTime(): Long

    companion object {
        val SYSTEM = NanoClock(System::nanoTime)
    }
}

/**
 * Picks Argon2id parameters for this device at setup and on PIN change (design.md ADR-1, REQ-5.5).
 *
 * Memory is 64 MiB with p = 1. `t` starts at 2 and rises until one derivation (median of 3 runs) takes
 * 300-500 ms, capped at t = 10. When t = 2 already takes over 500 ms, memory drops to 32 MiB and the
 * same search runs again; 32 MiB with t = 2 is the floor and is accepted however slow it is.
 */
class Argon2Calibrator(
    private val clock: NanoClock = NanoClock.SYSTEM,
    private val runKdf: (Argon2Params) -> Unit = defaultRunner(),
) {
    fun calibrate(): Argon2Params = search(MEMORY_KIB) ?: search(FALLBACK_MEMORY_KIB) ?: floor()

    /** Returns null when even t = MIN_T is too slow at [memoryKiB]. */
    private fun search(memoryKiB: Int): Argon2Params? {
        var params = Argon2Params(memoryKiB, MIN_T, PARALLELISM)
        var millis = medianMillis(params)
        if (millis > MAX_MILLIS) return null
        while (millis < MIN_MILLIS && params.iterations < MAX_T) {
            val next = params.copy(iterations = params.iterations + 1)
            millis = medianMillis(next)
            // One step jumped past the window: keep the last value that stayed under it.
            if (millis > MAX_MILLIS) break
            params = next
        }
        return params
    }

    private fun floor() = Argon2Params(FALLBACK_MEMORY_KIB, MIN_T, PARALLELISM)

    private fun medianMillis(params: Argon2Params): Long {
        val samples =
            LongArray(SAMPLES) {
                val start = clock.nanoTime()
                runKdf(params)
                (clock.nanoTime() - start) / NANOS_PER_MILLI
            }
        samples.sort()
        return samples[SAMPLES / 2]
    }

    companion object {
        const val MEMORY_KIB = 64 * 1024
        const val FALLBACK_MEMORY_KIB = 32 * 1024
        const val PARALLELISM = 1
        const val MIN_T = 2
        const val MAX_T = 10
        const val MIN_MILLIS = 300L
        const val MAX_MILLIS = 500L
        private const val SAMPLES = 3
        private const val NANOS_PER_MILLI = 1_000_000L

        /** Real derivation on a throwaway password and random salt; the output is discarded and wiped. */
        private fun defaultRunner(): (Argon2Params) -> Unit {
            val kdf = Argon2idKdf()
            val random = SecureRandom()
            return { params ->
                val password = ByteArray(Argon2idKdf.KEY_BYTES).also(random::nextBytes)
                val salt = ByteArray(Argon2idKdf.SALT_BYTES).also(random::nextBytes)
                kdf.derive(password, salt, params).fill(0)
            }
        }
    }
}
