package io.github.andrealfabet.stored.data

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStoreFile
import io.github.andrealfabet.stored.domain.SortMode
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import java.io.File

/**
 * Non-secret list preferences (spec 2 design.md section 5): the chosen [SortMode] (REQ-18.4). Erased with the
 * vault by [VaultStorage.eraseAll].
 */
interface ListPrefs {
    val sortMode: Flow<SortMode>

    suspend fun currentSortMode(): SortMode = sortMode.first()

    suspend fun setSortMode(mode: SortMode)

    suspend fun clear()
}

/** [ListPrefs] on Preferences DataStore, file `list_prefs`. */
class DataStoreListPrefs(
    private val store: DataStore<Preferences>,
) : ListPrefs {
    override val sortMode: Flow<SortMode> =
        store.data.map { prefs ->
            prefs[SORT_MODE]?.let { name -> SortMode.entries.firstOrNull { it.name == name } } ?: SortMode.DEFAULT
        }

    override suspend fun setSortMode(mode: SortMode) {
        store.edit { it[SORT_MODE] = mode.name }
    }

    override suspend fun clear() {
        store.edit { it.clear() }
    }

    companion object {
        const val NAME = "list_prefs"

        private val SORT_MODE = stringPreferencesKey("sortMode")

        /** Exactly one instance per file may exist in a process; the app container owns it. */
        fun create(
            file: File,
            scope: CoroutineScope = CoroutineScope(Dispatchers.IO + SupervisorJob()),
        ) = DataStoreListPrefs(PreferenceDataStoreFactory.create(scope = scope, produceFile = { file }))

        fun forContext(context: Context) = create(context.preferencesDataStoreFile(NAME))
    }
}
