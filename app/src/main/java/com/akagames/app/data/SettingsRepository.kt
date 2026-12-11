package com.akagames.app.data

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

enum class ThemeMode { System, Light, Dark }

enum class LibraryLayout { Grid, List }

data class AppSettings(
    val themeMode: ThemeMode = ThemeMode.System,
    val libraryLayout: LibraryLayout = LibraryLayout.Grid,
)

class SettingsRepository(private val dataStore: DataStore<Preferences>) {

    val settings: Flow<AppSettings> = dataStore.data.map { prefs ->
        AppSettings(
            themeMode = prefs[THEME]?.let { enumValueOrNull<ThemeMode>(it) } ?: ThemeMode.System,
            libraryLayout = prefs[LAYOUT]?.let { enumValueOrNull<LibraryLayout>(it) } ?: LibraryLayout.Grid,
        )
    }

    suspend fun setThemeMode(mode: ThemeMode) {
        dataStore.edit { it[THEME] = mode.name }
    }

    suspend fun setLibraryLayout(layout: LibraryLayout) {
        dataStore.edit { it[LAYOUT] = layout.name }
    }

    private companion object {
        val THEME = stringPreferencesKey("theme_mode")
        val LAYOUT = stringPreferencesKey("library_layout")
    }
}

private inline fun <reified T : Enum<T>> enumValueOrNull(name: String): T? =
    enumValues<T>().firstOrNull { it.name == name }
