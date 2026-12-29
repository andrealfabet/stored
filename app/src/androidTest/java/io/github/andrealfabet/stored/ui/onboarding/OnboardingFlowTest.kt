package io.github.andrealfabet.stored.ui.onboarding

import androidx.compose.runtime.getValue
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeLeft
import androidx.fragment.app.FragmentActivity
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import io.github.andrealfabet.stored.data.EntryRepository
import io.github.andrealfabet.stored.data.KeyBlobRead
import io.github.andrealfabet.stored.data.StoredDatabase
import io.github.andrealfabet.stored.security.FakeBiometricGate
import io.github.andrealfabet.stored.security.FakeBiometricGate.Outcome
import io.github.andrealfabet.stored.security.TestVault
import io.github.andrealfabet.stored.security.UnlockResult
import io.github.andrealfabet.stored.ui.StoredRoot
import io.github.andrealfabet.stored.ui.VaultNavHost
import io.github.andrealfabet.stored.ui.VaultServices
import io.github.andrealfabet.stored.ui.a11y.storedAndroidComposeRule
import io.github.andrealfabet.stored.ui.designsystem.StoredTheme
import io.github.andrealfabet.stored.ui.editor.EDITOR_CONFIRM_TAG
import io.github.andrealfabet.stored.ui.editor.EDITOR_SAVE_TAG
import io.github.andrealfabet.stored.ui.lock.LockFlow
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith

/**
 * Tasks 11.3 and 11.4 end to end through StoredRoot: Buat PIN, Ulangi PIN, the fingerprint offer (with a
 * fake BiometricGate) and the empty vault, over a real SessionManager on fakes.
 */
@RunWith(AndroidJUnit4::class)
class OnboardingFlowTest {
    @get:Rule(order = 0)
    val tmp = TemporaryFolder()

    @get:Rule(order = 1)
    val compose = storedAndroidComposeRule<FragmentActivity>()

    private lateinit var vault: TestVault
    private val gate = FakeBiometricGate()

    // TestVault has no Room database; the vault screens get a real one of their own.
    private val context get() = InstrumentationRegistry.getInstrumentation().targetContext
    private val entriesDb = lazy { StoredDatabase.open(context, ByteArray(32) { 9 }, DB_NAME) }

    @After
    fun tearDown() {
        if (entriesDb.isInitialized()) entriesDb.value.close()
        context.deleteDatabase(DB_NAME)
    }

    /** What reached the clipboard; test only, a real clipboard never keeps a String. */
    private val clips = mutableListOf<String>()

    private fun services() =
        VaultServices(vault.session, gate, vault.prefs, vault.listPrefs, clipboard = { clips += String(it) }) {
            EntryRepository(entriesDb.value.db.entryDao(), fieldKeyCopy = { ByteArray(32) { 3 } })
        }

    private fun setApp() {
        vault = TestVault(tmp.newFolder("vault"))
        runBlocking { vault.session.start() }
        compose.setContent {
            val state by vault.session.state.collectAsStateWithLifecycle()
            StoredTheme {
                StoredRoot(
                    state = state,
                    onboarding = { finish -> OnboardingFlow(vault.session, gate, finish) },
                    locked = { LockFlow(vault.session, gate) },
                    unlocked = { VaultNavHost(services()) },
                )
            }
        }
    }

    private fun type(digits: String) = digits.forEach { compose.onNodeWithTag("pin_key_$it").performClick() }

    private fun createPin() {
        type("482913")
        compose.onNodeWithText("Lanjut").performClick()
        type("482913")
        compose.onNodeWithText("Lanjut").performClick()
    }

    private fun bio() = (vault.blobs.read() as KeyBlobRead.Present).blob.bio

    private fun assertEmptyVault() {
        compose.waitUntil(5_000) {
            compose
                .onAllNodes(
                    androidx.compose.ui.test
                        .hasText("Vault masih kosong"),
                ).fetchSemanticsNodes()
                .isNotEmpty()
        }
    }

    @Test
    fun fingerprintEnabled() {
        setApp()
        createPin()
        compose.waitUntil(5_000) {
            compose
                .onAllNodes(
                    androidx.compose.ui.test
                        .hasText("Buka dengan sidik jari?"),
                ).fetchSemanticsNodes()
                .isNotEmpty()
        }
        compose.onNodeWithText("Langkah 2 dari 2".uppercase()).assertExists()
        compose.onNodeWithText("Aktifkan sidik jari").performClick()
        assertEmptyVault()
        assertNotNull(bio())
        assertTrue(vault.keystore.hasBioKey())
    }

    @Test
    fun fingerprintPromptCancelled() {
        setApp()
        gate.next = Outcome.Cancelled
        createPin()
        compose.waitUntil(5_000) {
            compose
                .onAllNodes(
                    androidx.compose.ui.test
                        .hasText("Aktifkan sidik jari"),
                ).fetchSemanticsNodes()
                .isNotEmpty()
        }
        compose.onNodeWithText("Aktifkan sidik jari").performClick()
        assertEmptyVault()
        assertNull(bio())
        assertFalse(vault.keystore.hasBioKey())
    }

    @Test
    fun later() {
        setApp()
        createPin()
        compose.waitUntil(5_000) {
            compose
                .onAllNodes(
                    androidx.compose.ui.test
                        .hasText("Nanti saja"),
                ).fetchSemanticsNodes()
                .isNotEmpty()
        }
        compose.onNodeWithText("Nanti saja").performClick()
        assertEmptyVault()
        assertEquals(0, gate.prompts)
        assertNull(bio())
    }

    @Test
    fun noStrongBiometricSkipsStepTwo() {
        setApp()
        gate.available = false
        createPin()
        assertEmptyVault()
        compose.onNodeWithText("Buka dengan sidik jari?").assertDoesNotExist()
    }

    @Test
    fun emptyVaultAfterSetupAndAfterUnlock() {
        setApp()
        gate.available = false
        createPin()
        assertEmptyVault()
        compose.runOnIdle { vault.session.lock() }
        compose.onNodeWithText("Stored terkunci").assertExists()
        // The lock screen arrives in task 12.1; unlock through the session as it will.
        assertEquals(UnlockResult.Success, runBlocking { vault.session.unlockWithPin("482913".toCharArray()) })
        assertEmptyVault()
    }

    /** Task 20.2: "Tambah entri" on the empty vault opens the add form, and Kembali returns (REQ-13.1). */
    @Test
    fun addButtonOpensAddForm() {
        setApp()
        gate.available = false
        createPin()
        assertEmptyVault()
        compose.onNodeWithText("Tambah entri").performClick()
        compose.onNodeWithContentDescription("Judul").assertExists()
        compose.onNodeWithText("Hapus entri").assertDoesNotExist()
        compose.onNodeWithContentDescription("Kembali").performClick()
        assertEmptyVault()
    }

    /** Sets up a vault and saves one entry "GitHub" through the form. */
    private fun vaultWithOneEntry() {
        setApp()
        gate.available = false
        createPin()
        compose.onNodeWithText("Tambah entri").performClick()
        compose.onNodeWithContentDescription("Judul").performTextInput("GitHub")
        compose.onNodeWithContentDescription("Password").performTextInput("k7#Qm2vX!pL9")
        compose.onNodeWithTag(EDITOR_SAVE_TAG).performClick()
        compose.waitUntil(5_000) { compose.onAllNodesWithText("GitHub").fetchSemanticsNodes().isNotEmpty() }
    }

    @Test
    fun deleteFromTheFormOffersUrungkanOnTheList() {
        vaultWithOneEntry()
        compose.onNodeWithText("GitHub").performTouchInput { swipeLeft() }
        compose.onNodeWithText("Edit entri").assertExists()
        compose.onNodeWithText("Hapus entri").performClick()
        compose.onNodeWithTag(EDITOR_CONFIRM_TAG).performClick()

        compose.waitUntil(5_000) { compose.onAllNodesWithText("GitHub dihapus").fetchSemanticsNodes().isNotEmpty() }
        compose.onNodeWithText("Vault masih kosong").assertExists()
        compose.onNodeWithText("Urungkan").performClick()
        compose.waitUntil(5_000) { compose.onAllNodesWithText("GitHub").fetchSemanticsNodes().isNotEmpty() }
        compose.onNodeWithText("GitHub dihapus").assertDoesNotExist()
    }

    @Test
    fun tapOnASavedEntryCopiesItsPassword() {
        vaultWithOneEntry()
        compose.onNodeWithText("GitHub").performClick()
        compose.waitUntil(5_000) { clips.isNotEmpty() }
        assertEquals(listOf("k7#Qm2vX!pL9"), clips)
        compose.onNodeWithText("Disalin").assertExists()
    }

    private companion object {
        const val DB_NAME = "onboarding-flow-test.db"
    }
}
