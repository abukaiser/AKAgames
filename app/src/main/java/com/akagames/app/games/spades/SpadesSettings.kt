package com.akagames.app.games.spades

import com.akagames.app.ui.SoundPrefs

/** How quickly the computer players move and how long a finished trick stays on the table. */
enum class SpadesSpeed(val label: String, val thinkMillis: Long, val trickMillis: Long) {
    Normal("Normal", SpadesViewModel.THINK_MS, SpadesViewModel.TRICK_MS),
    Quick("Quick", 320L, 700L),
}

/** Spades' own options, kept in the game's settings popup. */
data class SpadesSettings(
    val sound: SoundPrefs = SoundPrefs(),
    val speed: SpadesSpeed = SpadesSpeed.Normal,
    val target: Int = SpadesRules.DEFAULT_TARGET,
    val bidHint: Boolean = true,
) {
    companion object {
        const val SPEED = "speed"
        const val TARGET = "target"
        const val BID_HINT = "bidhint"

        fun from(map: Map<String, String>) = SpadesSettings(
            sound = SoundPrefs.from(map),
            speed = SpadesSpeed.entries.firstOrNull { it.name == map[SPEED] } ?: SpadesSpeed.Normal,
            target = map[TARGET]?.toIntOrNull()?.takeIf { it in SpadesRules.TARGETS } ?: SpadesRules.DEFAULT_TARGET,
            bidHint = map[BID_HINT] != "off",
        )
    }
}
