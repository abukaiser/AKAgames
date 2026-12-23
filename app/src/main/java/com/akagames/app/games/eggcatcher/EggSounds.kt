package com.akagames.app.games.eggcatcher

import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.remember
import com.akagames.app.sound.Sfx
import com.akagames.app.ui.GameHaptics
import com.akagames.app.ui.GameSound

/** The sounds for what happened between two frames. A new round (time went back) is silent. */
internal fun eggSounds(before: EggState, after: EggState): List<Sfx> = buildList {
    if (after.time < before.time || after.mode != before.mode) return@buildList
    if (after.moves > before.moves) add(Sfx.EggPress)
    if (after.isOver && !before.isOver) {
        add(Sfx.EggBreak)
        add(Sfx.EggOver)
        return@buildList
    }
    if (after.misses > before.misses) add(Sfx.EggBreak)
    if (after.milestones > before.milestones) add(Sfx.EggMilestone)
    else if (after.score > before.score) add(Sfx.EggCatch)
    else if (after.rolls > before.rolls) add(Sfx.EggRoll)
}

@Composable
internal fun EggSoundEffects(game: EggState, sound: GameSound, haptics: GameHaptics) {
    val last = remember { arrayOfNulls<EggState>(1) }
    SideEffect {
        val before = last[0]
        last[0] = game
        if (before != null && before !== game) {
            eggSounds(before, game).forEach(sound::play)
            if (game.isOver && !before.isOver) haptics.result()
            else if (game.misses > before.misses && game.time >= before.time) haptics.tick()
        }
    }
}
