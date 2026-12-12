package com.akagames.app.games.skypatrol

import com.akagames.app.ui.SoundPrefs

/** The player's plane. Looks only; every plane flies and fires the same. */
enum class SkyPlane(val label: String) {
    Falcon("Falcon"),
    Arrow("Arrow"),
    Hornet("Hornet"),
}

/** How the plane is flown: by dragging a finger, or by tilting the phone (dragging still works). */
enum class SkyControls(val label: String) { Touch("TOUCH"), Tilt("TILT") }

/** How far the plane moves for a given tilt. */
enum class TiltSpeed(val label: String, val unitsPerTilt: Float) {
    Low("Low", 16f),
    Medium("Medium", 25f),
    High("High", 36f),
}

/** Sky Patrol's own options, kept in the game's settings popup. */
data class SkySettings(
    val sound: SoundPrefs = SoundPrefs(),
    val difficulty: SkyDifficulty = SkyDifficulty.Normal,
    val plane: SkyPlane = SkyPlane.Falcon,
    val fullScreen: Boolean = false,
    val controls: SkyControls = SkyControls.Touch,
    val tiltSpeed: TiltSpeed = TiltSpeed.Medium,
) {
    companion object {
        const val DIFFICULTY = "difficulty"
        const val PLANE = "plane"
        const val FULL_SCREEN = "fullscreen"
        const val CONTROLS = "controls"
        const val TILT_SPEED = "tiltspeed"

        fun from(map: Map<String, String>) = SkySettings(
            sound = SoundPrefs.from(map),
            difficulty = SkyDifficulty.entries.firstOrNull { it.name == map[DIFFICULTY] } ?: SkyDifficulty.Normal,
            plane = SkyPlane.entries.firstOrNull { it.name == map[PLANE] } ?: SkyPlane.Falcon,
            fullScreen = map[FULL_SCREEN] == "on",
            controls = SkyControls.entries.firstOrNull { it.name == map[CONTROLS] } ?: SkyControls.Touch,
            tiltSpeed = TiltSpeed.entries.firstOrNull { it.name == map[TILT_SPEED] } ?: TiltSpeed.Medium,
        )
    }
}
