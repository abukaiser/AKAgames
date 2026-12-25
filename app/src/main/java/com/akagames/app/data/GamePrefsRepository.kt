package com.akagames.app.data

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map

/**
 * Each game's own options (sound, difficulty, speed…), stored as text under "game.<id>.<key>".
 * Every game parses its own values, with defaults for anything missing.
 */
class GamePrefsRepository(private val dataStore: DataStore<Preferences>) {
    private companion object {
        const val PICTURE = "avatar"
        val PICTURE_GAMES = listOf("spades", "hazari", "carrom", "chess", "ludo")
    }

    fun prefs(gameId: String): Flow<Map<String, String>> {
        val prefix = "game.$gameId."
        return dataStore.data
            .map { prefs ->
                prefs.asMap().entries
                    .filter { it.key.name.startsWith(prefix) }
                    .associate { it.key.name.removePrefix(prefix) to it.value.toString() }
                    .let { own ->
                        // A picture set at one table before they shared it shows at the others too.
                        if (gameId !in PICTURE_GAMES || PICTURE in own) return@let own
                        val picture = PICTURE_GAMES.firstNotNullOfOrNull { id -> prefs[stringPreferencesKey("game.$id.$PICTURE")]?.takeIf(String::isNotEmpty) }
                        if (picture == null) own else own + (PICTURE to picture)
                    }
            }
            .distinctUntilChanged()
    }

    /** The games with options or a saved round of their own. The picture shared by several says nothing about any one. */
    suspend fun gamesInUse(): Set<String> = dataStore.data.first().asMap().keys.mapNotNull { key ->
        val parts = key.name.split('.', limit = 3)
        if (parts.size == 3 && parts[0] == "game" && parts[2] != PICTURE) parts[1] else null
    }.toSet()

    /** Your picture is the same in every game played with friends, so setting it in one sets it in all. */
    suspend fun set(gameId: String, key: String, value: String) {
        val games = if (key == PICTURE && gameId in PICTURE_GAMES) PICTURE_GAMES else listOf(gameId)
        dataStore.edit { prefs -> games.forEach { prefs[stringPreferencesKey("game.$it.$key")] = value } }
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
