package io.github.andrealfabet.stored.data

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import io.github.andrealfabet.stored.data.dao.EntryDao
import io.github.andrealfabet.stored.data.entity.EntryEntity
import io.github.andrealfabet.stored.data.entity.EntryVersionEntity
import net.zetetic.database.sqlcipher.SupportOpenHelperFactory

/**
 * Vault database, schema version 1 (REQ-5.8). The schema JSON in app/schemas is committed; any later
 * change needs an explicit Migration or AutoMigration with a MigrationTestHelper test.
 */
@Database(
    entities = [EntryEntity::class, EntryVersionEntity::class],
    version = 1,
    exportSchema = true,
)
abstract class StoredDatabase : RoomDatabase() {
    abstract fun entryDao(): EntryDao

    companion object {
        const val NAME = "stored.db"
        private const val KEY_BYTES = 32
        private const val BYTE_MASK = 0xff
        private const val NIBBLE_BITS = 4
        private const val NIBBLE_MASK = 0x0f

        /**
         * Opens (or creates) the database encrypted by SQLCipher with [dbKey] as a raw 256-bit key
         * (REQ-5.7, ADR-4). The connection is opened here, so a wrong key fails now with an SQLiteException
         * instead of on first query. [dbKey] is not kept; the caller wipes it as usual.
         */
        fun open(
            context: Context,
            dbKey: ByteArray,
            name: String = NAME,
        ): OpenDatabase {
            require(dbKey.size == KEY_BYTES) { "dbKey must be $KEY_BYTES bytes" }
            val keySpec = rawKeySpec(dbKey)
            val db =
                Room
                    .databaseBuilder(context, StoredDatabase::class.java, name)
                    .openHelperFactory(SupportOpenHelperFactory(keySpec))
                    .build()
            try {
                db.openHelper.writableDatabase
            } catch (
                @Suppress("TooGenericExceptionCaught") e: Exception,
            ) {
                db.close()
                keySpec.fill(0)
                throw e
            }
            return OpenDatabase(db, keySpec)
        }

        /**
         * SQLCipher's raw key syntax `x'<64 hex>'`: the key is used as is, skipping SQLCipher's own PBKDF2
         * (dbKey already comes from HKDF, so a second KDF would only slow unlock).
         */
        internal fun rawKeySpec(key: ByteArray): ByteArray {
            val hex = "0123456789abcdef"
            val out = ByteArray(2 + key.size * 2 + 1)
            out[0] = 'x'.code.toByte()
            out[1] = '\''.code.toByte()
            var pos = 2
            for (b in key) {
                val v = b.toInt() and BYTE_MASK
                out[pos++] = hex[v ushr NIBBLE_BITS].code.toByte()
                out[pos++] = hex[v and NIBBLE_MASK].code.toByte()
            }
            out[pos] = '\''.code.toByte()
            return out
        }
    }
}

/**
 * An open vault database. SQLCipher keeps the key bytes it was given for later connections, so they live
 * exactly as long as this object: [close] closes the database and then zeroes them (ADR-4, REQ-6.4).
 */
class OpenDatabase internal constructor(
    override val db: StoredDatabase,
    private val keySpec: ByteArray,
) : OpenVaultDatabase {
    /**
     * Raw SQL on the open connection, not a DAO call: Room refuses DAO work on the main thread, and lock can run
     * there. Versions are deleted explicitly instead of relying on the foreign key's ON DELETE CASCADE.
     */
    override fun purgeSoftDeleted() {
        val sql = db.openHelper.writableDatabase
        sql.beginTransaction()
        try {
            sql.execSQL(PURGE_VERSIONS)
            sql.execSQL(PURGE_ENTRIES)
            sql.setTransactionSuccessful()
        } finally {
            sql.endTransaction()
        }
    }

    override fun close() {
        db.close()
        keySpec.fill(0)
    }
}

private const val PURGE_VERSIONS =
    "DELETE FROM entry_versions WHERE entry_id IN (SELECT id FROM entries WHERE deleted_at IS NOT NULL)"
private const val PURGE_ENTRIES = "DELETE FROM entries WHERE deleted_at IS NOT NULL"
