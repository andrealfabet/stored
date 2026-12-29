package io.github.andrealfabet.stored.ui.onboarding

import androidx.compose.runtime.getValue
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.test.ext.junit.runners.AndroidJUnit4
import io.github.andrealfabet.stored.ui.a11y.storedComposeRule
import io.github.andrealfabet.stored.ui.designsystem.StoredTheme
import kotlinx.coroutines.CompletableDeferred
import org.junit.Assert.assertArrayEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/** Task 11.2: ui-01 criteria REQ-1.2 to REQ-1.5 and REQ-1.7. */
@RunWith(AndroidJUnit4::class)
class CreatePinScreenTest {
    @get:Rule
    val compose = storedComposeRule()

    private val finishCreating = CompletableDeferred<Unit>()
    private var received: CharArray? = null

    private fun setScreen() {
        val vm =
            CreatePinViewModel(
                createVault = { pin ->
                    received = pin.copyOf()
                    finishCreating.await()
                },
                onCreated = {},
            )
        compose.setContent {
            val state by vm.state.collectAsStateWithLifecycle()
            StoredTheme { CreatePinScreen(state, vm::onDigit, vm::onDelete, vm::onContinue) }
        }
    }

    private fun type(digits: String) = digits.forEach { compose.onNodeWithTag("pin_key_$it").performClick() }

    private fun next() = compose.onNodeWithText("Lanjut")

    @Test
    fun continueEnablesAtSixDigits() {
        setScreen()
        compose.onNodeWithText("Buat PIN").assertExists()
        compose.onNodeWithText("Langkah 1 dari 2".uppercase()).assertExists()
        type("48291")
        next().assertIsNotEnabled()
        type("3")
        next().assertIsEnabled()
    }

    @Test
    fun sixteenDigitsAtMost() {
        setScreen()
        type("1234567890123456")
        compose.onNodeWithText("Maksimal 16 digit").assertExists()
        type("7")
        compose.onNodeWithTag("pin_dots").assertExists()
        next().performClick()
        type("1234567890123456")
        next().performClick()
        compose.runOnIdle { assertArrayEquals("1234567890123456".toCharArray(), received) }
    }

    @Test
    fun mismatchShowsMessageAndReturnsToCreate() {
        setScreen()
        type("482913")
        next().performClick()
        compose.onNodeWithText("Ulangi PIN").assertExists()
        type("111111")
        next().performClick()
        compose.onNodeWithText("PIN tidak sama, coba lagi").assertExists()
        compose.onNodeWithText("Buat PIN").assertExists()
        next().assertIsNotEnabled()
    }

    @Test
    fun creatingShowsStatusAndIgnoresKeypad() {
        setScreen()
        type("482913")
        next().performClick()
        type("482913")
        next().performClick()
        compose.onNodeWithText("Membuat vault…").assertExists()
        compose.onNodeWithTag("pin_key_1").assertIsNotEnabled()
        next().assertIsNotEnabled()
    }
}
