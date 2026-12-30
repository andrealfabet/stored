package io.github.andrealfabet.stored.data

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStoreFile
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import java.io.File

private const val SECONDS_30_MILLIS = 30_000L
private const val MINUTE_MILLIS = 60_000L
private const val MINUTES_5_MILLIS = 300_000L

/** "Kunci otomatis" choices (REQ-6.2, REQ-9.4). [IMMEDIATE] locks as soon as the app leaves the foreground. */
enum class AutoLockTimeout(
    val millis: Long,
) {
    IMMEDIATE(0),
    SECONDS_30(SECONDS_30_MILLIS),
    MINUTE_1(MINUTE_MILLIS),
    MINUTES_5(MINUTES_5_MILLIS),
    ;

    companion object {
        val DEFAULT = SECONDS_30
    }
}

private const val SECONDS_15_MILLIS = 15_000L

/** "Hapus clipboard" choices (REQ-19.2, REQ-19.6). */
enum class ClipboardClear(
    val millis: Long,
) {
    SECONDS_15(SECONDS_15_MILLIS),
    SECONDS_30(SECONDS_30_MILLIS),
    SECONDS_60(MINUTE_MILLIS),
    ;

    companion object {
        val DEFAULT = SECONDS_30
    }
}

/**
 * Non-secret security values (design.md section 5). Nothing here helps to open the vault: no PIN, no key,
 * no vault metadata. The defaults are the ones REQ-6.2, REQ-9.4 and REQ-9.5 name.
 */
data class SecuritySettings(
    val failedAttempts: Int = 0,
    /** `SystemClock.elapsedRealtime()` at which the cooldown ends; 0 when there is none (ADR-3). */
    val lockoutUntilElapsed: Long = 0,
    /** `Settings.Global.BOOT_COUNT` when [lockoutUntilElapsed] was written. */
    val lockoutBootCount: Int = 0,
    val autoLockTimeout: AutoLockTimeout = AutoLockTimeout.DEFAULT,
    val wipeAfterTenEnabled: Boolean = false,
    val biometricEnabled: Boolean = false,
    val clipboardClear: ClipboardClear = ClipboardClear.DEFAULT,
    /**
     * Stored's clip still waiting to be cleared (task 19.3): its random token and the wall-clock time it is due.
     * Lets a new process clear a clip the previous one left behind. The token is not a secret.
     */
    val pendingClipToken: String? = null,
    val pendingClipDeadline: Long = 0,
)

/** Storage for [SecuritySettings]. Abstracted so the attempt and session logic runs in JVM tests. */
interface SecurityPrefs {
    val settings: Flow<SecuritySettings>

    suspend fun current(): SecuritySettings = settings.first()

    /** Applies [transform] atomically and returns the stored result. */
    suspend fun update(transform: (SecuritySettings) -> SecuritySettings): SecuritySettings

    /** Back to the defaults; part of a vault wipe and of cleaning up an unfinished setup. */
    suspend fun clear()
}

/** [SecurityPrefs] on Preferences DataStore, file `security_prefs`. */
class DataStoreSecurityPrefs(
    private val store: DataStore<Preferences>,
) : SecurityPrefs {
    override val settings: Flow<SecuritySettings> = store.data.map(::fromPreferences)

    override suspend fun update(transform: (SecuritySettings) -> SecuritySettings): SecuritySettings {
        var result = SecuritySettings()
        store.edit { prefs ->
            result = transform(fromPreferences(prefs))
            prefs[FAILED_ATTEMPTS] = result.failedAttempts
            prefs[LOCKOUT_UNTIL] = result.lockoutUntilElapsed
            prefs[LOCKOUT_BOOT] = result.lockoutBootCount
            prefs[AUTO_LOCK] = result.autoLockTimeout.name
            prefs[WIPE_AFTER_TEN] = result.wipeAfterTenEnabled
            prefs[BIOMETRIC] = result.biometricEnabled
            prefs[CLIPBOARD_CLEAR] = result.clipboardClear.name
            val token = result.pendingClipToken
            if (token == null) prefs.remove(PENDING_CLIP_TOKEN) else prefs[PENDING_CLIP_TOKEN] = token
            prefs[PENDING_CLIP_DEADLINE] = result.pendingClipDeadline
        }
        return result
    }

    override suspend fun clear() {
        store.edit { it.clear() }
    }

    private fun fromPreferences(prefs: Preferences): SecuritySettings {
        val defaults = SecuritySettings()
        return SecuritySettings(
            failedAttempts = prefs[FAILED_ATTEMPTS] ?: defaults.failedAttempts,
            lockoutUntilElapsed = prefs[LOCKOUT_UNTIL] ?: defaults.lockoutUntilElapsed,
            lockoutBootCount = prefs[LOCKOUT_BOOT] ?: defaults.lockoutBootCount,
            autoLockTimeout =
                prefs[AUTO_LOCK]?.let { name -> AutoLockTimeout.entries.firstOrNull { it.name == name } }
                    ?: defaults.autoLockTimeout,
            wipeAfterTenEnabled = prefs[WIPE_AFTER_TEN] ?: defaults.wipeAfterTenEnabled,
            biometricEnabled = prefs[BIOMETRIC] ?: defaults.biometricEnabled,
            clipboardClear =
                prefs[CLIPBOARD_CLEAR]?.let { name -> ClipboardClear.entries.firstOrNull { it.name == name } }
                    ?: defaults.clipboardClear,
            pendingClipToken = prefs[PENDING_CLIP_TOKEN],
            pendingClipDeadline = prefs[PENDING_CLIP_DEADLINE] ?: defaults.pendingClipDeadline,
        )
    }

    companion object {
        const val NAME = "security_prefs"

        private val FAILED_ATTEMPTS = intPreferencesKey("failedAttempts")
        private val LOCKOUT_UNTIL = longPreferencesKey("lockoutUntilElapsed")
        private val LOCKOUT_BOOT = intPreferencesKey("lockoutBootCount")
        private val AUTO_LOCK = stringPreferencesKey("autoLockTimeout")
        private val WIPE_AFTER_TEN = booleanPreferencesKey("wipeAfterTenEnabled")
        private val BIOMETRIC = booleanPreferencesKey("biometricEnabled")
        private val CLIPBOARD_CLEAR = stringPreferencesKey("clipboardClear")
        private val PENDING_CLIP_TOKEN = stringPreferencesKey("pendingClipToken")
        private val PENDING_CLIP_DEADLINE = longPreferencesKey("pendingClipDeadline")

        /** Exactly one instance per file may exist in a process; the app container owns it. */
        fun create(
            file: File,
            scope: CoroutineScope = CoroutineScope(Dispatchers.IO + SupervisorJob()),
        ) = DataStoreSecurityPrefs(PreferenceDataStoreFactory.create(scope = scope, produceFile = { file }))

        fun forContext(context: Context) = create(context.preferencesDataStoreFile(NAME))
    }
}
