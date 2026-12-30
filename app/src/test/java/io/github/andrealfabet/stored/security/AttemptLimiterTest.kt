package io.github.andrealfabet.stored.security

import io.github.andrealfabet.stored.data.InMemorySecurityPrefs
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Test

class AttemptLimiterTest {
    private val prefs = InMemorySecurityPrefs()
    private val clock = FakeMonotonicClock()
    private val limiter = AttemptLimiter(prefs, clock)

    private suspend fun failAndWaitOut(times: Int) {
        repeat(times) {
            val status = limiter.status()
            if (status is AttemptStatus.Cooldown) clock.advance(status.remainingMillis)
            limiter.recordFailure()
        }
    }

    @Test
    fun firstTwoFailuresOnlyCount() =
        runBlocking {
            assertEquals(FailureOutcome.WrongPin(2), limiter.recordFailure())
            assertEquals(FailureOutcome.WrongPin(1), limiter.recordFailure())
            assertEquals(AttemptStatus.Ready, limiter.status())
            assertEquals(2, prefs.current().failedAttempts)
        }

    @Test
    fun thirdFailureStartsThirtySecondCooldown() =
        runBlocking {
            failAndWaitOut(2)
            assertEquals(FailureOutcome.Cooldown(30_000, 3), limiter.recordFailure())
            assertEquals(AttemptStatus.Cooldown(30_000, 3), limiter.status())
            clock.advance(29_999)
            assertEquals(AttemptStatus.Cooldown(1, 3), limiter.status())
            clock.advance(1)
            assertEquals(AttemptStatus.Ready, limiter.status())
        }

    @Test
    fun cooldownDoublesForEachFurtherFailure() =
        runBlocking {
            failAndWaitOut(3)
            val expected = listOf(60_000L to 4, 120_000L to 5, 240_000L to 6, 480_000L to 7)
            for ((millis, failed) in expected) {
                clock.advance((limiter.status() as AttemptStatus.Cooldown).remainingMillis)
                assertEquals(FailureOutcome.Cooldown(millis, failed), limiter.recordFailure())
            }
        }

    @Test
    fun failureDuringCooldownIsRejectedAndNotCounted() =
        runBlocking {
            failAndWaitOut(3)
            clock.advance(10_000)
            assertEquals(FailureOutcome.Cooldown(20_000, 3), limiter.recordFailure())
            assertEquals(3, prefs.current().failedAttempts)
        }

    @Test
    fun countSurvivesProcessRestart() =
        runBlocking {
            failAndWaitOut(3)
            // A new limiter on the same stored values is what a killed and restarted process sees (REQ-3.5).
            val restarted = AttemptLimiter(prefs, clock)
            assertEquals(AttemptStatus.Cooldown(30_000, 3), restarted.status())
        }

    @Test
    fun rebootRestartsTheFullCooldown() =
        runBlocking {
            failAndWaitOut(4) // cooldown of 60 s running
            clock.advance(50_000)
            assertEquals(AttemptStatus.Cooldown(10_000, 4), limiter.status())
            clock.reboot()
            assertEquals(AttemptStatus.Cooldown(60_000, 4), limiter.status())
            assertEquals(clock.boot, prefs.current().lockoutBootCount)
            clock.advance(60_000)
            assertEquals(AttemptStatus.Ready, limiter.status())
        }

    @Test
    fun resetClearsCountAndCooldown() =
        runBlocking {
            failAndWaitOut(4)
            limiter.reset()
            assertEquals(AttemptStatus.Ready, limiter.status())
            assertEquals(0, prefs.current().failedAttempts)
            assertEquals(FailureOutcome.WrongPin(2), limiter.recordFailure())
        }

    @Test
    fun tenthFailureRequiresWipeWhenOptionIsOn() =
        runBlocking {
            prefs.update { it.copy(wipeAfterTenEnabled = true) }
            failAndWaitOut(9)
            // Cooldowns still apply before the tenth attempt (REQ-9.6).
            assertEquals(AttemptStatus.Cooldown(AttemptLimiter.cooldownFor(9), 9), limiter.status())
            clock.advance(AttemptLimiter.cooldownFor(9))
            assertEquals(FailureOutcome.WipeRequired, limiter.recordFailure())
        }

    @Test
    fun tenthFailureOnlyCoolsDownWhenOptionIsOff() =
        runBlocking {
            failAndWaitOut(9)
            clock.advance(AttemptLimiter.cooldownFor(9))
            assertEquals(FailureOutcome.Cooldown(AttemptLimiter.cooldownFor(10), 10), limiter.recordFailure())
        }

    @Test
    fun cooldownScheduleAndOverflowGuard() {
        assertEquals(0L, AttemptLimiter.cooldownFor(2))
        assertEquals(30_000L, AttemptLimiter.cooldownFor(3))
        assertEquals(60_000L, AttemptLimiter.cooldownFor(4))
        assertEquals(AttemptLimiter.cooldownFor(37), AttemptLimiter.cooldownFor(1_000))
        check(AttemptLimiter.cooldownFor(1_000) > 0)
    }
}
