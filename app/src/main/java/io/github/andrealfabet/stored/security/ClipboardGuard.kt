package io.github.andrealfabet.stored.security

import io.github.andrealfabet.stored.domain.SecretClipboard
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.channels.Channel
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

/** Stored's clip still due to be cleared: its token and the wall-clock time it is due. */
data class PendingClip(
    val token: String,
    val deadline: Long,
)

/** Where [PendingClip] survives the process (task 19.3); SecurityPrefs in the app. */
interface PendingClipStore {
    suspend fun read(): PendingClip?

    suspend fun write(pending: PendingClip?)
}

/**
 * Copies secrets to the clipboard and clears them again (spec 2 ADR-14, REQ-19).
 *
 * Every copy carries a fresh random token in its description. After [clearAfterMillis] (the "Hapus clipboard"
 * setting: 15, 30 or 60 seconds), or as soon as the vault locks (REQ-19.8), the clip is cleared:
 * - when Stored can read the clipboard, only if the token is still Stored's (REQ-19.3);
 * - when it cannot (another app has focus, API 29+), unconditionally, as ADR-14 decided.
 * A new copy restarts the timer for the new clip (REQ-19.4). Nothing is shown: no toast (REQ-19.5, REQ-19.7).
 *
 * The timer lives in this process. So that a killed process does not leave the clip behind for good, the token
 * and due time are kept in [pending]; the first time Stored has focus in a new process ([onFocus]) it clears that
 * clip if it is due and still Stored's, or waits out the rest of its time (task 19.3). Writes to [pending] go
 * through one queue, so they land in the order they were made.
 */
class ClipboardGuard(
    private val clipboard: SystemClipboard,
    private val scope: CoroutineScope,
    private val clearAfterMillis: suspend () -> Long = { DEFAULT_CLEAR_AFTER_MILLIS },
    private val pending: PendingClipStore? = null,
    private val wallClock: () -> Long = System::currentTimeMillis,
    private val newToken: () -> String = ::randomToken,
) : SecretClipboard {
    private val guard = Any()
    private var ownToken: String? = null
    private var timer: Job? = null
    private var recovered = false

    private sealed interface Command {
        data class Copied(
            val token: String,
            val at: Long,
        ) : Command

        data object Cleared : Command

        data object Recover : Command
    }

    private val commands = Channel<Command>(Channel.UNLIMITED)

    init {
        scope.launch { for (command in commands) handle(command) }
    }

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
            commands.trySend(Command.Copied(token, wallClock()))
        }
    }

    /** Clears Stored's clip now, following the rules above. Does nothing if Stored has no clip out. */
    fun clearIfOurs() {
        synchronized(guard) {
            val token = ownToken ?: return
            clearIfStillOurs(token)
            ownToken = null
            timer?.cancel()
            timer = null
            commands.trySend(Command.Cleared)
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

    /** Stored's window got focus. The first call in a process deals with a clip a previous process left. */
    fun onFocus() {
        synchronized(guard) {
            if (recovered) return
            recovered = true
            commands.trySend(Command.Recover)
        }
    }

    private suspend fun handle(command: Command) {
        val store = pending ?: return
        when (command) {
            is Command.Copied -> store.write(PendingClip(command.token, command.at + clearAfterMillis()))
            Command.Cleared -> store.write(null)
            Command.Recover -> recover(store)
        }
    }

    private suspend fun recover(store: PendingClipStore) {
        val left = store.read() ?: return
        val remaining = left.deadline - wallClock()
        val done =
            synchronized(guard) {
                when {
                    // A copy made in this process already replaced the old clip and its record.
                    ownToken != null -> {
                        false
                    }

                    remaining > 0 -> {
                        ownToken = left.token
                        timer =
                            scope.launch {
                                delay(remaining)
                                clearIfOurs()
                            }
                        false
                    }

                    else -> {
                        // With focus the clipboard is readable, so only Stored's own clip is cleared.
                        if (clipboard.readToken() == ClipToken.Readable(left.token)) clipboard.clear()
                        true
                    }
                }
            }
        if (done) store.write(null)
    }

    private fun clearIfStillOurs(token: String) {
        val seen = clipboard.readToken()
        if (seen == ClipToken.Unknown || seen == ClipToken.Readable(token)) clipboard.clear()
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
