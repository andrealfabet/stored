package io.github.andrealfabet.stored.data

import io.github.andrealfabet.stored.crypto.AuthenticationFailedException
import io.github.andrealfabet.stored.crypto.constantTimeEquals

/** How a version's password compares with the version before it (spec 3 ADR-20). */
enum class PasswordState {
    /** Same as the last readable version before it, or the first readable version. */
    Same,

    /** Differs from the last readable version before it: "Password diubah". */
    Changed,

    /** Failed authentication: "Password tidak bisa dibaca". */
    Unreadable,
}

/**
 * Compares the passwords of [versions], given oldest first, each with the last readable one before it
 * (ADR-20). [open] decrypts one version and returns a fresh array, or throws [AuthenticationFailedException].
 *
 * At most two passwords are held at once: the previous one is zero-filled as soon as the next has been compared,
 * and the last one in `finally`. Only the outcome leaves this function, keyed by version number. Any other
 * exception (the vault locked meanwhile) is passed on after the wipe.
 */
internal fun <T> comparePasswords(
    versions: List<T>,
    versionNo: (T) -> Int,
    open: (T) -> CharArray,
): Map<Int, PasswordState> {
    val states = LinkedHashMap<Int, PasswordState>()
    var previous: CharArray? = null
    try {
        for (version in versions) {
            val current = openOrNull(version, open)
            if (current == null) {
                states[versionNo(version)] = PasswordState.Unreadable
                continue
            }
            val last = previous
            states[versionNo(version)] =
                if (last == null || constantTimeEquals(last, current)) PasswordState.Same else PasswordState.Changed
            last?.fill('\u0000')
            previous = current
        }
    } finally {
        previous?.fill('\u0000')
    }
    return states
}

@Suppress("SwallowedException") // A tampered value is an outcome for the UI, never logged (REQ-8.5).
private fun <T> openOrNull(
    version: T,
    open: (T) -> CharArray,
): CharArray? =
    try {
        open(version)
    } catch (e: AuthenticationFailedException) {
        null
    }
