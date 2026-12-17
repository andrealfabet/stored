package io.github.andrealfabet.stored.data

import androidx.room.Database
import androidx.room.RoomDatabase
import io.github.andrealfabet.stored.data.dao.EntryDao
import io.github.andrealfabet.stored.data.entity.EntryEntity
import io.github.andrealfabet.stored.data.entity.EntryVersionEntity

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
}
