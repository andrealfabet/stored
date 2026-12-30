package io.github.andrealfabet.stored.ui.designsystem

import android.view.inputmethod.EditorInfo
import androidx.compose.runtime.Composable
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.platform.InterceptPlatformTextInput
import androidx.compose.ui.platform.PlatformTextInputMethodRequest

/**
 * Asks the keyboard not to learn from what is typed in [content] (ADR-16, REQ-13.5). `KeyboardOptions` has no
 * option for `IME_FLAG_NO_PERSONALIZED_LEARNING`, so the flag is added to the `EditorInfo` after the text field
 * has filled it. The flag is only a request: an IME that ignores it can still learn.
 *
 * `InterceptPlatformTextInput` is experimental; this file is the only place that uses it.
 */
@OptIn(ExperimentalComposeUiApi::class)
@Composable
fun NoPersonalizedLearning(content: @Composable () -> Unit) {
    InterceptPlatformTextInput(
        interceptor = { request, nextHandler ->
            val withFlag =
                PlatformTextInputMethodRequest { outAttributes ->
                    request.createInputConnection(outAttributes).also {
                        outAttributes.imeOptions =
                            outAttributes.imeOptions or EditorInfo.IME_FLAG_NO_PERSONALIZED_LEARNING
                    }
                }
            nextHandler.startInputMethod(withFlag)
        },
        content = content,
    )
}
