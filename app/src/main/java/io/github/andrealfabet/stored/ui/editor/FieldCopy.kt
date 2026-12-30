package io.github.andrealfabet.stored.ui.editor

import androidx.compose.foundation.text.input.TextFieldState
import io.github.andrealfabet.stored.domain.SecretClipboard

/**
 * "Salin username" / "Salin URL" (REQ-13.6) for a field of the form: through the same clipboard path as passwords
 * (REQ-19). The copied characters are wiped afterwards.
 */
class FieldCopy(
    private val clipboard: SecretClipboard,
) {
    operator fun invoke(field: TextFieldState) {
        val chars = field.text.trim().toCharArray()
        if (chars.isEmpty()) return
        try {
            clipboard.copySecret(chars)
        } finally {
            chars.fill('\u0000')
        }
    }

    private fun CharSequence.toCharArray(): CharArray = CharArray(length) { this[it] }
}
