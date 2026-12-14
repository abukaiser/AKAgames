package com.akagames.app.data

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map

/**
 * Each game's own options (sound, difficulty, speed…), stored as text under "game.<id>.<key>".
 * Every game parses its own values, with defaults for anything missing.
 */
class GamePrefsRepository(private val dataStore: DataStore<Preferences>) {

    fun prefs(gameId: String): Flow<Map<String, String>> {
        val prefix = "game.$gameId."
        return dataStore.data
            .map { prefs ->
                prefs.asMap().entries
                    .filter { it.key.name.startsWith(prefix) }
                    .associate { it.key.name.removePrefix(prefix) to it.value.toString() }
            }
            .distinctUntilChanged()
    }

    suspend fun set(gameId: String, key: String, value: String) {
        dataStore.edit { it[stringPreferencesKey("game.$gameId.$key")] = value }
    }

    /** Removes [keys], in one write. */
    suspend fun remove(gameId: String, vararg keys: String) {
        dataStore.edit { prefs -> keys.forEach { prefs.remove(stringPreferencesKey("game.$gameId.$it")) } }
    }

    /** Several values in one write, so readers never see half of them. */
    suspend fun setAll(gameId: String, values: Map<String, String>) {
        dataStore.edit { prefs -> values.forEach { (k, v) -> prefs[stringPreferencesKey("game.$gameId.$k")] = v } }
    }
}
