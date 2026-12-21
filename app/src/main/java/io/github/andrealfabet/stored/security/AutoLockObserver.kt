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
    private var timer: Job? = null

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

    fun onBackground() {
        val limit = timeout.value.millis
        if (limit == 0L || !isInteractive()) {
            timer?.cancel()
            timer = null
            backgroundSince = null
            lock()
            return
        }
        backgroundSince = elapsedRealtime()
        timer?.cancel()
        timer =
            scope.launch {
                delay(limit)
                lock()
            }
    }

    fun onForeground() {
        timer?.cancel()
        timer = null
        val since = backgroundSince ?: return
        backgroundSince = null
        if (elapsedRealtime() - since > timeout.value.millis) lock()
    }

    fun onScreenOff() = lock()
}
