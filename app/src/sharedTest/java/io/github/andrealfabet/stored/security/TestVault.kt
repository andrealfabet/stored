package io.github.andrealfabet.stored.security

import io.github.andrealfabet.stored.crypto.Argon2Params
import io.github.andrealfabet.stored.crypto.FakeKeystoreKeys
import io.github.andrealfabet.stored.crypto.KeyHierarchy
import io.github.andrealfabet.stored.data.FakeVaultDatabaseFile
import io.github.andrealfabet.stored.data.InMemoryListPrefs
import io.github.andrealfabet.stored.data.InMemorySecurityPrefs
import io.github.andrealfabet.stored.data.KeyBlobStore
import io.github.andrealfabet.stored.data.VaultStorage
import io.github.andrealfabet.stored.data.backup.SnapshotStore
import kotlinx.coroutines.Dispatchers
import java.io.File

/** A real [SessionManager] over fakes (Keystore, database, prefs) and a cheap KDF, for UI and ViewModel tests. */
class TestVault(
    blobDirectory: File,
) {
    val keystore = FakeKeystoreKeys()
    val database = FakeVaultDatabaseFile()
    val prefs = InMemorySecurityPrefs()
    val clock = FakeMonotonicClock()
    val blobs = KeyBlobStore(blobDirectory)
    val listPrefs = InMemoryListPrefs()
    val snapshots = SnapshotStore(blobDirectory)
    val storage = VaultStorage(blobs, database, keystore, prefs, listPrefs, snapshots)
    val session =
        SessionManager(
            KeyHierarchy(keystore, calibrate = { Argon2Params(memoryKiB = 256, iterations = 1) }),
            storage,
            AttemptLimiter(prefs, clock),
            SessionDispatchers(Dispatchers.Unconfined, Dispatchers.Unconfined),
        )
}
