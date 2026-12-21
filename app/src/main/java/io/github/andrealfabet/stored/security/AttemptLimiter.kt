package io.github.andrealfabet.stored.security

import android.content.Context
import android.os.SystemClock
import android.provider.Settings
import io.github.andrealfabet.stored.data.SecurityPrefs
import io.github.andrealfabet.stored.data.SecuritySettings
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/** Monotonic time plus the boot it belongs to (ADR-3). Injected so tests can move time and reboot. */
interface MonotonicClock {
    /** Milliseconds since boot, never affected by changing the wall clock (REQ-3.8). */
    fun elapsedRealtime(): Long

    fun bootCount(): Int
}

class AndroidMonotonicClock(
    private val context: Context,
) : MonotonicClock {
    override fun elapsedRealtime() = SystemClock.elapsedRealtime()

    override fun bootCount() = Settings.Global.getInt(context.contentResolver, Settings.Global.BOOT_COUNT, 0)
}

/** Whether a PIN attempt may run now. */
sealed interface AttemptStatus {
    data object Ready : AttemptStatus

    /** [failedAttempts] is the wrong-PIN count that started it, for "PIN salah 5 kali" (ui-04). */
    data class Cooldown(
        val remainingMillis: Long,
        val failedAttempts: Int,
    ) : AttemptStatus
}

/** What a wrong PIN leads to (design.md section 4, "Buka kunci dengan PIN"). */
sealed interface FailureOutcome {
    /** No cooldown yet; [attemptsLeftBeforeCooldown] more wrong PINs start one. */
    data class WrongPin(
        val attemptsLeftBeforeCooldown: Int,
    ) : FailureOutcome

    data class Cooldown(
        val remainingMillis: Long,
        val failedAttempts: Int,
    ) : FailureOutcome

    /** The wipe option is on and this was failure number [WIPE_AT]; the caller wipes the vault (REQ-9.6). */
    data object WipeRequired : FailureOutcome
}

/**
 * Counts wrong PINs and enforces the cooldown (REQ-3.4 to REQ-3.9, REQ-9.6, ADR-3).
 *
 * - The count is persisted in [SecurityPrefs], so closing the app or killing the process does not reset it.
 * - From failure [COOLDOWN_FROM] on, each failure starts a cooldown of 30 s, doubled per further failure.
 * - The end of a cooldown is stored as an elapsedRealtime value with the boot count. Changing the wall
 *   clock does nothing; after a reboot the cooldown for the current count starts again in full.
 * - Only PIN failures reach this class. A failed fingerprint is never recorded (REQ-3.11); a successful
 *   unlock by either path calls [reset].
 */
class AttemptLimiter(
    private val prefs: SecurityPrefs,
    private val clock: MonotonicClock,
) {
    private val mutex = Mutex()

    suspend fun status(): AttemptStatus =
        mutex.withLock {
            remaining(prefs.update(::rebased))
        }

    /**
     * Records one wrong PIN. Call only after [status] returned [AttemptStatus.Ready]; during a cooldown
     * the attempt is rejected and not counted.
     */
    suspend fun recordFailure(): FailureOutcome =
        mutex.withLock {
            var outcome: FailureOutcome = FailureOutcome.WrongPin(0)
            prefs.update { stored ->
                val current = rebased(stored)
                val cooling = remaining(current)
                if (cooling is AttemptStatus.Cooldown) {
                    outcome = FailureOutcome.Cooldown(cooling.remainingMillis, cooling.failedAttempts)
                    return@update current
                }
                val failed = current.failedAttempts + 1
                when {
                    current.wipeAfterTenEnabled && failed >= WIPE_AT -> {
                        outcome = FailureOutcome.WipeRequired
                        current.copy(failedAttempts = failed, lockoutUntilElapsed = 0)
                    }

                    failed >= COOLDOWN_FROM -> {
                        val duration = cooldownFor(failed)
                        outcome = FailureOutcome.Cooldown(duration, failed)
                        current.copy(
                            failedAttempts = failed,
                            lockoutUntilElapsed = clock.elapsedRealtime() + duration,
                            lockoutBootCount = clock.bootCount(),
                        )
                    }

                    else -> {
                        outcome = FailureOutcome.WrongPin(COOLDOWN_FROM - failed)
                        current.copy(failedAttempts = failed)
                    }
                }
            }
            outcome
        }

    /** A successful unlock (PIN or fingerprint) clears the count and any cooldown (REQ-3.9). */
    suspend fun reset() {
        mutex.withLock {
            prefs.update { it.copy(failedAttempts = 0, lockoutUntilElapsed = 0, lockoutBootCount = 0) }
        }
    }

    /** After a reboot elapsedRealtime restarts near 0, so the stored end means nothing: restart the cooldown. */
    private fun rebased(s: SecuritySettings): SecuritySettings {
        val boot = clock.bootCount()
        return if (s.lockoutUntilElapsed == 0L || boot == s.lockoutBootCount) {
            s
        } else {
            val restarted = clock.elapsedRealtime() + cooldownFor(s.failedAttempts)
            s.copy(lockoutUntilElapsed = restarted, lockoutBootCount = boot)
        }
    }

    private fun remaining(s: SecuritySettings): AttemptStatus {
        val left = s.lockoutUntilElapsed - clock.elapsedRealtime()
        return if (s.lockoutUntilElapsed != 0L && left > 0) {
            AttemptStatus.Cooldown(left, s.failedAttempts)
        } else {
            AttemptStatus.Ready
        }
    }

    companion object {
        const val COOLDOWN_FROM = 3
        const val WIPE_AT = 10
        const val BASE_COOLDOWN_MILLIS = 30_000L

        /** Upper bound on the doubling, so the shift never overflows (about 17 years). */
        private const val MAX_DOUBLINGS = 34

        /** 30 s at failure 3, then 60, 120, ... (REQ-3.6). */
        fun cooldownFor(failedAttempts: Int): Long {
            if (failedAttempts < COOLDOWN_FROM) return 0
            val doublings = (failedAttempts - COOLDOWN_FROM).coerceAtMost(MAX_DOUBLINGS)
            return BASE_COOLDOWN_MILLIS shl doublings
        }
    }
}
