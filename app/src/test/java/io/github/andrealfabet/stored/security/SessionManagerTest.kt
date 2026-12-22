package io.github.andrealfabet.stored.security

import io.github.andrealfabet.stored.crypto.Argon2Params
import io.github.andrealfabet.stored.crypto.FakeKeystoreKeys
import io.github.andrealfabet.stored.crypto.KeyHierarchy
import io.github.andrealfabet.stored.data.FakeVaultDatabaseFile
import io.github.andrealfabet.stored.data.InMemoryListPrefs
import io.github.andrealfabet.stored.data.InMemorySecurityPrefs
import io.github.andrealfabet.stored.data.KeyBlob
import io.github.andrealfabet.stored.data.KeyBlobRead
import io.github.andrealfabet.stored.data.KeyBlobStore
import io.github.andrealfabet.stored.data.VaultStorage
import io.github.andrealfabet.stored.data.backup.SnapshotStore
import io.github.andrealfabet.stored.domain.SortMode
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import java.io.IOException

class SessionManagerTest {
    @get:Rule
    val tmp = TemporaryFolder()

    private val keystore = FakeKeystoreKeys()
    private val hierarchy = KeyHierarchy(keystore, calibrate = { Argon2Params(memoryKiB = 256, iterations = 1) })
    private val blobs by lazy { KeyBlobStore(File(tmp.root, "vault")) }
    private val database = FakeVaultDatabaseFile()
    private val prefs = InMemorySecurityPrefs()
    private val clock = FakeMonotonicClock()
    private val limiter = AttemptLimiter(prefs, clock)
    private val listPrefs = InMemoryListPrefs()
    private val snapshots by lazy { SnapshotStore(File(tmp.root, "vault")) }
    private val storage by lazy { VaultStorage(blobs, database, keystore, prefs, listPrefs, snapshots) }
    private val unconfined = SessionDispatchers(Dispatchers.Unconfined, Dispatchers.Unconfined)

    private fun newSession() = SessionManager(hierarchy, storage, limiter, unconfined)

    private fun pin(text: String = "482913") = text.toCharArray()

    private suspend fun lockedVault(): SessionManager {
        val session = newSession()
        session.start()
        session.createVault(pin())
        session.lock()
        return session
    }

    @Test
    fun processStartsLocked() {
        assertEquals(SessionState.Locked, newSession().state.value)
    }

    @Test
    fun startWithoutVaultGoesToOnboarding() =
        runBlocking {
            val session = newSession()
            session.start()
            assertEquals(SessionState.NoVault, session.state.value)
        }

    @Test
    fun createVaultUnlocksAndMarksSetupLast() =
        runBlocking {
            val session = newSession()
            session.start()
            val typed = pin()
            session.createVault(typed)
            assertEquals(SessionState.Unlocked, session.state.value)
            assertTrue(typed.all { it == '\u0000' })
            val read = blobs.read() as KeyBlobRead.Present
            assertTrue(read.blob.setupComplete)
            assertTrue(database.exists)
            assertEquals(1, database.openHandles)
        }

    @Test
    fun pinLengthIsPublishedForTheLockScreen() =
        runBlocking {
            val session = newSession()
            session.start()
            assertNull("no vault yet", session.pinLength())
            session.createVault(pin("48291375"))
            session.lock()
            assertEquals(8, session.pinLength())
        }

    @Test
    fun interruptedSetupIsCleanedOnNextStart() =
        runBlocking {
            // What a process killed before the marker leaves: keys.json without setupComplete, a database and keys.
            val created = hierarchy.createVault(pin())
            blobs.write(KeyBlob(setupComplete = false, pin = created.pin))
            database.createLeftover()
            prefs.update { it.copy(failedAttempts = 2) }
            assertTrue(keystore.hasPinKey())

            val session = newSession()
            session.start()

            assertEquals(SessionState.NoVault, session.state.value)
            assertEquals(KeyBlobRead.Missing, blobs.read())
            assertFalse(database.exists)
            assertFalse(keystore.hasPinKey())
            assertEquals(0, prefs.current().failedAttempts)
        }

    @Test
    fun failedSetupErasesEverything() =
        runBlocking {
            val session = newSession()
            session.start()
            database.failNextOpen = IOException("disk full")
            runCatching { session.createVault(pin()) }
            assertEquals(SessionState.NoVault, session.state.value)
            assertEquals(KeyBlobRead.Missing, blobs.read())
            assertFalse(keystore.hasPinKey())
        }

    @Test
    fun startWithFinishedVaultIsLocked() =
        runBlocking {
            lockedVault()
            val restarted = newSession()
            restarted.start()
            assertEquals(SessionState.Locked, restarted.state.value)
        }

    @Test
    fun corruptKeysFileIsNotTakenForNoVault() =
        runBlocking {
            lockedVault()
            File(tmp.root, "vault/keys.json").writeText("{ not json")
            val restarted = newSession()
            restarted.start()
            assertEquals(SessionState.Locked, restarted.state.value)
            assertEquals(UnlockResult.Unavailable, restarted.unlockWithPin(pin()))
            assertTrue(database.exists)
        }

    @Test
    fun correctPinUnlocksAndResetsCount() =
        runBlocking {
            val session = lockedVault()
            session.unlockWithPin(pin("000000"))
            val typed = pin()
            assertEquals(UnlockResult.Success, session.unlockWithPin(typed))
            assertEquals(SessionState.Unlocked, session.state.value)
            assertEquals(0, prefs.current().failedAttempts)
            assertTrue(typed.all { it == '\u0000' })
        }

    @Test
    fun wrongPinCountsAndCoolsDown() =
        runBlocking {
            val session = lockedVault()
            assertEquals(UnlockResult.WrongPin(2), session.unlockWithPin(pin("000000")))
            assertEquals(UnlockResult.WrongPin(1), session.unlockWithPin(pin("000000")))
            assertEquals(UnlockResult.Cooldown(30_000, 3), session.unlockWithPin(pin("000000")))
            // During the cooldown even the right PIN is not tried.
            assertEquals(UnlockResult.Cooldown(30_000, 3), session.unlockWithPin(pin()))
            assertEquals(SessionState.Locked, session.state.value)
            clock.advance(30_000)
            assertEquals(UnlockResult.Success, session.unlockWithPin(pin()))
        }

    @Test
    fun tenthWrongPinWipesWhenOptionIsOn() =
        runBlocking {
            val session = lockedVault()
            prefs.update { it.copy(wipeAfterTenEnabled = true) }
            var last: UnlockResult = UnlockResult.Unavailable
            repeat(10) {
                val status = limiter.status()
                if (status is AttemptStatus.Cooldown) clock.advance(status.remainingMillis)
                last = session.unlockWithPin(pin("000000"))
            }
            assertEquals(UnlockResult.Wiped, last)
            assertEquals(SessionState.NoVault, session.state.value)
            assertEquals(KeyBlobRead.Missing, blobs.read())
            assertFalse(database.exists)
            assertFalse(keystore.hasPinKey())
        }

    @Test
    fun lockZeroesKeysAndClosesDatabase() =
        runBlocking {
            val session = newSession()
            session.start()
            session.createVault(pin())
            val keys = session.openKeysForTest()!!
            val dbKey = database.lastKey!!
            session.lock()
            assertEquals(SessionState.Locked, session.state.value)
            assertEquals(0, database.openHandles)
            assertNull(session.openKeysForTest())
            for (bytes in listOf(keys.vk, keys.dbKey, keys.fieldKey, dbKey)) {
                assertTrue(bytes.all { it == 0.toByte() })
            }
        }

    // Task 18.2: fieldKeyCopy and purge of soft-deleted entries (spec 2 ADR-15, ADR-18, REQ-16.7).

    @Test
    fun fieldKeyCopyIsNullWhileLocked() =
        runBlocking {
            val session = lockedVault()
            assertNull(session.fieldKeyCopy())
        }

    @Test
    fun fieldKeyCopyMatchesAndSurvivesLock() =
        runBlocking {
            val session = openVault()
            val copy = session.fieldKeyCopy()!!
            val keys = session.openKeysForTest()!!
            assertTrue(copy.contentEquals(keys.fieldKey))
            assertFalse(copy === keys.fieldKey)
            val expected = copy.copyOf()
            session.lock()
            assertTrue(keys.fieldKey.all { it == 0.toByte() })
            assertTrue(copy.contentEquals(expected))
        }

    @Test
    fun lockPurgesBeforeClosing() =
        runBlocking {
            val session = openVault()
            database.events.clear()
            session.lock()
            assertEquals(listOf("purge", "close"), database.events)
        }

    @Test
    fun unlockPurgesAfterOpening() =
        runBlocking {
            val session = lockedVault()
            database.events.clear()
            assertEquals(UnlockResult.Success, session.unlockWithPin(pin()))
            assertEquals(listOf("purge"), database.events)
        }

    @Test
    fun failedPurgeDoesNotBlockLockOrUnlock() =
        runBlocking {
            val session = openVault()
            database.failPurge = IllegalStateException("disk")
            session.lock()
            assertEquals(SessionState.Locked, session.state.value)
            assertEquals(0, database.openHandles)
            assertEquals(UnlockResult.Success, session.unlockWithPin(pin()))
            assertEquals(SessionState.Unlocked, session.state.value)
        }

    @Test
    fun biometricUnlockWorksAndItsFailuresAreNotCounted() =
        runBlocking {
            val session = newSession()
            session.start()
            session.createVault(pin())
            session.enableBiometric(session.biometricEnrollCipher())
            assertTrue(prefs.current().biometricEnabled)
            session.lock()

            session.unlockWithPin(pin("000000"))
            // A cipher for some other box fails the tag, like a failed or swapped authentication would.
            val wrongCipher = keystore.bioDecryptCipher(ByteArray(12))
            assertEquals(UnlockResult.Unavailable, session.unlockWithBiometric(wrongCipher))
            assertEquals(1, prefs.current().failedAttempts)

            assertEquals(UnlockResult.Success, session.unlockWithBiometric(session.biometricUnlockCipher()!!))
            assertEquals(0, prefs.current().failedAttempts)
        }

    @Test
    fun disableBiometricDropsKeyAndBlob() =
        runBlocking {
            val session = newSession()
            session.start()
            session.createVault(pin())
            session.enableBiometric(session.biometricEnrollCipher())
            session.disableBiometric()
            assertFalse(keystore.hasBioKey())
            assertNull((blobs.read() as KeyBlobRead.Present).blob.bio)
            assertNull(session.biometricUnlockCipher())
            assertFalse(prefs.current().biometricEnabled)
        }

    @Test
    fun wipeVaultReturnsToOnboarding() =
        runBlocking {
            val session = newSession()
            session.start()
            session.createVault(pin())
            prefs.update { it.copy(wipeAfterTenEnabled = true) }
            listPrefs.setSortMode(SortMode.MANUAL)
            session.wipeVault()
            assertEquals(SessionState.NoVault, session.state.value)
            assertEquals(KeyBlobRead.Missing, blobs.read())
            assertFalse(database.exists)
            assertFalse(prefs.current().wipeAfterTenEnabled)
            assertEquals(SortMode.DEFAULT, listPrefs.currentSortMode())
            val restarted = newSession()
            restarted.start()
            assertEquals(SessionState.NoVault, restarted.state.value)
        }

    // Task 13.2: Ganti PIN (REQ-9.2, REQ-9.3).

    private suspend fun openVault(): SessionManager {
        val session = newSession()
        session.start()
        session.createVault(pin())
        return session
    }

    @Test
    fun verifyPinCountsWrongPinsAndResetsOnRightOne() =
        runBlocking {
            val session = openVault()
            assertEquals(UnlockResult.WrongPin(2), session.verifyPin(pin("000000")))
            assertEquals(1, prefs.current().failedAttempts)
            val typed = pin()
            assertEquals(UnlockResult.Success, session.verifyPin(typed))
            assertTrue(typed.all { it == '\u0000' })
            assertEquals(0, prefs.current().failedAttempts)
            assertEquals(SessionState.Unlocked, session.state.value)
        }

    @Test
    fun verifyPinCoolsDownLikeTheLockScreen() =
        runBlocking {
            val session = openVault()
            repeat(2) { session.verifyPin(pin("000000")) }
            assertEquals(UnlockResult.Cooldown(30_000, 3), session.verifyPin(pin("000000")))
            assertEquals("not tried during a cooldown", UnlockResult.Cooldown(30_000, 3), session.verifyPin(pin()))
        }

    @Test
    fun changePinRewrapsWithoutTouchingTheDatabase() =
        runBlocking {
            val session = openVault()
            val dbKey = session.openKeysForTest()!!.dbKey.copyOf()
            val bioBefore = (blobs.read() as KeyBlobRead.Present).blob.bio
            val old = pin()
            val fresh = pin("90817263")
            assertEquals(UnlockResult.Success, session.changePin(old, fresh))
            assertTrue(old.all { it == '\u0000' } && fresh.all { it == '\u0000' })
            val blob = (blobs.read() as KeyBlobRead.Present).blob
            assertEquals("REQ-5.11", 8, blob.pin.length)
            assertEquals(bioBefore, blob.bio)

            session.lock()
            assertTrue(session.unlockWithPin(pin()) is UnlockResult.WrongPin)
            assertEquals(UnlockResult.Success, session.unlockWithPin(pin("90817263")))
            assertTrue(dbKey.contentEquals(session.openKeysForTest()!!.dbKey))
        }

    @Test
    fun changePinWithWrongOldPinIsCountedAndChangesNothing() =
        runBlocking {
            val session = openVault()
            val before =
                (blobs.read() as KeyBlobRead.Present)
                    .blob.pin.salt
                    .copyOf()
            assertEquals(UnlockResult.WrongPin(2), session.changePin(pin("000000"), pin("90817263")))
            assertEquals(1, prefs.current().failedAttempts)
            assertTrue(before.contentEquals((blobs.read() as KeyBlobRead.Present).blob.pin.salt))
        }

    @Test
    fun matchesPinFindsThePinWithoutCountingAFailure() =
        runBlocking {
            val session = newSession()
            session.start()
            session.createVault(pin())
            prefs.update { it.copy(failedAttempts = 2) }

            val candidate = pin()
            assertTrue(session.matchesPin(candidate))
            assertTrue("candidate wiped", candidate.all { it == '\u0000' })
            assertFalse(session.matchesPin(pin("482914")))
            // Neither the match nor the miss touched the attempt count, and the vault stayed open.
            assertEquals(2, prefs.current().failedAttempts)
            assertEquals(SessionState.Unlocked, session.state.value)
        }

    @Test
    fun matchesPinSkipsTheKdfForWhatCannotBeThePin() =
        runBlocking {
            val session = newSession()
            session.start()
            session.createVault(pin())
            val before = keystore.pinOperations
            assertFalse(session.matchesPin("backup-rahasia".toCharArray()))
            assertFalse(session.matchesPin("4829130".toCharArray()))
            assertFalse(session.matchesPin("48291a".toCharArray()))
            assertEquals("no key was opened", before, keystore.pinOperations)
        }
}
