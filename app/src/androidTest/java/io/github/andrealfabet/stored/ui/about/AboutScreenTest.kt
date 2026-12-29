package io.github.andrealfabet.stored.ui.about

import android.content.Context
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertHasClickAction
import androidx.compose.ui.test.assertHeightIsAtLeast
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.hasStateDescription
import androidx.compose.ui.test.isHeading
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.unit.dp
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import io.github.andrealfabet.stored.data.EntryRepository
import io.github.andrealfabet.stored.data.OpenDatabase
import io.github.andrealfabet.stored.data.StoredDatabase
import io.github.andrealfabet.stored.security.FakeBiometricGate
import io.github.andrealfabet.stored.security.TestVault
import io.github.andrealfabet.stored.ui.VaultNavHost
import io.github.andrealfabet.stored.ui.VaultServices
import io.github.andrealfabet.stored.ui.a11y.storedComposeRule
import io.github.andrealfabet.stored.ui.designsystem.StoredTheme
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith

/** Task 36.4 through the vault graph, with the licences packed into this APK (REQ-36.6, REQ-35.1, ADR-47). */
@RunWith(AndroidJUnit4::class)
class AboutScreenTest {
    @get:Rule(order = 0)
    val tmp = TemporaryFolder()

    @get:Rule(order = 1)
    val compose = storedComposeRule()

    private val context: Context = ApplicationProvider.getApplicationContext()
    private val licenses = readLicenses(context.assets)
    private lateinit var open: OpenDatabase

    @Before
    fun openAbout() {
        context.deleteDatabase(DB_NAME)
        open = StoredDatabase.open(context, ByteArray(32) { 9 }, DB_NAME)
        val repo = EntryRepository(open.db.entryDao(), fieldKeyCopy = { ByteArray(32) { 3 } })
        val vault = TestVault(tmp.newFolder("vault"))
        val services =
            VaultServices(vault.session, FakeBiometricGate(), vault.prefs, vault.listPrefs, clipboard = {}) { repo }
        compose.setContent { StoredTheme { VaultNavHost(services) } }
        compose.waitUntil(TIMEOUT_MILLIS) {
            compose.onAllNodesWithContentDescription("Pengaturan").fetchSemanticsNodes().isNotEmpty()
        }
        compose.onNodeWithContentDescription("Pengaturan").performClick()
        compose.onNodeWithText("TENTANG").performScrollTo().assert(isHeading())
        compose
            .onNodeWithTag("settings_about")
            .performScrollTo()
            .assertHeightIsAtLeast(48.dp)
            .performClick()
        compose.waitUntil(TIMEOUT_MILLIS) {
            compose.onAllNodesWithText("LISENSI PIHAK KETIGA").fetchSemanticsNodes().isNotEmpty()
        }
    }

    @After
    fun tearDown() {
        open.close()
        context.deleteDatabase(DB_NAME)
    }

    @Test
    fun showsTheVersionAndGoesBackToSettings() {
        val version = installedVersion(context)
        compose.onNodeWithText("Tentang Stored").assert(isHeading())
        compose.onNodeWithText("Versi ${version.name} (${version.code})").assertIsDisplayed()
        compose.onNodeWithContentDescription("Kembali").performClick()
        compose.onNodeWithTag("settings_about").assertExists()
    }

    @Test
    fun everyLicenceHasLibrariesAndText() {
        assertTrue(licenses.isNotEmpty())
        compose.onNodeWithText("LISENSI PIHAK KETIGA").assert(isHeading())
        licenses.forEach { license ->
            assertTrue(license.id, license.libraries.isNotEmpty() && license.text.isNotBlank())
            compose.onNodeWithText(license.title).assert(isHeading())
            license.libraries.forEach { compose.onNodeWithText(it).assertExists() }
        }
    }

    @Test
    fun licenceTextExpandsAndCollapses() {
        val license = licenses.first()
        val toggle = compose.onNodeWithTag(licenseToggleTag(license.id)).performScrollTo()
        toggle
            .assertHasClickAction()
            .assert(SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.Button))
            .assert(hasStateDescription("diciutkan"))
            .assertTextEquals("Lihat teks lisensi")
        assertEquals(0, textNodes(license))

        toggle.performClick()
        toggle.assert(hasStateDescription("diperluas"))
        toggle.assertTextEquals("Sembunyikan teks lisensi")
        assertEquals(1, textNodes(license))

        toggle.performScrollTo().performClick()
        toggle.assert(hasStateDescription("diciutkan"))
        assertEquals(0, textNodes(license))
    }

    private fun textNodes(license: LicenseGroup): Int {
        val nodes = compose.onAllNodesWithTag(licenseTextTag(license.id))
        return nodes.fetchSemanticsNodes().size
    }

    private companion object {
        const val DB_NAME = "stored-about-test.db"
        const val TIMEOUT_MILLIS = 5_000L
    }
}
