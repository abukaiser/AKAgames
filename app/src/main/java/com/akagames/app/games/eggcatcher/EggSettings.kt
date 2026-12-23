package com.akagames.app.games.eggcatcher

import com.akagames.app.ui.SoundPrefs

/** How the phone is held: upright with the buttons under the screen, or sideways with them on either side. */
enum class EggHold(val label: String) { Upright("UPRIGHT"), Sideways("SIDEWAYS") }

/** Egg Catcher's own options, kept in the game's settings popup. */
data class EggSettings(
    val sound: SoundPrefs = SoundPrefs(),
    val hold: EggHold = EggHold.Upright,
) {
    companion object {
        const val HOLD = "hold"

        fun from(map: Map<String, String>) = EggSettings(
            sound = SoundPrefs.from(map),
            hold = EggHold.entries.firstOrNull { it.name == map[HOLD] } ?: EggHold.Upright,
        )
    }
}
