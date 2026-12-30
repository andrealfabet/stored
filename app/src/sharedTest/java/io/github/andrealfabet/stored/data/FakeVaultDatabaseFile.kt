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

    /** Every purge and close, in order, as "purge" / "close", so tests can check purge runs before close. */
    val events = mutableListOf<String>()

    /** Thrown by every purge while set. */
    var failPurge: Exception? = null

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

            override fun purgeSoftDeleted() {
                check(!closed) { "Purge after close" }
                events += "purge"
                failPurge?.let { throw it }
            }

            override fun close() {
                if (!closed) openHandles--
                closed = true
                events += "close"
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
