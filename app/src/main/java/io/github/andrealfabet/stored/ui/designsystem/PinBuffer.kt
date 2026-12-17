package io.github.andrealfabet.stored.ui.designsystem

/**
 * PIN digits typed on [PinKeypad], held as a CharArray so they can be wiped (design.md section 7): never
 * a String, never in UI state. Only [length] leaves this class for display. The owner (a ViewModel) calls
 * [wipe] after use and in onCleared.
 */
class PinBuffer(
    val maxLength: Int = MAX_LENGTH,
) {
    private val digits = CharArray(maxLength)

    var length: Int = 0
        private set

    /** Adds [digit] (0-9). Returns false when full or not a digit. */
    fun append(digit: Char): Boolean {
        if (digit !in '0'..'9' || length == maxLength) return false
        digits[length++] = digit
        return true
    }

    fun deleteLast() {
        if (length == 0) return
        digits[--length] = '\u0000'
    }

    /** A copy of the digits for one use, such as `SessionManager.unlockWithPin`, which wipes it. */
    fun copy(): CharArray = digits.copyOf(length)

    /** Compares without copying, for "Ulangi PIN". */
    fun contentEquals(other: PinBuffer): Boolean {
        if (length != other.length) return false
        var diff = 0
        for (i in 0 until length) diff = diff or (digits[i].code xor other.digits[i].code)
        return diff == 0
    }

    fun wipe() {
        digits.fill('\u0000')
        length = 0
    }

    /** True when every slot is zero; for tests of the wipe. */
    internal fun isWiped(): Boolean = length == 0 && digits.all { it == '\u0000' }

    companion object {
        const val MIN_LENGTH = 6
        const val MAX_LENGTH = 16
    }
}
