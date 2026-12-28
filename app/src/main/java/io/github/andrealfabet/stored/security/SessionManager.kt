package io.github.andrealfabet.stored.security

import androidx.annotation.VisibleForTesting
import io.github.andrealfabet.stored.crypto.Hkdf
import io.github.andrealfabet.stored.crypto.KeyHierarchy
import io.github.andrealfabet.stored.crypto.VaultKeys
import io.github.andrealfabet.stored.crypto.WrongPinException
import io.github.andrealfabet.stored.data.KeyBlob
import io.github.andrealfabet.stored.data.KeyBlobRead
import io.github.andrealfabet.stored.data.OpenVaultDatabase
import io.github.andrealfabet.stored.data.PinBlob
import io.github.andrealfabet.stored.data.StoredDatabase
import io.github.andrealfabet.stored.data.VaultStorage
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.security.GeneralSecurityException
import javax.crypto.Cipher

/** What the root of the UI shows (design.md section 7). */
sealed interface SessionState {
    /** No finished vault on this device: onboarding (REQ-1.1). */
    data object NoVault : SessionState

    data object Locked : SessionState

    data object Unlocked : SessionState
}

sealed interface UnlockResult {
    data object Success : UnlockResult

    data class WrongPin(
        val attemptsLeftBeforeCooldown: Int,
    ) : UnlockResult

    data class Cooldown(
        val remainingMillis: Long,
        val failedAttempts: Int,
    ) : UnlockResult

    /** Failure number ten with the wipe option on: the vault is gone, the state is [SessionState.NoVault]. */
    data object Wiped : UnlockResult

    /** The path cannot open at all: damaged keys.json, missing Keystore key, failed fingerprint cipher. */
    data object Unavailable : UnlockResult
}

/** Where the Argon2id and AES work runs, and where file work runs. Tests pass Unconfined. */
class SessionDispatchers(
    val crypto: CoroutineDispatcher = Dispatchers.Default,
    val io: CoroutineDispatcher = Dispatchers.IO,
)

/**
 * The only owner of VK in memory (REQ-6.1, design.md section 2).
 *
 * Every process starts [SessionState.Locked] (REQ-6.4); [start] then decides between Locked and NoVault and
 * removes what an interrupted setup left behind (REQ-1.8). [lock] can run at any moment from any thread:
 * it zeroes the keys, closes the database and bumps a generation counter, so an unlock that was still
 * running when the screen went off throws its keys away instead of publishing them.
 */
@Suppress("TooManyFunctions") // One owner for VK means one class for every way of opening and closing it.
class SessionManager(
    private val hierarchy: KeyHierarchy,
    private val storage: VaultStorage,
    private val limiter: AttemptLimiter,
    private val dispatchers: SessionDispatchers = SessionDispatchers(),
    private val trace: PerfTrace = PerfTrace.None,
    /** Outlives the lock screen, for [recalibrateLater]. Null in tests that do not look at it. */
    private val background: CoroutineScope? = null,
) {
    private val _state = MutableStateFlow<SessionState>(SessionState.Locked)
    val state: StateFlow<SessionState> = _state.asStateFlow()

    /** Serialises start, setup, unlock and wipe. [lock] does not take it. */
    private val operations = Mutex()

    private val guard = Any()
    private var keys: VaultKeys? = null
    private var openDatabase: OpenVaultDatabase? = null
    private var generation = 0L

    /** The PIN of this unlock, kept only until [recalibrateLater] is done or [lock] runs. */
    private var pinToRewrap: CharArray? = null

    /** The open database; only valid while [state] is Unlocked. */
    val database: StoredDatabase
        get() = checkNotNull(synchronized(guard) { openDatabase?.db }) { "Vault is locked" }

    /** Runs once per process before the UI reads [state]. */
    suspend fun start() =
        operations.withLock {
            val read = withContext(dispatchers.io) { storage.blobs.read() }
            val complete = read is KeyBlobRead.Present && read.blob.setupComplete
            // A damaged keys.json is never taken for "no vault": it stays, and unlocking reports Unavailable.
            if (complete || read is KeyBlobRead.Corrupt) {
                _state.value = SessionState.Locked
            } else {
                withContext(dispatchers.io) { storage.eraseAll() }
                _state.value = SessionState.NoVault
            }
        }

    /**
     * Setup (design.md section 4): keys.json with setupComplete=false, then the database, then the marker as the
     * very last write. Any failure erases everything again and rethrows. [pin] is wiped.
     */
    suspend fun createVault(pin: CharArray) =
        operations.withLock {
            check(_state.value == SessionState.NoVault) { "A vault already exists" }
            val startedAt = generationNow()
            var created: VaultKeys? = null
            var db: OpenVaultDatabase? = null
            try {
                withContext(dispatchers.io) { storage.eraseAll() }
                val vault = withContext(dispatchers.crypto) { hierarchy.createVault(pin) }
                created = vault.keys
                val opened =
                    withContext(dispatchers.io) {
                        storage.blobs.write(KeyBlob(setupComplete = false, pin = vault.pin))
                        val handle = storage.database.open(vault.keys.dbKey).also { db = it }
                        storage.blobs.markSetupComplete()
                        handle
                    }
                // Locked while finishing (screen off): the vault exists now, so the next step is the lock screen.
                if (!publish(vault.keys, opened, startedAt)) _state.value = SessionState.Locked
            } catch (
                @Suppress("TooGenericExceptionCaught") e: Exception,
            ) {
                db?.close()
                created?.wipe()
                withContext(dispatchers.io) { storage.eraseAll() }
                throw e
            } finally {
                pin.fill('\u0000')
            }
        }

    /** PIN unlock (REQ-3). Checks the cooldown first; the KDF runs on the crypto dispatcher. [pin] is wiped. */
    suspend fun unlockWithPin(pin: CharArray): UnlockResult =
        operations.withLock {
            val typed = pin.copyOf() // The KDF wipes [pin].
            try {
                unlockWithPinLocked(pin, typed)
            } finally {
                pin.fill('\u0000')
                typed.fill('\u0000')
            }
        }

    // Wrong PIN and unusable blob are results for the UI, not errors, so the exceptions end here by design.
    @Suppress("ReturnCount", "SwallowedException")
    private suspend fun unlockWithPinLocked(
        pin: CharArray,
        typed: CharArray,
    ): UnlockResult {
        if (_state.value == SessionState.Unlocked) return UnlockResult.Success
        val status = limiter.status()
        if (status is AttemptStatus.Cooldown) {
            return UnlockResult.Cooldown(status.remainingMillis, status.failedAttempts)
        }
        val blob = completeBlob() ?: return UnlockResult.Unavailable
        val startedAt = generationNow()
        var kdfMillis = Long.MAX_VALUE
        val opened =
            try {
                trace.section(TRACE_PIN_KDF) {
                    withContext(dispatchers.crypto) { hierarchy.unlockWithPin(pin, blob.pin) { kdfMillis = it } }
                }
            } catch (e: WrongPinException) {
                return onWrongPin()
            } catch (e: GeneralSecurityException) {
                return UnlockResult.Unavailable
            }
        val result = openSession(opened, startedAt)
        if (result == UnlockResult.Success && hierarchy.isBelowTarget(blob.pin.params, kdfMillis)) {
            recalibrateLater(typed, blob.pin, startedAt)
        }
        return result
    }

    /**
     * Raises the Argon2id cost of a vault whose setup ran on a busy device (REQ-5.5, spec 5 ADR-49). Runs after the
     * vault is open, so unlocking is not delayed. Any failure leaves keys.json as it was; the next unlock tries again.
     */
    private fun recalibrateLater(
        typed: CharArray,
        current: PinBlob,
        startedAt: Long,
    ) {
        val scope = background ?: return
        synchronized(guard) {
            if (generation != startedAt) return
            pinToRewrap = typed.copyOf()
        }
        scope.launch(dispatchers.crypto) {
            try {
                // The first screen loads first; it would also make the measurement too slow again.
                delay(SETTLE_MILLIS)
                recalibrate(current, startedAt)
            } catch (e: CancellationException) {
                throw e
            } catch (
                @Suppress("TooGenericExceptionCaught", "SwallowedException") e: Exception,
            ) {
                // Nothing to report (REQ-8.5), and nothing was replaced.
            } finally {
                synchronized(guard) { if (generation == startedAt) dropPinLocked() }
            }
        }
    }

    @Suppress("ReturnCount") // Each return is a reason to leave the key file alone.
    private suspend fun recalibrate(
        current: PinBlob,
        startedAt: Long,
    ) {
        if (generationNow() != startedAt) return
        val params = hierarchy.strongerParams(current.params) ?: return
        operations.withLock {
            val blob = completeBlob()
            // Another salt means Ganti PIN ran meanwhile: that calibrated too, and the PIN kept here is the old one.
            if (blob == null || !blob.pin.salt.contentEquals(current.salt)) return
            val (vk, pin) =
                synchronized(guard) {
                    val open = keys
                    val kept = pinToRewrap
                    if (generation != startedAt || open == null || kept == null) return
                    open.vk.copyOf() to kept.copyOf()
                }
            try {
                val stronger = hierarchy.rewrapPin(vk, pin, params)
                withContext(dispatchers.io) { storage.blobs.write(blob.copy(pin = stronger)) }
            } finally {
                vk.fill(0)
                pin.fill('\u0000')
            }
        }
    }

    /** Call with [guard] held. */
    private fun dropPinLocked() {
        pinToRewrap?.fill('\u0000')
        pinToRewrap = null
    }

    private suspend fun onWrongPin(): UnlockResult =
        when (val outcome = limiter.recordFailure()) {
            is FailureOutcome.WrongPin -> {
                UnlockResult.WrongPin(outcome.attemptsLeftBeforeCooldown)
            }

            is FailureOutcome.Cooldown -> {
                UnlockResult.Cooldown(outcome.remainingMillis, outcome.failedAttempts)
            }

            FailureOutcome.WipeRequired -> {
                wipeLocked()
                UnlockResult.Wiped
            }
        }

    /**
     * Whether [candidate] is the PIN, for "Password backup harus berbeda dari PIN." (REQ-26.4, spec 4 ADR-30). Only a
     * candidate of digits as long as the PIN is tried, so most never reach the KDF. Not counted by the attempt
     * limiter: the vault is already open. [candidate] is wiped.
     */
    @Suppress("SwallowedException") // A wrong PIN is the answer "no", not an error.
    suspend fun matchesPin(candidate: CharArray): Boolean =
        operations.withLock {
            try {
                val blob = completeBlob()
                val worthTrying = blob != null && candidate.size == blob.pin.length && candidate.all { it in '0'..'9' }
                if (!worthTrying || blob == null) {
                    false
                } else {
                    withContext(dispatchers.crypto) {
                        try {
                            hierarchy.unlockWithPin(candidate.copyOf(), blob.pin).wipe()
                            true
                        } catch (e: GeneralSecurityException) {
                            false
                        }
                    }
                }
            } finally {
                candidate.fill('\u0000')
            }
        }

    /**
     * Number of PIN digits, so the lock screen can verify on the last one (REQ-3.12, ADR-11). Null when there
     * is no finished vault or keys.json is damaged; unlocking then reports [UnlockResult.Unavailable].
     */
    suspend fun pinLength(): Int? = completeBlob()?.pin?.length

    /** Whether a PIN may be tried now, for the lock screen's cooldown on open and after it ends (REQ-3.7). */
    suspend fun attemptStatus(): AttemptStatus = limiter.status()

    /**
     * Step 1 of Ganti PIN (REQ-9.2, REQ-9.3): checks [pin] like an unlock try, counted by the limiter, without
     * opening anything. Needs an open session. A wrong PIN may start a cooldown or, with the wipe option, wipe
     * the vault. [pin] is wiped.
     */
    suspend fun verifyPin(pin: CharArray): UnlockResult =
        operations.withLock {
            try {
                pinCheckedLocked(pin) { blob, typed -> hierarchy.unlockWithPin(typed, blob.pin).wipe() }
            } finally {
                pin.fill('\u0000')
            }
        }

    /**
     * Ganti PIN (REQ-9.2): re-wraps VK for [newPin] with a new salt and calibration and writes keys.json
     * atomically, keeping the fingerprint box. The database is untouched. [oldPin] is checked again as in
     * [verifyPin]. Both PINs are wiped.
     */
    suspend fun changePin(
        oldPin: CharArray,
        newPin: CharArray,
    ): UnlockResult =
        operations.withLock {
            try {
                var rewrapped: KeyBlob? = null
                val result =
                    pinCheckedLocked(oldPin) { blob, typed ->
                        rewrapped = blob.copy(pin = hierarchy.changePin(typed, newPin, blob.pin))
                    }
                rewrapped?.let { blob -> withContext(dispatchers.io) { storage.blobs.write(blob) } }
                result
            } finally {
                oldPin.fill('\u0000')
                newPin.fill('\u0000')
            }
        }

    /** Cooldown check, then [work] on the crypto dispatcher; a wrong PIN is counted, a right one resets the count. */
    @Suppress("ReturnCount", "SwallowedException")
    private suspend fun pinCheckedLocked(
        pin: CharArray,
        work: (KeyBlob, CharArray) -> Unit,
    ): UnlockResult {
        check(_state.value == SessionState.Unlocked) { "Vault is locked" }
        val status = limiter.status()
        if (status is AttemptStatus.Cooldown) {
            return UnlockResult.Cooldown(status.remainingMillis, status.failedAttempts)
        }
        val blob = completeBlob() ?: return UnlockResult.Unavailable
        try {
            withContext(dispatchers.crypto) { work(blob, pin) }
        } catch (e: WrongPinException) {
            return onWrongPin()
        } catch (e: GeneralSecurityException) {
            return UnlockResult.Unavailable
        }
        limiter.reset()
        return UnlockResult.Success
    }

    /** DECRYPT cipher for BiometricPrompt, or null when fingerprint unlock is off. Throws when invalidated. */
    suspend fun biometricUnlockCipher(): Cipher? = completeBlob()?.bio?.let(hierarchy::biometricUnlockCipher)

    /**
     * Fingerprint unlock (REQ-4) with a cipher BiometricPrompt authenticated. A failure here is never counted
     * as a wrong PIN (REQ-3.11); a success resets the count (REQ-3.9).
     */
    @Suppress("SwallowedException") // A failed fingerprint cipher is a result (Unavailable), not an error.
    suspend fun unlockWithBiometric(authenticatedCipher: Cipher): UnlockResult =
        operations.withLock {
            if (_state.value == SessionState.Unlocked) return@withLock UnlockResult.Success
            val bio = completeBlob()?.bio ?: return@withLock UnlockResult.Unavailable
            val startedAt = generationNow()
            val opened =
                try {
                    trace.section(TRACE_BIO_UNWRAP) {
                        withContext(dispatchers.crypto) { hierarchy.unlockWithBiometric(authenticatedCipher, bio) }
                    }
                } catch (e: GeneralSecurityException) {
                    return@withLock UnlockResult.Unavailable
                }
            openSession(opened, startedAt)
        }

    /** ENCRYPT cipher for turning fingerprint unlock on (REQ-2.3, REQ-9.1); needs an open session. */
    fun biometricEnrollCipher(): Cipher {
        check(_state.value == SessionState.Unlocked) { "Vault is locked" }
        return hierarchy.biometricEnrollCipher()
    }

    /** Seals VK with the authenticated enroll cipher and stores it as `bio` in keys.json. */
    suspend fun enableBiometric(authenticatedCipher: Cipher) =
        operations.withLock {
            val box =
                synchronized(guard) {
                    val open = checkNotNull(keys) { "Vault is locked" }
                    hierarchy.sealForBiometric(authenticatedCipher, open)
                }
            withContext(dispatchers.io) {
                val blob = checkNotNull(completeBlob()) { "No finished vault" }
                storage.blobs.write(blob.copy(bio = box))
                storage.prefs.update { it.copy(biometricEnabled = true) }
            }
        }

    /** Fingerprint unlock off: deletes the key and the blob (REQ-9.1), also after an invalidation (REQ-4.4). */
    suspend fun disableBiometric() =
        operations.withLock {
            withContext(dispatchers.io) {
                hierarchy.disableBiometric()
                completeBlob()?.let { storage.blobs.write(it.copy(bio = null)) }
                storage.prefs.update { it.copy(biometricEnabled = false) }
            }
        }

    /**
     * Locks now (REQ-6.5): closes the database, zeroes VK, dbKey and fieldKey, and moves to Locked. Safe from
     * any thread and while an unlock is running.
     */
    fun lock() {
        val (closing, wiping) =
            synchronized(guard) {
                generation++
                dropPinLocked()
                val pair = openDatabase to keys
                openDatabase = null
                keys = null
                if (_state.value == SessionState.Unlocked) _state.value = SessionState.Locked
                pair
            }
        closing?.let(::purgeQuietly)
        closing?.close()
        wiping?.wipe()
    }

    /**
     * A copy of fieldKey for one encrypt or decrypt (spec 2 ADR-18), or null while locked. The copy stays whole
     * even if [lock] zeroes the session's keys meanwhile; the caller zero-fills it when done.
     */
    fun fieldKeyCopy(): ByteArray? = synchronized(guard) { keys?.fieldKey?.copyOf() }

    /**
     * The key of the pre-import snapshot, HKDF(VK, "stored/snapshot/v1") (spec 4 ADR-27), or null while locked.
     * Derived on each call, so it lives only as long as the caller keeps it; the caller zero-fills it.
     */
    fun snapshotKeyCopy(): ByteArray? =
        synchronized(guard) {
            keys?.vk?.let { Hkdf.deriveKey(it, Hkdf.INFO_SNAPSHOT_KEY) }
        }

    /**
     * Entries still marked deleted are removed for good on lock and on every unlock (REQ-16.7, ADR-15). A failed
     * purge never blocks locking or unlocking; whatever is left goes on the next unlock.
     */
    @Suppress("SwallowedException")
    private fun purgeQuietly(db: OpenVaultDatabase) {
        try {
            db.purgeSoftDeleted()
        } catch (
            @Suppress("TooGenericExceptionCaught") e: Exception,
        ) {
            // Nothing to report: no data, title or id may reach a log (REQ-8.5).
        }
    }

    /** Erases the database, keys.json, the Keystore keys and the prefs, then returns to onboarding (REQ-9.6). */
    suspend fun wipeVault() = operations.withLock { wipeLocked() }

    private suspend fun wipeLocked() {
        lock()
        withContext(dispatchers.io) { storage.eraseAll() }
        _state.value = SessionState.NoVault
    }

    private suspend fun openSession(
        opened: VaultKeys,
        startedAt: Long,
    ): UnlockResult = trace.section(TRACE_OPEN) { openSessionUntraced(opened, startedAt) }

    @Suppress("SwallowedException") // A database that will not open is reported as Unavailable.
    private suspend fun openSessionUntraced(
        opened: VaultKeys,
        startedAt: Long,
    ): UnlockResult {
        val db =
            try {
                withContext(dispatchers.io) { storage.database.open(opened.dbKey) }
            } catch (
                @Suppress("TooGenericExceptionCaught") e: Exception,
            ) {
                opened.wipe()
                return UnlockResult.Unavailable
            }
        // Covers a process that died inside an undo window: the database could not be opened before now.
        withContext(dispatchers.io) { purgeQuietly(db) }
        limiter.reset()
        return if (publish(opened, db, startedAt)) UnlockResult.Success else UnlockResult.Unavailable
    }

    /** Makes the session current unless [lock] ran since [startedAt]; then the keys are discarded. */
    private fun publish(
        opened: VaultKeys,
        db: OpenVaultDatabase,
        startedAt: Long,
    ): Boolean {
        val accepted =
            synchronized(guard) {
                if (generation != startedAt) return@synchronized false
                keys = opened
                openDatabase = db
                _state.value = SessionState.Unlocked
                true
            }
        if (!accepted) {
            db.close()
            opened.wipe()
        }
        return accepted
    }

    private fun generationNow() = synchronized(guard) { generation }

    private suspend fun completeBlob(): KeyBlob? {
        val read = withContext(dispatchers.io) { storage.blobs.read() }
        return (read as? KeyBlobRead.Present)?.blob?.takeIf { it.setupComplete }
    }

    @VisibleForTesting
    internal fun openKeysForTest(): VaultKeys? = synchronized(guard) { keys }

    @VisibleForTesting
    internal fun keepsPinForTest(): Boolean = synchronized(guard) { pinToRewrap != null }

    companion object {
        /** How long after an unlock the recalibration starts. */
        const val SETTLE_MILLIS = 2_000L

        /** Keystore outer layer, Argon2id and the inner GCM open: the part REQ-NF.2 leaves out. */
        const val TRACE_PIN_KDF = "stored.unlock.pinKdf"
        const val TRACE_BIO_UNWRAP = "stored.unlock.bioUnwrap"

        /** Database open, count reset and publishing Unlocked: inside the REQ-NF.2 budget. */
        const val TRACE_OPEN = "stored.unlock.open"
    }
}
