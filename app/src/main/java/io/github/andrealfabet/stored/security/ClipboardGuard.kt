package io.github.andrealfabet.stored.security

import io.github.andrealfabet.stored.domain.SecretClipboard
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.launch
import java.security.SecureRandom
import java.util.Base64

/** What Stored can see of the system clipboard. */
sealed interface ClipToken {
    /** Stored cannot read the clipboard now (no focus, API 29+), or it is empty. */
    data object Unknown : ClipToken

    /** The clip is readable; [token] is Stored's marker in it, or null for a clip some other app wrote. */
    data class Readable(
        val token: String?,
    ) : ClipToken
}

/** The system clipboard, behind an interface so [ClipboardGuard] runs in JVM tests. */
interface SystemClipboard {
    /** Writes [chars] as a clip marked sensitive (REQ-19.1) and carrying [token]. Does not keep [chars]. */
    fun writeSecret(
        chars: CharArray,
        token: String,
    )

    /** Reads only the clip's description, never its text. */
    fun readToken(): ClipToken

    fun clear()
}

/**
 * Copies secrets to the clipboard and clears them again (spec 2 ADR-14, REQ-19).
 *
 * Every copy carries a fresh random token in its description. After [clearAfterMillis] (15, 30 or 60 seconds;
 * task 19.3 reads it from the settings), or as soon as the vault locks (REQ-19.8), the clip is cleared:
 * - when Stored can read the clipboard, only if the token is still Stored's (REQ-19.3);
 * - when it cannot (another app has focus, API 29+), unconditionally, as ADR-14 decided.
 * A new copy restarts the timer for the new clip (REQ-19.4). Nothing is shown: no toast (REQ-19.5, REQ-19.7).
 *
 * Process-wide, so the timer outlives the vault screens that started it.
 */
class ClipboardGuard(
    private val clipboard: SystemClipboard,
    private val scope: CoroutineScope,
    private val clearAfterMillis: suspend () -> Long = { DEFAULT_CLEAR_AFTER_MILLIS },
    private val newToken: () -> String = ::randomToken,
) : SecretClipboard {
    private val guard = Any()
    private var ownToken: String? = null
    private var timer: Job? = null

    override fun copySecret(chars: CharArray) {
        val token = newToken()
        synchronized(guard) {
            clipboard.writeSecret(chars, token)
            ownToken = token
            timer?.cancel()
            timer =
                scope.launch {
                    delay(clearAfterMillis())
                    clearIfOurs()
                }
        }
    }

    /** Clears Stored's clip now, following the rules above. Does nothing if Stored has no clip out. */
    fun clearIfOurs() {
        synchronized(guard) {
            val token = ownToken ?: return
            val seen = clipboard.readToken()
            if (seen == ClipToken.Unknown || seen == ClipToken.Readable(token)) clipboard.clear()
            ownToken = null
            timer?.cancel()
            timer = null
        }
    }

    /** Clears Stored's clip whenever the session becomes Locked (REQ-19.8). Call once per process. */
    fun clearOnLock(session: StateFlow<SessionState>) {
        scope.launch {
            session
                .filter { it == SessionState.Locked }
                .collect { clearIfOurs() }
        }
    }

    companion object {
        const val DEFAULT_CLEAR_AFTER_MILLIS = 30_000L
        private const val TOKEN_BYTES = 16
        private val random = SecureRandom()

        private fun randomToken(): String {
            val bytes = ByteArray(TOKEN_BYTES).also(random::nextBytes)
            return Base64.getUrlEncoder().withoutPadding().encodeToString(bytes)
        }
    }
}
