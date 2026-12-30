package io.github.andrealfabet.stored.crypto

import java.security.SecureRandom
import kotlin.math.roundToLong

/**
 * Picks Argon2id costs for a backup file (security.md: at least m = 64 MiB, t = 3, p = 1, about 1 second; spec 4
 * ADR-25). One derivation at m = 64 MiB, t = 3 is timed and t is scaled linearly to the target, between 3 and 32.
 * The result is kept for the life of this object, so only the first backup of a session pays for the sample.
 */
class BackupKdfCalibrator(
    private val clock: NanoClock = NanoClock.SYSTEM,
    private val runKdf: (Argon2Params) -> Unit = defaultRunner(),
) {
    @Volatile
    private var cached: Argon2Params? = null

    fun calibrate(): Argon2Params =
        cached ?: synchronized(this) {
            cached ?: measure().also { cached = it }
        }

    private fun measure(): Argon2Params {
        val sample = Argon2Params(MEMORY_KIB, MIN_T, PARALLELISM)
        val start = clock.nanoTime()
        runKdf(sample)
        val millis = (clock.nanoTime() - start) / NANOS_PER_MILLI
        val scaled = if (millis <= 0) MAX_T.toLong() else (MIN_T * TARGET_MILLIS.toDouble() / millis).roundToLong()
        return sample.copy(iterations = scaled.coerceIn(MIN_T.toLong(), MAX_T.toLong()).toInt())
    }

    companion object {
        const val MEMORY_KIB = 64 * 1024
        const val PARALLELISM = 1
        const val MIN_T = 3

        /** Same as the largest t a file may carry (REQ-NF.13). */
        const val MAX_T = 32
        const val TARGET_MILLIS = 1_000L
        private const val NANOS_PER_MILLI = 1_000_000L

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
