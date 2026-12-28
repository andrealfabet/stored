package io.github.andrealfabet.stored.di

import android.content.Context
import android.os.PowerManager
import android.os.SystemClock
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import io.github.andrealfabet.stored.crypto.AndroidKeystoreKeys
import io.github.andrealfabet.stored.crypto.BackupKdfCalibrator
import io.github.andrealfabet.stored.crypto.KeyHierarchy
import io.github.andrealfabet.stored.crypto.KeystoreKeys
import io.github.andrealfabet.stored.data.DataStoreListPrefs
import io.github.andrealfabet.stored.data.DataStoreSecurityPrefs
import io.github.andrealfabet.stored.data.KeyBlobStore
import io.github.andrealfabet.stored.data.ListPrefs
import io.github.andrealfabet.stored.data.RoomVaultDatabaseFile
import io.github.andrealfabet.stored.data.SecurityPrefs
import io.github.andrealfabet.stored.data.VaultStorage
import io.github.andrealfabet.stored.data.backup.SnapshotStore
import io.github.andrealfabet.stored.security.AndroidBiometricGate
import io.github.andrealfabet.stored.security.AndroidMonotonicClock
import io.github.andrealfabet.stored.security.AndroidPerfTrace
import io.github.andrealfabet.stored.security.AndroidSystemClipboard
import io.github.andrealfabet.stored.security.AttemptLimiter
import io.github.andrealfabet.stored.security.AutoLockObserver
import io.github.andrealfabet.stored.security.BiometricGate
import io.github.andrealfabet.stored.security.ClipboardGuard
import io.github.andrealfabet.stored.security.PrefsPendingClipStore
import io.github.andrealfabet.stored.security.SessionManager
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import javax.inject.Qualifier
import javax.inject.Singleton

/** Process-wide scope for work that must outlive any screen, such as [SessionManager.start]. */
@Qualifier
@Retention(AnnotationRetention.BINARY)
annotation class ApplicationScope

/** The vault object graph (design.md section 2). Every security object is a process singleton. */
@Module
@InstallIn(SingletonComponent::class)
@Suppress("TooManyFunctions") // One provider per singleton of the security object graph.
object VaultModule {
    @Provides
    @Singleton
    @ApplicationScope
    fun applicationScope(): CoroutineScope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    @Provides
    @Singleton
    fun keystoreKeys(
        @ApplicationContext context: Context,
    ): KeystoreKeys = AndroidKeystoreKeys(context)

    @Provides
    @Singleton
    fun keyHierarchy(keystore: KeystoreKeys) = KeyHierarchy(keystore)

    /** DataStore allows one instance per file per process, hence the singleton. */
    @Provides
    @Singleton
    fun securityPrefs(
        @ApplicationContext context: Context,
    ): SecurityPrefs = DataStoreSecurityPrefs.forContext(context)

    @Provides
    @Singleton
    fun listPrefs(
        @ApplicationContext context: Context,
    ): ListPrefs = DataStoreListPrefs.forContext(context)

    @Provides
    @Singleton
    fun vaultStorage(
        @ApplicationContext context: Context,
        keystore: KeystoreKeys,
        prefs: SecurityPrefs,
        listPrefs: ListPrefs,
    ) = VaultStorage(
        KeyBlobStore.forContext(context),
        RoomVaultDatabaseFile(context),
        keystore,
        prefs,
        listPrefs,
        SnapshotStore.forContext(context),
    )

    @Provides
    @Singleton
    fun attemptLimiter(
        @ApplicationContext context: Context,
        prefs: SecurityPrefs,
    ) = AttemptLimiter(prefs, AndroidMonotonicClock(context))

    @Provides
    @Singleton
    fun sessionManager(
        hierarchy: KeyHierarchy,
        storage: VaultStorage,
        limiter: AttemptLimiter,
        @ApplicationScope scope: CoroutineScope,
    ) = SessionManager(hierarchy, storage, limiter, trace = AndroidPerfTrace(), background = scope)

    /** One per process, so the Argon2id sample of a backup is taken once per session (spec 4 ADR-25). */
    @Provides
    @Singleton
    fun backupKdfCalibrator() = BackupKdfCalibrator()

    @Provides
    @Singleton
    fun autoLockObserver(
        @ApplicationContext context: Context,
        session: SessionManager,
        prefs: SecurityPrefs,
        @ApplicationScope scope: CoroutineScope,
    ): AutoLockObserver {
        val power = context.getSystemService(PowerManager::class.java)
        return AutoLockObserver(session::lock, prefs, scope, SystemClock::elapsedRealtime, power::isInteractive)
    }

    @Provides
    @Singleton
    fun clipboardGuard(
        @ApplicationContext context: Context,
        prefs: SecurityPrefs,
        @ApplicationScope scope: CoroutineScope,
    ) = ClipboardGuard(
        clipboard = AndroidSystemClipboard(context),
        scope = scope,
        clearAfterMillis = { prefs.current().clipboardClear.millis },
        pending = PrefsPendingClipStore(prefs),
    )

    @Provides
    @Singleton
    fun biometricGate(
        @ApplicationContext context: Context,
    ): BiometricGate = AndroidBiometricGate(context)
}
