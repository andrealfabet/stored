package io.github.andrealfabet.stored.data

import io.github.andrealfabet.stored.crypto.AuthenticationFailedException
import io.github.andrealfabet.stored.data.PasswordState.Changed
import io.github.andrealfabet.stored.data.PasswordState.Same
import io.github.andrealfabet.stored.data.PasswordState.Unreadable
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

/** Task 24.2: comparing each version's password with the last readable one before it (ADR-20, REQ-23.6, REQ-23.7). */
class PasswordChangesTest {
    /** Version number to password; null = fails authentication. */
    private class V(
        val no: Int,
        val password: String?,
    )

    private val opened = mutableListOf<CharArray>()

    private fun compare(vararg versions: V): Map<Int, PasswordState> =
        comparePasswords(versions.toList(), { it.no }) { v ->
            val password = v.password ?: throw AuthenticationFailedException()
            password.toCharArray().also { opened += it }
        }

    private fun allWiped() = opened.all { chars -> chars.all { it == '\u0000' } }

    @Test
    fun firstVersionIsSameAndChangesAreFound() {
        val states = compare(V(1, "one"), V(2, "one"), V(3, "two"))
        assertEquals(mapOf(1 to Same, 2 to Same, 3 to Changed), states)
        assertTrue(allWiped())
    }

    @Test
    fun changedBackToAnOldValueIsStillAChange() {
        val states = compare(V(1, "one"), V(2, "two"), V(3, "one"))
        assertEquals(mapOf(1 to Same, 2 to Changed, 3 to Changed), states)
    }

    @Test
    fun unreadableVersionIsSkippedForTheNextComparison() {
        // v2 cannot be read; v3 is compared with v1, the last readable one.
        assertEquals(mapOf(1 to Same, 2 to Unreadable, 3 to Same), compare(V(1, "one"), V(2, null), V(3, "one")))
        assertEquals(mapOf(1 to Same, 2 to Unreadable, 3 to Changed), compare(V(1, "one"), V(2, null), V(3, "two")))
        assertTrue(allWiped())
    }

    @Test
    fun noReadableVersionBeforeMeansSame() {
        assertEquals(mapOf(1 to Unreadable, 2 to Same), compare(V(1, null), V(2, "two")))
    }

    @Test
    fun atMostTwoPasswordsAreHeldAtOnce() {
        var alive = 0
        var maxAlive = 0
        val versions = (1..6).map { V(it, "p$it") }
        comparePasswords(versions, { it.no }) { v ->
            // Every array handed out before is either the previous one or already wiped.
            alive = opened.count { chars -> chars.any { it != '\u0000' } } + 1
            maxAlive = maxOf(maxAlive, alive)
            v.password!!.toCharArray().also { opened += it }
        }
        assertEquals(2, maxAlive)
        assertTrue(allWiped())
    }

    @Test
    fun otherFailuresArePassedOnAfterTheWipe() {
        assertThrows(VaultLockedException::class.java) {
            comparePasswords(listOf(V(1, "one"), V(2, "two")), { it.no }) { v ->
                if (v.no == 2) throw VaultLockedException()
                v.password!!.toCharArray().also { opened += it }
            }
        }
        assertTrue(allWiped())
    }

    @Test
    fun emptyHistoryGivesNothing() {
        assertEquals(emptyMap<Int, PasswordState>(), compare())
    }
}
