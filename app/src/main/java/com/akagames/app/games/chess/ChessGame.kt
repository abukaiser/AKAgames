package com.akagames.app.games.chess

import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

/** Why a game ended. */
enum class EndReason(val label: String, val isDraw: Boolean = false) {
    Checkmate("Checkmate"), Resignation("Resignation"), Timeout("Time out"), Abandoned("Left the game"),
    Stalemate("Stalemate", true), Material("Not enough pieces to win", true), Repetition("Threefold repetition", true),
    FiftyMoves("Fifty-move rule", true), Agreement("Draw agreed", true), TimeoutDraw("Time out, but no pieces to win with", true),
}

/** [winner] is null for a draw. */
data class ChessEnd(val reason: EndReason, val winner: ChessSide?) {
    val title get() = winner?.let { "${it.label} wins" } ?: if (reason == EndReason.Stalemate) "Stalemate" else "Draw"
    val score get() = when (winner) { ChessSide.White -> "1-0"; ChessSide.Black -> "0-1"; null -> "1/2-1/2" }
}

/** A game so far: every position, the moves between them, and how it ended if it has. It never changes; [play] returns the next. */
class ChessGame private constructor(
    val positions: List<ChessPosition>,
    val moves: List<ChessMove>,
    /** The moves in standard notation. */
    val sans: List<String>,
    val end: ChessEnd?,
) {
    val now get() = positions.last()
    val turn get() = now.turn
    val isOver get() = end != null
    val plies get() = moves.size

    /** The game after [move], or null when that isn't a legal move or the game is over. */
    fun play(move: ChessMove): ChessGame? {
        if (isOver || move !in now.moves) return null
        val next = now.after(move)
        return ChessGame(positions + next, moves + move, sans + now.san(move), verdict(next, positions))
    }

    private fun verdict(at: ChessPosition, before: List<ChessPosition>): ChessEnd? = when {
        at.moves.isEmpty() -> if (at.check != null) ChessEnd(EndReason.Checkmate, at.turn.other) else ChessEnd(EndReason.Stalemate, null)
        at.isDead -> ChessEnd(EndReason.Material, null)
        // Only positions since the last capture or pawn move can come round again.
        before.takeLast(at.quiet).count { it.key == at.key } >= 2 -> ChessEnd(EndReason.Repetition, null)
        at.quiet >= 100 -> ChessEnd(EndReason.FiftyMoves, null)
        else -> null
    }

    fun finish(reason: EndReason, winner: ChessSide?) = if (isOver) this else ChessGame(positions, moves, sans, ChessEnd(reason, winner))

    /** [side]'s time has run out: a loss, unless the other side could never have given mate. */
    fun flag(side: ChessSide) =
        if (now.canMate(side.other)) finish(EndReason.Timeout, side.other) else finish(EndReason.TimeoutDraw, null)

    /** The game as it stood after [plies] moves, playable again. */
    fun back(plies: Int): ChessGame {
        val n = plies.coerceIn(0, moves.size)
        return ChessGame(positions.take(n + 1), moves.take(n), sans.take(n), null)
    }

    /** What [by] has taken by move [at], most valuable first. A promoted pawn counts as a pawn when it is taken, as on a real board. */
    fun taken(by: ChessSide, at: Int = moves.size): List<PieceKind> {
        val promoted = mutableSetOf<Int>()
        val out = mutableListOf<PieceKind>()
        for (i in 0 until at) {
            val m = moves[i]
            val p = positions[i]
            val got = p.captured(m)
            val wasPawn = promoted.remove(m.to)
            if (got != null && p.turn == by) out += if (wasPawn) PieceKind.Pawn else got
            if (promoted.remove(m.from) || m.promotion != null) promoted += m.to
        }
        return out.sortedByDescending { it.value * 10 + it.code }
    }

    /** How many points of pieces [side] is ahead by in the position after [at] moves. */
    fun lead(side: ChessSide, at: Int = moves.size): Int {
        val p = positions[at]
        val white = (0 until 64).sumOf { sq -> (p.kind(sq)?.value ?: 0) * if (p.at(sq) > 0) 1 else -1 }
        return if (side == ChessSide.White) white else -white
    }

    fun uci() = moves.joinToString(" ") { it.uci }

    /** "1. e4 e5 2. Nf3 …" */
    fun movetext() = sans.withIndex().joinToString(" ") { (i, san) -> if (i % 2 == 0) "${i / 2 + 1}. $san" else san }

    /** The whole game in PGN, which every chess program can open. */
    fun pgn(white: String, black: String, startedAt: Long, time: ChessTime, event: String = "AKAgames", zone: ZoneId = ZoneId.systemDefault()): String {
        fun tag(name: String, value: String) = "[$name \"${value.replace("\\", "\\\\").replace("\"", "\\\"")}\"]\n"
        val score = end?.score ?: "*"
        val lines = StringBuilder()
        var width = 0
        for (word in "${movetext()} $score".trim().split(' ')) {
            if (width + word.length >= 80) { lines.append('\n'); width = 0 } else if (width > 0) { lines.append(' '); width++ }
            lines.append(word); width += word.length
        }
        return tag("Event", event) + tag("Site", "AKAgames") +
            tag("Date", DateTimeFormatter.ofPattern("yyyy.MM.dd", Locale.ROOT).withZone(zone).format(Instant.ofEpochMilli(startedAt))) +
            tag("Round", "-") + tag("White", white) + tag("Black", black) + tag("Result", score) +
            tag("TimeControl", if (time.minutes == 0) "-" else "${time.minutes * 60}") +
            (end?.let { tag("Termination", it.reason.label) } ?: "") + "\n$lines\n"
    }

    companion object {
        fun from(position: ChessPosition = ChessPosition.START): ChessGame {
            val fresh = ChessGame(listOf(position), emptyList(), emptyList(), null)
            return ChessGame(fresh.positions, fresh.moves, fresh.sans, fresh.verdict(position, emptyList()))
        }

        /** The game made of [uci] moves; null if any of them isn't legal. */
        fun replay(uci: String): ChessGame? {
            var g = from()
            if (uci.isNotBlank()) for (m in uci.trim().split(' ')) g = g.play(ChessMove.of(m) ?: return null) ?: return null
            return g
        }
    }
}

/** How long each player has for the whole game. */
enum class ChessTime(val minutes: Int, val label: String, val pace: String) {
    None(0, "No timer", ""), One(1, "1 min", "Bullet"), Three(3, "3 min", "Blitz"), Five(5, "5 min", "Blitz"),
    Ten(10, "10 min", "Rapid"), Fifteen(15, "15 min", "Rapid"), Thirty(30, "30 min", "Classical");

    val millis get() = minutes * 60_000L
    val full get() = if (this == None) label else "$label · $pace"

    companion object {
        fun of(name: String?, default: ChessTime = None) = entries.firstOrNull { it.name == name } ?: default
    }
}

/**
 * Both players' remaining time. [running] is whose clock is going, since [since]; times passed in are from a
 * clock that only goes forward (never the time of day, which people can change).
 */
data class ChessClock(val white: Long, val black: Long, val running: ChessSide? = null, val since: Long = 0) {
    fun left(side: ChessSide, now: Long): Long {
        val kept = if (side == ChessSide.White) white else black
        return if (running == side) (kept - (now - since).coerceAtLeast(0)).coerceAtLeast(0) else kept
    }

    fun stop(now: Long) = ChessClock(left(ChessSide.White, now), left(ChessSide.Black, now))
    fun run(side: ChessSide, now: Long) = stop(now).copy(running = side, since = now)

    companion object {
        fun of(time: ChessTime) = if (time == ChessTime.None) null else ChessClock(time.millis, time.millis)
    }
}

/** "4:05", or "0:09.3" in the last ten seconds. */
fun clockText(ms: Long): String {
    if (ms in 1 until 10_000) return "0:0${ms / 1000}.${ms % 1000 / 100}"
    val s = (ms + 999) / 1000
    return "${s / 60}:${"%02d".format(Locale.ROOT, s % 60)}"
}
