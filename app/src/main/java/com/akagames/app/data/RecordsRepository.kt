package com.akagames.app.data

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

/** Which way a personal best points. */
enum class ScoreDirection {
    HigherIsBetter,
    LowerIsBetter;

    fun isBetter(candidate: Int, current: Int?): Boolean = when {
        current == null -> true
        this == HigherIsBetter -> candidate > current
        else -> candidate < current
    }
}

/** What game screens need from storage; an interface so view models can be tested with a fake. */
interface GameRecordStore {
    /** Stores [value] if it beats the current best. Returns true when it is a new personal best. */
    suspend fun submitResult(gameId: String, value: Int, direction: ScoreDirection): Boolean

    suspend fun markPlayed(gameId: String)

    /** Adds one to a running count stored like a best (e.g. games won). Returns the new count. */
    suspend fun increment(gameId: String): Int
}

class RecordsRepository(private val dataStore: DataStore<Preferences>) : GameRecordStore {

    /** Personal bests keyed by stable game ID. */
    val bests: Flow<Map<String, Int>> = dataStore.data.map { prefs ->
        prefs.asMap().mapNotNull { (key, value) ->
            if (key.name.startsWith(BEST_PREFIX) && value is Int) key.name.removePrefix(BEST_PREFIX) to value else null
        }.toMap()
    }

    val recentGameId: Flow<String?> = dataStore.data.map { it[RECENT] }

    override suspend fun submitResult(gameId: String, value: Int, direction: ScoreDirection): Boolean {
        var improved = false
        dataStore.edit { prefs ->
            val key = bestKey(gameId)
            if (direction.isBetter(value, prefs[key])) {
                prefs[key] = value
                improved = true
            }
        }
        return improved
    }

    override suspend fun markPlayed(gameId: String) {
        dataStore.edit { it[RECENT] = gameId }
    }

    override suspend fun increment(gameId: String): Int {
        var count = 0
        dataStore.edit { prefs ->
            val key = bestKey(gameId)
            count = (prefs[key] ?: 0) + 1
            prefs[key] = count
        }
        return count
    }

    /** Clears personal bests and the recent game. Settings live in a different store and are kept. */
    suspend fun clearAll() {
        dataStore.edit { it.clear() }
    }

    private companion object {
        const val BEST_PREFIX = "best_"
        val RECENT = stringPreferencesKey("recent_game_id")
        fun bestKey(gameId: String) = intPreferencesKey(BEST_PREFIX + gameId)
    }
}
