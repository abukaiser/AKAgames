package com.akagames.app.games.skypatrol

import com.akagames.app.ui.SoundPrefs

/** The player's plane. Looks only; every plane flies and fires the same. */
enum class SkyPlane(val label: String) {
    Falcon("Falcon"),
    Arrow("Arrow"),
    Hornet("Hornet"),
}

/** Sky Patrol's own options, kept in the game's settings popup. */
data class SkySettings(
    val sound: SoundPrefs = SoundPrefs(),
    val difficulty: SkyDifficulty = SkyDifficulty.Normal,
    val plane: SkyPlane = SkyPlane.Falcon,
    val fullScreen: Boolean = false,
) {
    companion object {
        const val DIFFICULTY = "difficulty"
        const val PLANE = "plane"
        const val FULL_SCREEN = "fullscreen"

        fun from(map: Map<String, String>) = SkySettings(
            sound = SoundPrefs.from(map),
            difficulty = SkyDifficulty.entries.firstOrNull { it.name == map[DIFFICULTY] } ?: SkyDifficulty.Normal,
            plane = SkyPlane.entries.firstOrNull { it.name == map[PLANE] } ?: SkyPlane.Falcon,
            fullScreen = map[FULL_SCREEN] == "on",
        )
    }
}
