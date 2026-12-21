package io.github.andrealfabet.stored.security

import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** Task 19.2: REQ-19.1 to REQ-19.5, REQ-19.8, ADR-14. */
@OptIn(ExperimentalCoroutinesApi::class)
class ClipboardGuardTest {
    /** A clipboard Stored can read only while [focused]; other apps write with [otherAppCopies]. */
    private class FakeClipboard : SystemClipboard {
        var text: CharArray? = null
        var token: String? = null
        var focused = true
        var clears = 0
        val given = mutableListOf<CharArray>()

        override fun writeSecret(
            chars: CharArray,
            token: String,
        ) {
            given += chars
            text = chars.copyOf()
            this.token = token
        }

        override fun readToken(): ClipToken {
            val readable = focused && text != null
            return if (readable) ClipToken.Readable(token) else ClipToken.Unknown
        }

        override fun clear() {
            clears++
            text = null
            token = null
        }

        fun otherAppCopies(value: String) {
            text = value.toCharArray()
            token = null
        }
    }

    private val clipboard = FakeClipboard()
    private var tokens = 0

    private fun TestScope.guard(clearAfter: Long = 30_000) =
        ClipboardGuard(clipboard, backgroundScope, { clearAfter }, { "token-${++tokens}" })

    @Test
    fun copyWritesTheSecretWithAFreshToken() =
        runTest {
            val guard = guard()
            guard.copySecret("k7#Qm2vX".toCharArray())
            assertArrayEquals("k7#Qm2vX".toCharArray(), clipboard.text)
            assertEquals("token-1", clipboard.token)
            guard.copySecret("other".toCharArray())
            assertEquals("token-2", clipboard.token)
        }

    @Test
    fun clearsAfterTheChosenTime() =
        runTest {
            for (seconds in listOf(15L, 30L, 60L)) {
                val guard = guard(seconds * 1_000)
                guard.copySecret("pw".toCharArray())
                advanceTimeBy(seconds * 1_000 - 1)
                runCurrent()
                assertArrayEquals("pw".toCharArray(), clipboard.text)
                advanceTimeBy(2)
                runCurrent()
                assertNull(clipboard.text)
            }
        }

    @Test
    fun aNewCopyRestartsTheTimer() =
        runTest {
            val guard = guard()
            guard.copySecret("first".toCharArray())
            advanceTimeBy(20_000)
            guard.copySecret("second".toCharArray())
            advanceTimeBy(20_000)
            runCurrent()
            // 40 s after the first copy, 20 s after the second: still there.
            assertArrayEquals("second".toCharArray(), clipboard.text)
            advanceTimeBy(10_001)
            runCurrent()
            assertNull(clipboard.text)
            assertEquals(1, clipboard.clears)
        }

    @Test
    fun withFocusAnotherAppsClipIsNotCleared() =
        runTest {
            val guard = guard()
            guard.copySecret("pw".toCharArray())
            clipboard.otherAppCopies("someone's note")
            advanceTimeBy(30_001)
            runCurrent()
            assertArrayEquals("someone's note".toCharArray(), clipboard.text)
            assertEquals(0, clipboard.clears)
        }

    @Test
    fun inTheBackgroundItClearsWithoutChecking() =
        runTest {
            val guard = guard()
            guard.copySecret("pw".toCharArray())
            clipboard.focused = false
            advanceTimeBy(30_001)
            runCurrent()
            assertNull(clipboard.text)
            assertEquals(1, clipboard.clears)
        }

    @Test
    fun lockClearsAtOnce() =
        runTest {
            val guard = guard()
            val session = MutableStateFlow<SessionState>(SessionState.Unlocked)
            guard.clearOnLock(session)
            runCurrent()
            guard.copySecret("pw".toCharArray())
            session.value = SessionState.Locked
            runCurrent()
            assertNull(clipboard.text)
            // The timer is gone too: nothing more happens later.
            advanceTimeBy(60_000)
            runCurrent()
            assertEquals(1, clipboard.clears)
        }

    @Test
    fun lockWithNothingCopiedTouchesNothing() =
        runTest {
            val guard = guard()
            val session = MutableStateFlow<SessionState>(SessionState.Unlocked)
            guard.clearOnLock(session)
            clipboard.otherAppCopies("not ours")
            session.value = SessionState.Locked
            runCurrent()
            assertEquals(0, clipboard.clears)
        }

    @Test
    fun clearingTwiceClearsOnce() =
        runTest {
            val guard = guard()
            guard.copySecret("pw".toCharArray())
            guard.clearIfOurs()
            guard.clearIfOurs()
            advanceTimeBy(60_000)
            runCurrent()
            assertEquals(1, clipboard.clears)
        }
}
