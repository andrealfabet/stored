package io.github.andrealfabet.stored

import android.os.Bundle
import android.view.WindowManager
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.getValue
import androidx.fragment.app.FragmentActivity
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dagger.hilt.android.AndroidEntryPoint
import io.github.andrealfabet.stored.crypto.BackupKdfCalibrator
import io.github.andrealfabet.stored.data.ListPrefs
import io.github.andrealfabet.stored.data.SecurityPrefs
import io.github.andrealfabet.stored.data.VaultStorage
import io.github.andrealfabet.stored.security.AutoLockObserver
import io.github.andrealfabet.stored.security.BiometricGate
import io.github.andrealfabet.stored.security.ClipboardGuard
import io.github.andrealfabet.stored.security.SessionManager
import io.github.andrealfabet.stored.ui.BackupServices
import io.github.andrealfabet.stored.ui.StoredRoot
import io.github.andrealfabet.stored.ui.VaultNavHost
import io.github.andrealfabet.stored.ui.VaultServices
import io.github.andrealfabet.stored.ui.designsystem.StoredTheme
import io.github.andrealfabet.stored.ui.lock.LockFlow
import io.github.andrealfabet.stored.ui.onboarding.OnboardingFlow
import javax.inject.Inject

/**
 * The only Activity. A FragmentActivity because BiometricPrompt needs one (ADR-9). FLAG_SECURE is set
 * before any content exists, so no frame is ever capturable (REQ-7.1).
 */
@AndroidEntryPoint
class MainActivity : FragmentActivity() {
    @Inject lateinit var session: SessionManager

    @Inject lateinit var biometricGate: BiometricGate

    @Inject lateinit var securityPrefs: SecurityPrefs

    @Inject lateinit var clipboard: ClipboardGuard

    @Inject lateinit var listPrefs: ListPrefs

    @Inject lateinit var autoLock: AutoLockObserver

    @Inject lateinit var backupKdf: BackupKdfCalibrator

    @Inject lateinit var storage: VaultStorage

    override fun onCreate(savedInstanceState: Bundle?) {
        window.setFlags(WindowManager.LayoutParams.FLAG_SECURE, WindowManager.LayoutParams.FLAG_SECURE)
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        setContent {
            val state by session.state.collectAsStateWithLifecycle()
            StoredTheme {
                StoredRoot(
                    state = state,
                    onboarding = { onFinished -> OnboardingFlow(session, biometricGate, onFinished) },
                    locked = { LockFlow(session, biometricGate) },
                    unlocked = {
                        VaultNavHost(
                            VaultServices(
                                session,
                                biometricGate,
                                securityPrefs,
                                listPrefs,
                                clipboard,
                                backup =
                                    BackupServices(
                                        { autoLock.allowExternalActivity() },
                                        backupKdf,
                                        storage.snapshots,
                                    ),
                            ),
                        )
                    },
                )
            }
        }
    }

    /** With focus Stored can read the clipboard, so a clip left by a killed process can be checked (task 19.3). */
    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        if (hasFocus) clipboard.onFocus()
    }
}
