package io.github.andrealfabet.stored.ui.vault

import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.ext.junit.runners.AndroidJUnit4
import io.github.andrealfabet.stored.ui.a11y.storedComposeRule
import io.github.andrealfabet.stored.ui.designsystem.StoredTheme
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/** Task 35.2: ui-05 on its own, with the accessibility checks (REQ-11.2, REQ-35.1). */
@RunWith(AndroidJUnit4::class)
class EmptyVaultScreenTest {
    @get:Rule
    val compose = storedComposeRule()

    @Test
    fun headingAndBothActions() {
        val calls = mutableListOf<String>()
        compose.setContent {
            StoredTheme { EmptyVaultScreen(onAddEntry = { calls += "add" }, onSettings = { calls += "settings" }) }
        }
        compose.onNodeWithText("Vault masih kosong").assert(SemanticsMatcher.keyIsDefined(SemanticsProperties.Heading))
        compose.onNodeWithText("Tambah entri").performClick()
        compose.onNodeWithContentDescription("Pengaturan").performClick()
        assertEquals(listOf("add", "settings"), calls)
    }
}
