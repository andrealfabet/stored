package io.github.andrealfabet.stored.ui.lock

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import io.github.andrealfabet.stored.security.AttemptStatus
import io.github.andrealfabet.stored.security.UnlockResult
import io.github.andrealfabet.stored.ui.designsystem.PinBuffer
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/** What the lock screen (ui-03) shows (design.md section 7). Never holds a digit, only counts. */
data class LockUiState(
    val status: Status = Status.Loading,
    /** Slots in the dots: the stored PIN length (REQ-3.12, ADR-11); null until known or when unreadable. */
    val pinLength: Int? = null,
    val digitCount: Int = 0,
    /** From the last wrong PIN, shown until the next digit (REQ-3.4). */
    val attemptsLeftBeforeCooldown: Int = 0,
    /** Cooldown left, updated while it runs (REQ-3.6, REQ-3.7, ui-04). */
    val cooldownRemainingMillis: Long = 0,
    /** Wrong PINs that led to the cooldown, for "PIN salah 5 kali" (ui-04). */
    val failedAttempts: Int = 0,
    /** Goes up by one on every refused PIN, so the screen vibrates once per refusal (REQ-3.4). */
    val rejections: Int = 0,
) {
    enum class Status { Loading, Idle, Verifying, WrongPin, Cooldown, Unavailable }

    /**
     * Digits and delete are off while loading, while Argon2id runs, during a cooldown (REQ-3.7) and when the
     * key file cannot be read. The fingerprint key is not governed by this (task 12.4).
     */
    val keypadEnabled: Boolean get() = status == Status.Idle || status == Status.WrongPin
}

/**
 * The PIN lock screen (REQ-3.1 to REQ-3.4, REQ-3.6, REQ-3.7, REQ-3.12). Digits live in a [PinBuffer] sized
 * to the stored PIN length; when it is full the PIN goes to [unlock] as a copy that the callee wipes, and the
 * buffer is wiped at once. A successful unlock needs no handling here: the session turns Unlocked and the root
 * drops this screen and its ViewModel.
 *
 * A cooldown, found on open through [attemptStatus] or returned by [unlock], counts down against [now] (the
 * same monotonic clock as the limiter). When it reaches zero the limiter is asked again, which stays the only
 * judge of when a PIN may be tried.
 */
class LockViewModel(
    private val pinLength: suspend () -> Int?,
    private val unlock: suspend (CharArray) -> UnlockResult,
    private val attemptStatus: suspend () -> AttemptStatus,
    private val now: () -> Long,
) : ViewModel() {
    private var buffer: PinBuffer? = null
    private var countdown: Job? = null
    private val _state = MutableStateFlow(LockUiState())
    val state: StateFlow<LockUiState> = _state.asStateFlow()

    init {
        viewModelScope.launch {
            val length = runCatchingUnavailable { pinLength() }
            if (length == null) {
                _state.value = LockUiState(status = LockUiState.Status.Unavailable)
            } else {
                buffer = PinBuffer(maxLength = length)
                _state.value = LockUiState(status = LockUiState.Status.Idle, pinLength = length)
                val status = runCatchingUnavailable { attemptStatus() }
                if (status is AttemptStatus.Cooldown) startCountdown(status.remainingMillis, status.failedAttempts)
            }
        }
    }

    fun onDigit(digit: Char) {
        val digits = buffer ?: return
        if (!_state.value.keypadEnabled || !digits.append(digit)) return
        _state.update { it.copy(status = LockUiState.Status.Idle, digitCount = digits.length) }
        if (digits.length == digits.maxLength) verify(digits)
    }

    fun onDelete() {
        val digits = buffer ?: return
        if (!_state.value.keypadEnabled) return
        digits.deleteLast()
        _state.update { it.copy(digitCount = digits.length) }
    }

    private fun verify(digits: PinBuffer) {
        val pin = digits.copy()
        digits.wipe()
        _state.update { it.copy(status = LockUiState.Status.Verifying) }
        viewModelScope.launch {
            val result =
                try {
                    runCatchingUnavailable { unlock(pin) } ?: UnlockResult.Unavailable
                } finally {
                    pin.fill('\u0000')
                }
            _state.update { onResult(it, result) }
            if (result is UnlockResult.Cooldown) startCountdown(result.remainingMillis, result.failedAttempts)
        }
    }

    /** Ticks [LockUiState.cooldownRemainingMillis] down, then returns to Idle once the limiter says Ready. */
    private fun startCountdown(
        remainingMillis: Long,
        failedAttempts: Int,
    ) {
        countdown?.cancel()
        buffer?.wipe()
        countdown =
            viewModelScope.launch {
                var left = remainingMillis
                var failed = failedAttempts
                while (left > 0) {
                    val deadline = now() + left
                    while (true) {
                        val l = deadline - now()
                        if (l <= 0) break
                        _state.update {
                            it.copy(
                                status = LockUiState.Status.Cooldown,
                                digitCount = 0,
                                cooldownRemainingMillis = l,
                                failedAttempts = failed,
                            )
                        }
                        delay(minOf(l, TICK_MILLIS))
                    }
                    val again = runCatchingUnavailable { attemptStatus() }
                    left = (again as? AttemptStatus.Cooldown)?.remainingMillis ?: 0
                    failed = (again as? AttemptStatus.Cooldown)?.failedAttempts ?: failed
                }
                _state.update { it.copy(status = LockUiState.Status.Idle, cooldownRemainingMillis = 0) }
            }
    }

    private fun onResult(
        s: LockUiState,
        result: UnlockResult,
    ): LockUiState =
        when (result) {
            // The root swaps this screen out (Unlocked, or NoVault after a wipe); just look idle meanwhile.
            UnlockResult.Success, UnlockResult.Wiped -> {
                s.copy(status = LockUiState.Status.Idle, digitCount = 0)
            }

            is UnlockResult.WrongPin -> {
                s.copy(
                    status = LockUiState.Status.WrongPin,
                    digitCount = 0,
                    attemptsLeftBeforeCooldown = result.attemptsLeftBeforeCooldown,
                    rejections = s.rejections + 1,
                )
            }

            is UnlockResult.Cooldown -> {
                s.copy(
                    status = LockUiState.Status.Cooldown,
                    digitCount = 0,
                    cooldownRemainingMillis = result.remainingMillis,
                    failedAttempts = result.failedAttempts,
                    rejections = s.rejections + 1,
                )
            }

            UnlockResult.Unavailable -> {
                s.copy(status = LockUiState.Status.Unavailable, digitCount = 0)
            }
        }

    /** An unexpected error from the session counts as "cannot open", never as a wrong PIN. */
    private suspend fun <T> runCatchingUnavailable(block: suspend () -> T): T? =
        try {
            block()
        } catch (e: CancellationException) {
            throw e
        } catch (
            @Suppress("TooGenericExceptionCaught", "SwallowedException") e: Exception,
        ) {
            null
        }

    override fun onCleared() {
        buffer?.wipe()
    }

    private companion object {
        /** Often enough that the "0:30" text changes on time; it is rounded up to whole seconds. */
        const val TICK_MILLIS = 250L
    }
}
