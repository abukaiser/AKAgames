package com.akagames.app.data

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

enum class ThemeMode { System, Light, Dark }

enum class LibraryLayout { Grid, List }

data class AppSettings(
    val themeMode: ThemeMode = ThemeMode.System,
    val libraryLayout: LibraryLayout = LibraryLayout.Grid,
    /** Short vibrations on moves and results. */
    val haptics: Boolean = true,
    /** Ask before Back or Restart discards a round in progress. */
    val confirmLeave: Boolean = true,
    /** Skip animations even if the system allows them. The system's "Remove animations" always applies. */
    val reduceMotion: Boolean = false,
)

class SettingsRepository(private val dataStore: DataStore<Preferences>) {

    val settings: Flow<AppSettings> = dataStore.data.map { prefs ->
        AppSettings(
            themeMode = prefs[THEME]?.let { enumValueOrNull<ThemeMode>(it) } ?: ThemeMode.System,
            libraryLayout = prefs[LAYOUT]?.let { enumValueOrNull<LibraryLayout>(it) } ?: LibraryLayout.Grid,
            haptics = prefs[HAPTICS] ?: true,
            confirmLeave = prefs[CONFIRM_LEAVE] ?: true,
            reduceMotion = prefs[REDUCE_MOTION] ?: false,
        )
    }

    suspend fun setThemeMode(mode: ThemeMode) {
        dataStore.edit { it[THEME] = mode.name }
    }

    suspend fun setLibraryLayout(layout: LibraryLayout) {
        dataStore.edit { it[LAYOUT] = layout.name }
    }

    suspend fun setHaptics(enabled: Boolean) {
        dataStore.edit { it[HAPTICS] = enabled }
    }

    suspend fun setConfirmLeave(enabled: Boolean) {
        dataStore.edit { it[CONFIRM_LEAVE] = enabled }
    }

    suspend fun setReduceMotion(enabled: Boolean) {
        dataStore.edit { it[REDUCE_MOTION] = enabled }
    }

    private companion object {
        val THEME = stringPreferencesKey("theme_mode")
        val LAYOUT = stringPreferencesKey("library_layout")
        val HAPTICS = booleanPreferencesKey("haptics")
        val CONFIRM_LEAVE = booleanPreferencesKey("confirm_leave")
        val REDUCE_MOTION = booleanPreferencesKey("reduce_motion")
    }
}

private inline fun <reified T : Enum<T>> enumValueOrNull(name: String): T? =
    enumValues<T>().firstOrNull { it.name == name }
