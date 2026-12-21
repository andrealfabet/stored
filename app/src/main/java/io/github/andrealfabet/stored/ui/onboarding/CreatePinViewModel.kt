package io.github.andrealfabet.stored.ui.onboarding

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import io.github.andrealfabet.stored.ui.designsystem.PinBuffer
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/** What "Buat PIN" and "Ulangi PIN" show (design.md section 7). Never holds a digit, only counts. */
data class CreatePinUiState(
    val step: Step = Step.Create,
    val digitCount: Int = 0,
    /** "PIN tidak sama, coba lagi" after a mismatch (REQ-1.5), until the next digit. */
    val mismatch: Boolean = false,
    val failed: Boolean = false,
) {
    enum class Step { Create, Confirm, Creating }

    /** REQ-1.3: Lanjut stays off below 6 digits and while the vault is created. */
    val canContinue: Boolean get() = step != Step.Creating && digitCount >= PinBuffer.MIN_LENGTH

    val keypadEnabled: Boolean get() = step != Step.Creating

    val atMaxLength: Boolean get() = digitCount == PinBuffer.MAX_LENGTH
}

/**
 * Step 1 of onboarding (REQ-1.1 to REQ-1.7). The PIN lives in two [PinBuffer]s and goes to [createVault]
 * as a copy that the callee wipes; both buffers are wiped after use and in [onCleared].
 */
class CreatePinViewModel(
    private val createVault: suspend (CharArray) -> Unit,
    private val onCreated: () -> Unit,
) : ViewModel() {
    private val first = PinBuffer()
    private val second = PinBuffer()
    private val _state = MutableStateFlow(CreatePinUiState())
    val state: StateFlow<CreatePinUiState> = _state.asStateFlow()

    private val current get() = if (_state.value.step == CreatePinUiState.Step.Confirm) second else first

    fun onDigit(digit: Char) {
        if (!_state.value.keypadEnabled) return
        current.append(digit)
        _state.update { it.copy(digitCount = current.length, mismatch = false, failed = false) }
    }

    fun onDelete() {
        if (!_state.value.keypadEnabled) return
        current.deleteLast()
        _state.update { it.copy(digitCount = current.length) }
    }

    fun onContinue() {
        val s = _state.value
        if (!s.canContinue) return
        when (s.step) {
            CreatePinUiState.Step.Create -> _state.value = CreatePinUiState(step = CreatePinUiState.Step.Confirm)
            CreatePinUiState.Step.Confirm -> confirm()
            CreatePinUiState.Step.Creating -> Unit
        }
    }

    private fun confirm() {
        if (!first.contentEquals(second)) {
            wipeBoth()
            _state.value = CreatePinUiState(mismatch = true)
            return
        }
        val pin = first.copy()
        wipeBoth()
        _state.value = CreatePinUiState(step = CreatePinUiState.Step.Creating)
        viewModelScope.launch {
            try {
                createVault(pin)
                onCreated()
            } catch (e: CancellationException) {
                throw e
            } catch (
                @Suppress("TooGenericExceptionCaught", "SwallowedException") e: Exception,
            ) {
                // SessionManager has already erased the half-made vault; start over at step 1.
                _state.value = CreatePinUiState(failed = true)
            } finally {
                pin.fill('\u0000')
            }
        }
    }

    private fun wipeBoth() {
        first.wipe()
        second.wipe()
    }

    override fun onCleared() = wipeBoth()
}
