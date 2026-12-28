package io.github.andrealfabet.stored.security

import io.github.andrealfabet.stored.crypto.Argon2Params
import io.github.andrealfabet.stored.crypto.FakeKeystoreKeys
import io.github.andrealfabet.stored.crypto.KeyHierarchy
import io.github.andrealfabet.stored.crypto.NanoClock
import io.github.andrealfabet.stored.data.FakeVaultDatabaseFile
import io.github.andrealfabet.stored.data.InMemoryListPrefs
import io.github.andrealfabet.stored.data.InMemorySecurityPrefs
import io.github.andrealfabet.stored.data.KeyBlob
import io.github.andrealfabet.stored.data.KeyBlobRead
import io.github.andrealfabet.stored.data.KeyBlobStore
import io.github.andrealfabet.stored.data.VaultStorage
import io.github.andrealfabet.stored.data.backup.SnapshotStore
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

/** Audit T1, spec 5 ADR-49: a vault set up on a busy device gets its Argon2id cost raised after a PIN unlock. */
class PinRecalibrationTest {
    @get:Rule
    val tmp = TemporaryFolder()

    private val keystore = FakeKeystoreKeys()
    private var calibrated = LOW
    private var calibrations = 0

    /** What every key derivation seems to take: the clock moves by this much on each reading. */
    private var kdfMillis = 200L
    private var nanos = 0L
    private val hierarchy =
        KeyHierarchy(
            keystore,
            calibrate = {
                calibrations++
                onCalibrate()
                calibrated
            },
            clock = NanoClock { nanos.also { nanos += kdfMillis * 1_000_000 } },
        )
    private val blobs by lazy { KeyBlobStore(File(tmp.root, "vault")) }
    private val prefs = InMemorySecurityPrefs()

    /** A locked vault with [LOW] costs; the device would now calibrate to [HIGH]. */
    private suspend fun TestScope.lockedVault(): SessionManager {
        val storage =
            VaultStorage(
                blobs,
                FakeVaultDatabaseFile(),
                keystore,
                prefs,
                InMemoryListPrefs(),
                SnapshotStore(File(tmp.root, "vault")),
            )
        val dispatcher = StandardTestDispatcher(testScheduler)
        val session =
            SessionManager(
                hierarchy,
                storage,
                AttemptLimiter(prefs, FakeMonotonicClock()),
                SessionDispatchers(dispatcher, dispatcher),
                background = this,
            )
        session.start()
        session.createVault(pin())
        session.lock()
        calibrated = HIGH
        calibrations = 0
        return session
    }

    private fun pin(text: String = PIN) = text.toCharArray()

    private fun blob(): KeyBlob = (blobs.read() as KeyBlobRead.Present).blob

    @Test
    fun cheapVaultIsRaisedAfterTheUnlockAndOpensWithTheSamePin() =
        runTest {
            val session = lockedVault()
            val bio = hierarchy.createVault(pin()).pin.outer
            blobs.write(blob().copy(bio = bio))

            assertEquals(UnlockResult.Success, session.unlockWithPin(pin()))
            assertEquals("unlocking does not wait for it", LOW, blob().pin.params)
            val vk = checkNotNull(session.openKeysForTest()).vk.copyOf()
            advanceUntilIdle()

            assertEquals(HIGH, blob().pin.params)
            assertTrue(blob().setupComplete)
            assertArrayEquals("the fingerprint box stays", bio.ciphertext, blob().bio?.ciphertext)
            assertFalse(session.keepsPinForTest())
            assertEquals(SessionState.Unlocked, session.state.value)

            session.lock()
            assertEquals(UnlockResult.Success, session.unlockWithPin(pin()))
            assertArrayEquals(vk, checkNotNull(session.openKeysForTest()).vk)
        }

    @Test
    fun vaultWithinTheTargetIsLeftAlone() =
        runTest {
            val session = lockedVault()
            kdfMillis = 300
            session.unlockWithPin(pin())
            assertFalse(session.keepsPinForTest())
            advanceUntilIdle()
            assertEquals(LOW, blob().pin.params)
            assertEquals(0, calibrations)
        }

    @Test
    fun wrongPinStartsNothing() =
        runTest {
            val session = lockedVault()
            session.unlockWithPin(pin("111111"))
            assertFalse(session.keepsPinForTest())
            advanceUntilIdle()
            assertEquals(0, calibrations)
        }

    @Test
    fun aCalibrationThatIsNotHigherChangesNothing() =
        runTest {
            val session = lockedVault()
            calibrated = LOW
            val before = blob().pin.salt
            session.unlockWithPin(pin())
            advanceUntilIdle()
            assertEquals(1, calibrations)
            assertArrayEquals(before, blob().pin.salt)
            assertFalse(session.keepsPinForTest())
        }

    @Test
    fun lockDropsThePinAtOnceAndNothingIsWritten() =
        runTest {
            val session = lockedVault()
            session.unlockWithPin(pin())
            runCurrent()
            assertTrue(session.keepsPinForTest())
            session.lock()
            assertFalse(session.keepsPinForTest())
            advanceUntilIdle()
            assertEquals(0, calibrations)
            assertEquals(LOW, blob().pin.params)
        }

    @Test
    fun aLockDuringTheCalibrationDiscardsIt() =
        runTest {
            val session = lockedVault()
            session.unlockWithPin(pin())
            onCalibrate = { session.lock() }
            advanceUntilIdle()
            assertEquals(1, calibrations)
            assertEquals(LOW, blob().pin.params)
        }

    @Test
    fun aPinChangedMeanwhileIsKept() =
        runTest {
            val session = lockedVault()
            session.unlockWithPin(pin())
            advanceTimeBy(SessionManager.SETTLE_MILLIS / 2)
            calibrated = LOW
            assertEquals(UnlockResult.Success, session.changePin(pin(), pin("975310")))
            calibrated = HIGH
            advanceUntilIdle()

            assertEquals(LOW, blob().pin.params)
            session.lock()
            assertEquals(UnlockResult.Success, session.unlockWithPin(pin("975310")))
        }

    @Test
    fun aWipeMeanwhileDoesNotBringTheKeyFileBack() =
        runTest {
            val session = lockedVault()
            session.unlockWithPin(pin())
            session.wipeVault()
            advanceUntilIdle()
            assertEquals(KeyBlobRead.Missing, blobs.read())
            assertFalse(keystore.hasPinKey())
        }

    private var onCalibrate: () -> Unit = {}

    private companion object {
        const val PIN = "482913"
        val LOW = Argon2Params(memoryKiB = 256, iterations = 1)
        val HIGH = Argon2Params(memoryKiB = 256, iterations = 2)
    }
}
