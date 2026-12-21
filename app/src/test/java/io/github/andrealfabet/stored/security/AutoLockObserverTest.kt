package io.github.andrealfabet.stored.security

import io.github.andrealfabet.stored.data.AutoLockTimeout
import io.github.andrealfabet.stored.data.InMemorySecurityPrefs
import io.github.andrealfabet.stored.data.SecuritySettings
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class AutoLockObserverTest {
    private var locks = 0
    private var screenOn = true

    private fun TestScope.observer(
        timeout: AutoLockTimeout,
        prefs: InMemorySecurityPrefs = InMemorySecurityPrefs(SecuritySettings(autoLockTimeout = timeout)),
        clock: () -> Long = { testScheduler.currentTime },
    ) = AutoLockObserver({ locks++ }, prefs, backgroundScope, clock, isInteractive = { screenOn }).also { runCurrent() }

    @Test
    fun immediateLocksOnBackground() =
        runTest {
            observer(AutoLockTimeout.IMMEDIATE).onBackground()
            assertEquals(1, locks)
        }

    @Test
    fun returningWithinTimeoutKeepsSessionOpen() =
        runTest {
            val o = observer(AutoLockTimeout.SECONDS_30)
            o.onBackground()
            advanceTimeBy(29_000)
            o.onForeground()
            advanceTimeBy(60_000)
            assertEquals(0, locks)
        }

    @Test
    fun timerLocksWhileStillInBackground() =
        runTest {
            val o = observer(AutoLockTimeout.MINUTE_1)
            o.onBackground()
            advanceTimeBy(59_999)
            assertEquals(0, locks)
            advanceTimeBy(2)
            assertEquals(1, locks)
        }

    @Test
    fun returningAfterTimeoutLocksEvenIfTimerWasHeldBack() =
        runTest {
            // The monotonic clock moved 6 minutes while the coroutine timer did not run (Doze).
            var now = 0L
            val o = observer(AutoLockTimeout.MINUTES_5, clock = { now })
            o.onBackground()
            now = 360_000
            o.onForeground()
            assertEquals(1, locks)
        }

    @Test
    fun eachTimeoutBoundary() =
        runTest {
            for (timeout in listOf(AutoLockTimeout.SECONDS_30, AutoLockTimeout.MINUTE_1, AutoLockTimeout.MINUTES_5)) {
                var now = 0L
                locks = 0
                val o = observer(timeout, clock = { now })
                o.onBackground()
                now = timeout.millis
                o.onForeground()
                assertEquals("exactly the limit is not longer than it: $timeout", 0, locks)
                o.onBackground()
                now += timeout.millis + 1
                o.onForeground()
                assertEquals("past the limit: $timeout", 1, locks)
            }
        }

    @Test
    fun screenOffLocksAtOnce() =
        runTest {
            observer(AutoLockTimeout.MINUTES_5).onScreenOff()
            assertEquals(1, locks)
        }

    @Test
    fun changedTimeoutAppliesAtOnce() =
        runTest {
            val prefs = InMemorySecurityPrefs()
            val o = observer(AutoLockTimeout.SECONDS_30, prefs)
            prefs.update { it.copy(autoLockTimeout = AutoLockTimeout.IMMEDIATE) }
            runCurrent()
            o.onBackground()
            assertEquals(1, locks)
        }

    // STR-16: leaving the foreground with the screen off locks at once (REQ-6.3, ADR-6).

    @Test
    fun backgroundWithScreenOffLocksAtOnceWhateverTheTimeout() =
        runTest {
            for (timeout in listOf(AutoLockTimeout.SECONDS_30, AutoLockTimeout.MINUTES_5)) {
                locks = 0
                screenOn = false
                observer(timeout).onBackground()
                assertEquals("timeout $timeout", 1, locks)
                advanceTimeBy(timeout.millis + 1)
                assertEquals("no second lock from a timer, timeout $timeout", 1, locks)
            }
        }

    @Test
    fun backgroundWithScreenOnStillWaitsForTheTimeout() =
        runTest {
            screenOn = true
            val o = observer(AutoLockTimeout.SECONDS_30)
            o.onBackground()
            advanceTimeBy(29_000)
            assertEquals(0, locks)
            advanceTimeBy(1_001)
            assertEquals(1, locks)
        }

    @Test
    fun comingBackAfterAScreenOffLockDoesNotLockAgain() =
        runTest {
            screenOn = false
            val o = observer(AutoLockTimeout.SECONDS_30)
            o.onBackground()
            screenOn = true
            advanceTimeBy(120_000)
            o.onForeground()
            assertEquals(1, locks)
        }
}
