package io.github.andrealfabet.stored

import android.app.Application
import dagger.hilt.android.HiltAndroidApp
import io.github.andrealfabet.stored.di.ApplicationScope
import io.github.andrealfabet.stored.security.AutoLockObserver
import io.github.andrealfabet.stored.security.ClipboardGuard
import io.github.andrealfabet.stored.security.SessionManager
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch
import javax.inject.Inject

@HiltAndroidApp
class StoredApp : Application() {
    @Inject lateinit var session: SessionManager

    @Inject lateinit var autoLock: AutoLockObserver

    @Inject lateinit var clipboard: ClipboardGuard

    @Inject
    @ApplicationScope
    lateinit var scope: CoroutineScope

    override fun onCreate() {
        // sqlcipher-android needs its native library before any database call (ADR-4).
        System.loadLibrary("sqlcipher")
        super.onCreate()
        // The session starts Locked (REQ-6.4); start() then picks Locked or onboarding and cleans an
        // interrupted setup (REQ-1.8).
        scope.launch { session.start() }
        autoLock.install(this)
        // Stored's clip goes as soon as the vault locks (REQ-19.8).
        clipboard.clearOnLock(session.state)
    }
}
