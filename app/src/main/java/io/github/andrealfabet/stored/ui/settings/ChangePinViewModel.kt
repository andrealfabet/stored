package io.github.andrealfabet.stored.ui.settings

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

/** What Ganti PIN shows (design.md section 7: OldPin -> NewPin -> ConfirmNewPin -> Rewrapping -> Done). */
data class ChangePinUiState(
    val step: Step = Step.Loading,
    /** Slots for the old PIN (ADR-11). */
    val oldPinLength: Int? = null,
    val digitCount: Int = 0,
    val message: Message = Message.None,
    val attemptsLeftBeforeCooldown: Int = 0,
    val cooldownRemainingMillis: Long = 0,
    val failedAttempts: Int = 0,
    /** Goes up by one on every refused old PIN, so the screen vibrates once (REQ-3.4 via REQ-9.3). */
    val rejections: Int = 0,
) {
    enum class Step { Loading, OldPin, Verifying, NewPin, ConfirmNewPin, Rewrapping, Done, Unavailable }

    enum class Message { None, WrongPin, Cooldown, Mismatch, Failed }

    val keypadEnabled: Boolean
        get() = message != Message.Cooldown && step in setOf(Step.OldPin, Step.NewPin, Step.ConfirmNewPin)

    /** REQ-1.3 for the new PIN: Lanjut stays off below 6 digits. */
    val canContinue: Boolean
        get() = step in setOf(Step.NewPin, Step.ConfirmNewPin) && digitCount >= PinBuffer.MIN_LENGTH
}

/**
 * Ganti PIN (REQ-9.2, REQ-9.3). The old PIN is checked as soon as its last digit is typed, through [verifyPin],
 * which the limiter counts like an unlock try; a wrong one vibrates, may start a cooldown (counted down against
 * [now], the limiter's clock) or, with the wipe option, wipe the vault. The new PIN is typed twice, then
 * [changePin] checks the old PIN again and re-wraps VK. Every PIN lives in a [PinBuffer] or a copy handed to the
 * session, which wipes it; buffers are wiped after use and in [onCleared].
 */
@Suppress("TooManyFunctions") // Five steps, each with its own keypad handling.
class ChangePinViewModel(
    private val pinLength: suspend () -> Int?,
    private val attemptStatus: suspend () -> AttemptStatus,
    private val verifyPin: suspend (CharArray) -> UnlockResult,
    private val changePin: suspend (CharArray, CharArray) -> UnlockResult,
    private val now: () -> Long,
) : ViewModel() {
    private var oldPin: PinBuffer? = null
    private val newPin = PinBuffer()
    private val confirmPin = PinBuffer()
    private var countdown: Job? = null
    private val _state = MutableStateFlow(ChangePinUiState())
    val state: StateFlow<ChangePinUiState> = _state.asStateFlow()

    init {
        viewModelScope.launch {
            val length = guarded { pinLength() }
            if (length == null) {
                _state.value = ChangePinUiState(step = ChangePinUiState.Step.Unavailable)
                return@launch
            }
            oldPin = PinBuffer(maxLength = length)
            _state.value = ChangePinUiState(step = ChangePinUiState.Step.OldPin, oldPinLength = length)
            val status = guarded { attemptStatus() }
            if (status is AttemptStatus.Cooldown) startCountdown(status.remainingMillis, status.failedAttempts)
        }
    }

    private val current: PinBuffer?
        get() =
            when (_state.value.step) {
                ChangePinUiState.Step.OldPin -> oldPin
                ChangePinUiState.Step.NewPin -> newPin
                ChangePinUiState.Step.ConfirmNewPin -> confirmPin
                else -> null
            }

    fun onDigit(digit: Char) {
        val digits = current ?: return
        if (!_state.value.keypadEnabled || !digits.append(digit)) return
        _state.update { it.copy(digitCount = digits.length, message = ChangePinUiState.Message.None) }
        if (_state.value.step == ChangePinUiState.Step.OldPin && digits.length == digits.maxLength) verifyOld(digits)
    }

    fun onDelete() {
        val digits = current ?: return
        if (!_state.value.keypadEnabled) return
        digits.deleteLast()
        _state.update { it.copy(digitCount = digits.length) }
    }

    fun onContinue() {
        val s = _state.value
        if (!s.canContinue) return
        when (s.step) {
            ChangePinUiState.Step.NewPin -> {
                _state.update { it.copy(step = ChangePinUiState.Step.ConfirmNewPin, digitCount = 0) }
            }

            ChangePinUiState.Step.ConfirmNewPin -> {
                confirmNew()
            }

            else -> {
                Unit
            }
        }
    }

    private fun verifyOld(digits: PinBuffer) {
        _state.update { it.copy(step = ChangePinUiState.Step.Verifying) }
        viewModelScope.launch {
            val typed = digits.copy()
            val result = guarded { verifyPin(typed) } ?: UnlockResult.Unavailable
            typed.fill('\u0000')
            if (result == UnlockResult.Success) {
                // The old PIN stays in its buffer for changePin, which checks it once more.
                _state.update { it.copy(step = ChangePinUiState.Step.NewPin, digitCount = 0) }
            } else {
                digits.wipe()
                onRefused(result)
            }
        }
    }

    private fun confirmNew() {
        if (!newPin.contentEquals(confirmPin)) {
            newPin.wipe()
            confirmPin.wipe()
            _state.update {
                it.copy(
                    step = ChangePinUiState.Step.NewPin,
                    digitCount = 0,
                    message = ChangePinUiState.Message.Mismatch,
                )
            }
            return
        }
        val old = checkNotNull(oldPin).copy()
        val fresh = newPin.copy()
        wipeAll()
        _state.update { it.copy(step = ChangePinUiState.Step.Rewrapping, digitCount = 0) }
        viewModelScope.launch {
            val result = guarded { changePin(old, fresh) } ?: UnlockResult.Unavailable
            old.fill('\u0000')
            fresh.fill('\u0000')
            if (result == UnlockResult.Success) {
                _state.update { it.copy(step = ChangePinUiState.Step.Done) }
            } else {
                onRefused(result)
            }
        }
    }

    /** Anything but success sends the user back to the old PIN with a message (Wiped: the root leaves anyway). */
    private fun onRefused(result: UnlockResult) {
        _state.update { s ->
            val back = s.copy(step = ChangePinUiState.Step.OldPin, digitCount = 0)
            when (result) {
                is UnlockResult.WrongPin -> {
                    back.copy(
                        message = ChangePinUiState.Message.WrongPin,
                        attemptsLeftBeforeCooldown = result.attemptsLeftBeforeCooldown,
                        rejections = s.rejections + 1,
                    )
                }

                is UnlockResult.Cooldown -> {
                    back.copy(rejections = s.rejections + 1)
                }

                else -> {
                    back.copy(message = ChangePinUiState.Message.Failed)
                }
            }
        }
        if (result is UnlockResult.Cooldown) startCountdown(result.remainingMillis, result.failedAttempts)
    }

    private fun startCountdown(
        remainingMillis: Long,
        failedAttempts: Int,
    ) {
        countdown?.cancel()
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
                                message = ChangePinUiState.Message.Cooldown,
                                cooldownRemainingMillis = l,
                                failedAttempts = failed,
                            )
                        }
                        delay(minOf(l, TICK_MILLIS))
                    }
                    val again = guarded { attemptStatus() }
                    left = (again as? AttemptStatus.Cooldown)?.remainingMillis ?: 0
                    failed = (again as? AttemptStatus.Cooldown)?.failedAttempts ?: failed
                }
                _state.update { it.copy(message = ChangePinUiState.Message.None, cooldownRemainingMillis = 0) }
            }
    }

    private suspend fun <T> guarded(block: suspend () -> T): T? =
        try {
            block()
        } catch (e: CancellationException) {
            throw e
        } catch (
            @Suppress("TooGenericExceptionCaught", "SwallowedException") e: Exception,
        ) {
            null
        }

    private fun wipeAll() {
        oldPin?.wipe()
        newPin.wipe()
        confirmPin.wipe()
    }

    override fun onCleared() = wipeAll()

    private companion object {
        const val TICK_MILLIS = 250L
    }
}
