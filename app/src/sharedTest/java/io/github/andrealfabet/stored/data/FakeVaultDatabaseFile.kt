package io.github.andrealfabet.stored.data

/**
 * [VaultDatabaseFile] without Room, for JVM tests. Remembers the key it was opened with (the same array, so
 * tests can see it zeroed) and whether the handle is still open.
 */
class FakeVaultDatabaseFile : VaultDatabaseFile {
    var exists = false
        private set
    var openHandles = 0
        private set
    var lastKey: ByteArray? = null
        private set
    var failNextOpen: Exception? = null

    override fun open(dbKey: ByteArray): OpenVaultDatabase {
        failNextOpen?.let {
            failNextOpen = null
            throw it
        }
        exists = true
        lastKey = dbKey
        openHandles++
        return object : OpenVaultDatabase {
            private var closed = false
            override val db: StoredDatabase get() = error("No Room database in JVM tests")

            override fun close() {
                if (!closed) openHandles--
                closed = true
            }
        }
    }

    override fun delete() {
        exists = false
    }

    /** What an interrupted setup leaves: a database file on disk. */
    fun createLeftover() {
        exists = true
    }
}
