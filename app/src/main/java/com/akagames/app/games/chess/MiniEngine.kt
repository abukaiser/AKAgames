package com.akagames.app.games.chess

import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlin.random.Random

/**
 * A small chess engine written for the app: alpha-beta search a few moves deep, then captures until things are
 * quiet. It only plays when a phone won't run Stockfish, and is a good deal weaker at the top levels.
 */
object MiniEngine {
    private class OutOfTime : RuntimeException() { override fun fillInStackTrace() = this }

    suspend fun choose(game: ChessGame, level: ChessLevel, millis: Int, random: Random): ChessMove? {
        val legal = game.now.moves
        if (legal.isEmpty()) return null
        val until = System.nanoTime() + millis * 1_000_000L
        val most = level.depth ?: when (level) { ChessLevel.Hard -> 3; ChessLevel.Expert -> 4; else -> 12 }
        var seen = legal.map { ScoredMove(it, 0) }
        for (depth in 1..most) {
            currentCoroutineContext().ensureActive()
            val next = ArrayList<ScoredMove>()
            try {
                for (m in seen.sortedByDescending { it.score }) {
                    // Every move needs its own true score when the level chooses among them.
                    val floor = if (level.picks) -INF else next.maxOfOrNull { it.score } ?: -INF
                    val after = game.now.after(m.move)
                    val repeats = game.positions.count { it.key == after.key } >= 2
                    next += ScoredMove(m.move, if (repeats) 0 else -search(after, depth - 1, -INF, -floor, 1, if (depth == 1) Long.MAX_VALUE else until))
                }
            } catch (_: OutOfTime) {
                break
            }
            seen = next
            if (seen.maxOf { it.score } > Stockfish.MATE - 100) break
        }
        return if (level.picks) ChessLevel.pick(level, seen, legal, random) else seen.maxByOrNull { it.score }?.move
    }

    private fun search(p: ChessPosition, depth: Int, low: Int, high: Int, ply: Int, until: Long): Int {
        if (System.nanoTime() > until) throw OutOfTime()
        val moves = p.moves
        if (moves.isEmpty()) return if (p.check != null) -Stockfish.MATE + ply else 0
        if (p.isDead || p.quiet >= 100) return 0
        var best = low
        if (depth <= 0) {
            val still = worth(p)
            if (still >= high) return high
            best = maxOf(best, still)
        }
        for (m in moves.filter { depth > 0 || p.captured(it) != null }.sortedByDescending { order(p, it) }) {
            val score = -search(p.after(m), depth - 1, -high, -best, ply + 1, until)
            if (score >= high) return high
            if (score > best) best = score
        }
        return best
    }

    /** Good captures first: the most valuable victim, taken by the least valuable piece. */
    private fun order(p: ChessPosition, m: ChessMove): Int =
        (p.captured(m)?.let { it.value * 16 - (p.kind(m.from)?.value ?: 0) + 100 } ?: 0) + (m.promotion?.value ?: 0) * 16

    private val WORTH = intArrayOf(0, 100, 320, 330, 500, 900, 0)

    /** What the position is worth to whoever is to move: pieces, and pieces on useful squares. */
    internal fun worth(p: ChessPosition): Int {
        var total = 0
        var heavy = 0
        for (sq in 0 until 64) { val c = kotlin.math.abs(p.at(sq)); if (c in 2..5) heavy += WORTH[c] }
        val late = heavy < 2_600
        for (sq in 0 until 64) {
            val code = p.at(sq)
            if (code == 0) continue
            val f = sq % 8
            val r = if (code > 0) sq / 8 else 7 - sq / 8
            // 0 on the edge, 3 in the middle.
            val centre = minOf(minOf(f, 7 - f), minOf(r, 7 - r))
            val c = kotlin.math.abs(code)
            val place = when (PieceKind.of(c)!!) {
                PieceKind.Pawn -> (if (late) r * 9 else r * 3) + (if (f in 3..4 && r in 3..4) 22 else 0)
                PieceKind.Knight -> centre * 13 - 22
                PieceKind.Bishop -> centre * 7 - (if (r == 0) 12 else 0)
                PieceKind.Rook -> if (r == 6) 22 else if (f in 3..4) 8 else 0
                PieceKind.Queen -> centre * 3
                PieceKind.King -> if (late) centre * 12 else if (r == 0 && f != 3 && f != 4) 26 else -r * 18
            }
            total += (WORTH[c] + place) * if (code > 0) 1 else -1
        }
        return if (p.turn == ChessSide.White) total else -total
    }

    private const val INF = 100_000
}
