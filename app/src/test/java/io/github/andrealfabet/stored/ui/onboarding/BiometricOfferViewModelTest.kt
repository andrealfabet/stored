package io.github.andrealfabet.stored.ui.onboarding

import io.github.andrealfabet.stored.data.KeyBlobRead
import io.github.andrealfabet.stored.security.FakeBiometricGate
import io.github.andrealfabet.stored.security.FakeBiometricGate.Outcome
import io.github.andrealfabet.stored.security.TestVault
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

@OptIn(ExperimentalCoroutinesApi::class)
class BiometricOfferViewModelTest {
    @get:Rule
    val tmp = TemporaryFolder()

    private lateinit var vault: TestVault
    private val gate = FakeBiometricGate()
    private lateinit var vm: BiometricOfferViewModel

    @Before
    fun setUp() {
        Dispatchers.setMain(UnconfinedTestDispatcher())
        vault = TestVault(tmp.newFolder("vault"))
        runBlocking {
            vault.session.start()
            vault.session.createVault("482913".toCharArray())
        }
        vm = BiometricOfferViewModel(vault.session)
    }

    @After
    fun tearDown() = Dispatchers.resetMain()

    private fun bioBlob() = (vault.blobs.read() as KeyBlobRead.Present).blob.bio

    @Test
    fun enableStoresBioBlobAfterPrompt() =
        runBlocking {
            vm.enable(gate::resultFor)
            assertEquals(BiometricOfferState.Finished, vm.state.value)
            assertNotNull(bioBlob())
            assertTrue(vault.keystore.hasBioKey())
            assertTrue(vault.prefs.current().biometricEnabled)
        }

    @Test
    fun cancelDropsTheNewKey() =
        runBlocking {
            gate.next = Outcome.Cancelled
            vm.enable(gate::resultFor)
            assertEquals(BiometricOfferState.Finished, vm.state.value)
            assertNull(bioBlob())
            assertFalse(vault.keystore.hasBioKey())
            assertFalse(vault.prefs.current().biometricEnabled)
        }

    @Test
    fun errorDropsTheNewKey() =
        runBlocking {
            gate.next = Outcome.Failed
            vm.enable(gate::resultFor)
            assertFalse(vault.keystore.hasBioKey())
            assertNull(bioBlob())
        }

    @Test
    fun laterFinishesWithoutPrompt() =
        runBlocking {
            vm.later()
            assertEquals(BiometricOfferState.Finished, vm.state.value)
            assertEquals(0, gate.prompts)
            assertFalse(vault.keystore.hasBioKey())
        }
}
