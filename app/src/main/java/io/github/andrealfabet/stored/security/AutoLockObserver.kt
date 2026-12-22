package io.github.andrealfabet.stored.security

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import androidx.core.content.ContextCompat
import androidx.lifecycle.DefaultLifecycleObserver
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.ProcessLifecycleOwner
import io.github.andrealfabet.stored.data.AutoLockTimeout
import io.github.andrealfabet.stored.data.SecurityPrefs
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

/**
 * Automatic locking (REQ-6.2, REQ-6.3, ADR-6).
 *
 * - Leaving the foreground with "Langsung" locks at once.
 * - Otherwise a timer locks once the app has been in the background for longer than the chosen timeout, and
 *   coming back checks the elapsed monotonic time again, in case the timer was held back by Doze.
 * - Screen off locks at once while the app is in the foreground, through ACTION_SCREEN_OFF. Android 14+ and
 *   vendor power managers hold back or drop that broadcast for cached apps, so leaving the foreground while
 *   the screen is off or turning off ([isInteractive] false) also locks at once, whatever the timeout. Screen
 *   off while already in the background is covered by the timeout only (ADR-6, STR-16).
 *
 * The timeout is read from [SecurityPrefs] continuously, so a change in Settings applies at once (REQ-9.4).
 *
 * [allowExternalActivity] (spec 4 ADR-29): just before Stored opens the system file picker, the next trip to the
 * background, if it starts within a few seconds, gets [EXTERNAL_ACTIVITY_MILLIS] instead of the timeout, even with
 * "Langsung". Screen off still locks at once. The allowance is used once and dropped on return.
 */
class AutoLockObserver(
    private val lock: () -> Unit,
    prefs: SecurityPrefs,
    private val scope: CoroutineScope,
    private val elapsedRealtime: () -> Long,
    private val isInteractive: () -> Boolean = { true },
) : DefaultLifecycleObserver {
    private val timeout =
        prefs.settings.map { it.autoLockTimeout }.stateIn(scope, SharingStarted.Eagerly, AutoLockTimeout.DEFAULT)

    private var backgroundSince: Long? = null
    private var backgroundLimit = 0L
    private var timer: Job? = null
    private var allowedAt: Long? = null
    private var allowance = 0L

    private val screenOffReceiver =
        object : BroadcastReceiver() {
            override fun onReceive(
                context: Context,
                intent: Intent,
            ) {
                if (intent.action == Intent.ACTION_SCREEN_OFF) onScreenOff()
            }
        }

    /** Hooks into the process lifecycle and the screen-off broadcast for the life of the process. */
    fun install(context: Context) {
        ProcessLifecycleOwner.get().lifecycle.addObserver(this)
        ContextCompat.registerReceiver(
            context.applicationContext,
            screenOffReceiver,
            IntentFilter(Intent.ACTION_SCREEN_OFF),
            ContextCompat.RECEIVER_NOT_EXPORTED,
        )
    }

    override fun onStop(owner: LifecycleOwner) = onBackground()

    override fun onStart(owner: LifecycleOwner) = onForeground()

    /** The system file picker is about to open (REQ-31.2). */
    fun allowExternalActivity(maxMillis: Long = EXTERNAL_ACTIVITY_MILLIS) {
        allowedAt = elapsedRealtime()
        allowance = maxMillis
    }

    fun onBackground() {
        val limit = takeAllowance() ?: timeout.value.millis
        if (limit == 0L || !isInteractive()) {
            timer?.cancel()
            timer = null
            backgroundSince = null
            lock()
            return
        }
        backgroundSince = elapsedRealtime()
        backgroundLimit = limit
        timer?.cancel()
        timer =
            scope.launch {
                delay(limit)
                lock()
            }
    }

    fun onForeground() {
        allowedAt = null
        timer?.cancel()
        timer = null
        val since = backgroundSince ?: return
        backgroundSince = null
        if (elapsedRealtime() - since > backgroundLimit) lock()
    }

    /** The allowance, if one was given just now; it is used up either way. */
    private fun takeAllowance(): Long? {
        val at = allowedAt ?: return null
        allowedAt = null
        return allowance.takeIf { elapsedRealtime() - at <= ALLOWANCE_WINDOW_MILLIS }
    }

    fun onScreenOff() = lock()

    companion object {
        /** How long the vault stays open behind the system file picker (REQ-31.2). */
        const val EXTERNAL_ACTIVITY_MILLIS = 120_000L

        /** An allowance not followed by going to the background this soon is dropped. */
        const val ALLOWANCE_WINDOW_MILLIS = 10_000L
    }
}
