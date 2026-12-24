package com.akagames.app.games.chess

import kotlin.math.exp
import kotlin.random.Random

/** A move the engine looked at, and what it is worth to the player making it, in hundredths of a pawn. */
data class ScoredMove(val move: ChessMove, val score: Int)

/**
 * How strong the computer is. Stockfish can hold itself back no further than about 1350 Elo, still too strong
 * for a beginner, so the first levels let it look only [depth] moves deep and then choose loosely
 * among what it saw ([looseness], in hundredths of a pawn), with now and then a move at [random].
 * The next ones use Stockfish's own [elo] limit, and the last none at all.
 */
enum class ChessLevel(
    val label: String,
    val note: String,
    val elo: Int? = null,
    val depth: Int? = null,
    val looseness: Double = 0.0,
    val random: Double = 0.0,
    /** The longest it thinks about a move, in milliseconds. */
    val millis: Int,
) {
    Beginner("Beginner", "Still learning: makes plenty of mistakes", depth = 1, looseness = 110.0, random = 0.28, millis = 200),
    Easy("Easy", "Takes what you leave, but plans little", depth = 2, looseness = 65.0, random = 0.08, millis = 200),
    Medium("Medium", "A casual player who still slips up", depth = 3, looseness = 60.0, random = 0.04, millis = 300),
    Hard("Hard", "A good club player", elo = 1750, millis = 400),
    Expert("Expert", "A strong tournament player", elo = 2050, millis = 600),
    Master("Master", "Punishes almost every mistake", elo = 2450, millis = 800),
    Grandmaster("Grandmaster", "Stockfish at full strength", millis = 1_200);

    /** Whether the level chooses for itself among the engine's moves. */
    val picks get() = depth != null

    companion object {
        fun of(name: String?, default: ChessLevel = Easy) = entries.firstOrNull { it.name == name } ?: default

        /** How [level] chooses among [seen]: the better a move, the likelier, less sharply so the looser the level. */
        fun pick(level: ChessLevel, seen: List<ScoredMove>, legal: List<ChessMove>, random: Random): ChessMove? {
            if (legal.isEmpty()) return null
            if (level.random > 0 && random.nextDouble() < level.random) return legal[random.nextInt(legal.size)]
            val best = seen.maxOfOrNull { it.score } ?: return null
            if (level.looseness <= 0) return seen.first { it.score == best }.move
            val weights = seen.map { exp(-(best - it.score).coerceAtMost(3_000) / level.looseness) }
            var at = random.nextDouble() * weights.sum()
            for ((i, w) in weights.withIndex()) { at -= w; if (at <= 0) return seen[i].move }
            return seen.last().move
        }
    }
}
