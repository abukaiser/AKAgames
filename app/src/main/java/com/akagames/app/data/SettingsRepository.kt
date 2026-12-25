package com.akagames.app.data

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.core.stringSetPreferencesKey
import kotlinx.coroutines.flow.Flow
import com.akagames.app.theme.AppFont
import com.akagames.app.theme.ColorTheme
import com.akagames.app.theme.FontSizes
import com.akagames.app.theme.InterfaceStyle
import kotlinx.coroutines.flow.map

enum class ThemeMode { System, Light, Dark }

/** How the home screen lists games: two-column tiles, compact rows, or wide banners. */
enum class LibraryLayout { Grid, List, Banner }

data class AppSettings(
    val themeMode: ThemeMode = ThemeMode.System,
    val libraryLayout: LibraryLayout = LibraryLayout.Grid,
    /** Short vibrations on moves and results. */
    val haptics: Boolean = true,
    /** Ask before Back or Restart discards a round in progress. */
    val confirmLeave: Boolean = true,
    /** Skip animations even if the system allows them. The system's "Remove animations" always applies. */
    val reduceMotion: Boolean = false,
    /** How boxes, cards and the screen behind them are drawn. */
    val interfaceStyle: InterfaceStyle = InterfaceStyle.Flat,
    val colorTheme: ColorTheme = ColorTheme.AkaGames,
    val font: AppFont = AppFont.Inter,
    /** Text size in percent of the phone's own text size; one of [FontSizes.STEPS]. */
    val fontSize: Int = FontSizes.DEFAULT,
    /** When the app opens, ask GitHub once whether there is a newer version. */
    val autoUpdateCheck: Boolean = true,
    /** IDs of the games marked with a heart on the home screen. */
    val favorites: Set<String> = emptySet(),
    /** IDs of the games switched on in Settings > Games > Active Games. Every other game is shown but locked. */
    val activeGames: Set<String> = emptySet(),
)

class SettingsRepository(private val dataStore: DataStore<Preferences>) {

    val settings: Flow<AppSettings> = dataStore.data.map { prefs ->
        AppSettings(
            themeMode = prefs[THEME]?.let { enumValueOrNull<ThemeMode>(it) } ?: ThemeMode.System,
            libraryLayout = prefs[LAYOUT]?.let { enumValueOrNull<LibraryLayout>(it) } ?: LibraryLayout.Grid,
            haptics = prefs[HAPTICS] ?: true,
            confirmLeave = prefs[CONFIRM_LEAVE] ?: true,
            reduceMotion = prefs[REDUCE_MOTION] ?: false,
            interfaceStyle = prefs[STYLE]?.let { enumValueOrNull<InterfaceStyle>(it) } ?: InterfaceStyle.Flat,
            colorTheme = prefs[COLORS]?.let { enumValueOrNull<ColorTheme>(it) } ?: ColorTheme.AkaGames,
            font = prefs[FONT]?.let { enumValueOrNull<AppFont>(it) } ?: AppFont.Inter,
            fontSize = FontSizes.valid(prefs[FONT_SIZE]),
            autoUpdateCheck = prefs[AUTO_UPDATE_CHECK] ?: true,
            favorites = prefs[FAVORITES] ?: emptySet(),
            activeGames = prefs[ACTIVE_GAMES] ?: emptySet(),
        )
    }

    suspend fun setThemeMode(mode: ThemeMode) {
        dataStore.edit { it[THEME] = mode.name }
    }

    suspend fun setLibraryLayout(layout: LibraryLayout) {
        dataStore.edit { it[LAYOUT] = layout.name }
    }

    /** Adds [gameId] to the favorites, or removes it if it is already one. */
    suspend fun toggleFavorite(gameId: String) {
        dataStore.edit { prefs ->
            val current = prefs[FAVORITES] ?: emptySet()
            prefs[FAVORITES] = if (gameId in current) current - gameId else current + gameId
        }
    }

    /** Makes exactly the games in [gameIds] playable. */
    suspend fun setActiveGames(gameIds: Set<String>) {
        dataStore.edit { it[ACTIVE_GAMES] = gameIds }
    }

    /**
     * Unlocks the games in [gameIds] if nothing was ever chosen under Active Games. Once something has
     * been, that choice stands through every update, and this changes nothing.
     */
    suspend fun unlockIfNeverChosen(gameIds: Set<String>) {
        if (gameIds.isEmpty()) return
        dataStore.edit { if (ACTIVE_GAMES !in it) it[ACTIVE_GAMES] = gameIds }
    }

    suspend fun setAutoUpdateCheck(enabled: Boolean) {
        dataStore.edit { it[AUTO_UPDATE_CHECK] = enabled }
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

    suspend fun setInterfaceStyle(style: InterfaceStyle) {
        dataStore.edit { it[STYLE] = style.name }
    }

    suspend fun setColorTheme(theme: ColorTheme) {
        dataStore.edit { it[COLORS] = theme.name }
    }

    suspend fun setFont(font: AppFont) {
        dataStore.edit { it[FONT] = font.name }
    }

    suspend fun setFontSize(percent: Int) {
        dataStore.edit { it[FONT_SIZE] = FontSizes.valid(percent) }
    }

    private companion object {
        val THEME = stringPreferencesKey("theme_mode")
        val LAYOUT = stringPreferencesKey("library_layout")
        val HAPTICS = booleanPreferencesKey("haptics")
        val AUTO_UPDATE_CHECK = booleanPreferencesKey("auto_update_check")
        val CONFIRM_LEAVE = booleanPreferencesKey("confirm_leave")
        val REDUCE_MOTION = booleanPreferencesKey("reduce_motion")
        val STYLE = stringPreferencesKey("interface_style")
        val COLORS = stringPreferencesKey("color_theme")
        val FONT = stringPreferencesKey("font")
        val FONT_SIZE = intPreferencesKey("font_size")
        val FAVORITES = stringSetPreferencesKey("favorite_games")
        val ACTIVE_GAMES = stringSetPreferencesKey("active_games")
    }
}

private inline fun <reified T : Enum<T>> enumValueOrNull(name: String): T? =
    enumValues<T>().firstOrNull { it.name == name }
