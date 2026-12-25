package com.akagames.app.games.ludo

import kotlin.random.Random

/** The computer only ever chooses which token to move; its dice are the same as everyone's. */
enum class LudoLevel(val label: String) { Easy("Easy"), Medium("Medium"), Hard("Hard") }

object LudoAi {
    /** The token to move, for whoever's turn it is. */
    fun choose(state: LudoState, level: LudoLevel, random: Random): Int {
        val movable = state.movable()
        if (movable.size == 1) return movable.first()
        val noise = when (level) { LudoLevel.Easy -> 60.0; LudoLevel.Medium -> 14.0; LudoLevel.Hard -> 0.0 }
        return movable.maxBy { worth(state, it, level) + random.nextDouble() * noise }
    }

    private fun worth(state: LudoState, token: Int, level: LudoLevel): Double {
        val m = state.move(token)
        var w = 0.0
        for (c in m.captured) w += 34 + c.place
        if (m.home) w += 38
        if (m.from == LudoState.YARD) w += 32
        if (m.from in 0..LudoState.LAST && m.to > LudoState.LAST) w += 18
        // Tokens already home or in their lane needn't be hurried.
        if (m.from > LudoState.LAST && !m.home) w -= 6
        w += m.to * 0.12
        if (level != LudoLevel.Easy) {
            val care = if (level == LudoLevel.Hard) 1.0 else 0.5
            w += care * (risk(state, m.seat, m.from) - risk(m.state, m.seat, m.to))
        }
        return w
    }

    /** What standing at [place] may cost: the way it would lose, times the chance of being hit soon. */
    private fun risk(state: LudoState, seat: Int, place: Int): Double {
        val at = LudoState.square(state.colours[seat], place) ?: return 0.0
        if (at in LudoState.SAFE) return 0.0
        if (state.rules.pairsSafe && state.tokens[seat].count { it == place } >= 2) return 0.0
        var chance = 0.0
        for (o in state.colours.indices) if (o != seat && o !in state.finished) for (p in state.tokens[o]) {
            // A token still in its yard comes out on its start, right behind the squares after it.
            val from = LudoState.square(state.colours[o], p.coerceAtLeast(0)) ?: continue
            val gap = Math.floorMod(at - from, LudoState.LOOP)
            if (gap == 0 || p.coerceAtLeast(0) + gap > LudoState.LAST) continue
            val hit = when (gap) { in 1..6 -> 11.0 / 36; in 7..12 -> 4.0 / 36; else -> 0.0 }
            chance += if (p == LudoState.YARD) hit / 5 else hit
        }
        return chance.coerceAtMost(1.0) * (place + 14)
    }
}
