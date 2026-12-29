package io.github.andrealfabet.stored.ui.onboarding

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.ext.junit.runners.AndroidJUnit4
import io.github.andrealfabet.stored.ui.a11y.storedComposeRule
import io.github.andrealfabet.stored.ui.designsystem.StoredTheme
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/** Task 35.2: ui-02 on its own, with the accessibility checks (REQ-2.3, REQ-35.1). */
@RunWith(AndroidJUnit4::class)
class BiometricOfferScreenTest {
    @get:Rule
    val compose = storedComposeRule()

    @Test
    fun headingAndBothAnswersWhichAreOffDuringThePrompt() {
        val calls = mutableListOf<String>()
        var state by mutableStateOf(BiometricOfferState.Offer)
        compose.setContent {
            StoredTheme { BiometricOfferScreen(state, onEnable = { calls += "on" }, onLater = { calls += "later" }) }
        }
        compose
            .onNodeWithText("Buka dengan sidik jari?")
            .assert(SemanticsMatcher.keyIsDefined(SemanticsProperties.Heading))
        compose.onNodeWithText("Aktifkan sidik jari").performClick()
        compose.onNodeWithText("Nanti saja").performClick()
        assertEquals(listOf("on", "later"), calls)

        state = BiometricOfferState.Prompting
        compose.onNodeWithText("Aktifkan sidik jari").assertIsNotEnabled()
        compose.onNodeWithText("Nanti saja").assertIsNotEnabled()
    }
}
