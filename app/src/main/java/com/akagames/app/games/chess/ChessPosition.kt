package com.akagames.app.games.chess

import kotlin.math.abs

enum class ChessSide(val label: String) {
    White("White"), Black("Black");

    val other get() = if (this == White) Black else White
}

/** The six kinds of piece. [code] is how the board stores a white one; a black one is its negative. */
enum class PieceKind(val code: Int, val letter: Char, val label: String, val value: Int) {
    Pawn(1, 'P', "pawn", 1), Knight(2, 'N', "knight", 3), Bishop(3, 'B', "bishop", 3),
    Rook(4, 'R', "rook", 5), Queen(5, 'Q', "queen", 9), King(6, 'K', "king", 0);

    companion object {
        /** What a pawn may become, best first. */
        val PROMOTIONS = listOf(Queen, Rook, Bishop, Knight)

        fun of(code: Int): PieceKind? = if (code == 0) null else entries[abs(code) - 1]
    }
}

fun squareName(square: Int) = "${'a' + square % 8}${square / 8 + 1}"

fun squareOf(name: String): Int? =
    if (name.length == 2 && name[0] in 'a'..'h' && name[1] in '1'..'8') (name[1] - '1') * 8 + (name[0] - 'a') else null

/** A move from one square to another (a1 is 0, h1 is 7, h8 is 63). Castling is written as the king's move. */
data class ChessMove(val from: Int, val to: Int, val promotion: PieceKind? = null) {
    /** "e2e4", "e7e8q": how engines, saves and messages write it. */
    val uci get() = squareName(from) + squareName(to) + (promotion?.letter?.lowercase() ?: "")

    companion object {
        fun of(uci: String?): ChessMove? {
            if (uci == null || uci.length !in 4..5) return null
            val from = squareOf(uci.substring(0, 2)) ?: return null
            val to = squareOf(uci.substring(2, 4)) ?: return null
            val promotion = uci.getOrNull(4)?.let { c -> PieceKind.PROMOTIONS.firstOrNull { it.letter.lowercaseChar() == c } ?: return null }
            return ChessMove(from, to, promotion)
        }
    }
}

/**
 * One position, with everything the rules need to know about it. It never changes: [after] returns the
 * next one. [enPassant] is only set when a pawn really can capture that way, so two positions with the
 * same moves available have the same [key], as the threefold repetition rule wants.
 */
class ChessPosition private constructor(
    private val board: IntArray,
    val turn: ChessSide,
    private val castling: Int,
    val enPassant: Int,
    /** Half-moves since a pawn moved or something was captured; 100 of them is the fifty-move rule. */
    val quiet: Int,
    val number: Int,
) {
    private val sign = if (turn == ChessSide.White) 1 else -1

    /** The stored code on [square]: 0 when empty, positive for White. */
    fun at(square: Int) = board[square]
    fun kind(square: Int) = PieceKind.of(board[square])
    fun side(square: Int) = when { board[square] > 0 -> ChessSide.White; board[square] < 0 -> ChessSide.Black; else -> null }

    fun king(side: ChessSide): Int = board.indexOf(if (side == ChessSide.White) KING else -KING)

    /** The checked king's square, or null. */
    val check: Int? by lazy { king(turn).takeIf { attacked(it, turn.other) } }

    /** Every legal move. None of them leaves the mover's own king in check. */
    val moves: List<ChessMove> by lazy { ArrayList<ChessMove>(48).also { generate(it) }.filter(::safe) }

    fun movesFrom(square: Int) = moves.filter { it.from == square }

    val key: String by lazy { fen().substringBeforeLast(' ').substringBeforeLast(' ') }

    /** Whether any of [by]'s pieces could capture on [square]. */
    fun attacked(square: Int, by: ChessSide): Boolean {
        val s = if (by == ChessSide.White) 1 else -1
        val f = square % 8
        val r = square / 8
        fun piece(df: Int, dr: Int): Int {
            val x = f + df
            val y = r + dr
            return if (x in 0..7 && y in 0..7) board[y * 8 + x] * s else 0
        }
        if (piece(-1, -s) == PAWN || piece(1, -s) == PAWN) return true
        for (i in 0 until 8) {
            if (piece(KNIGHT_F[i], KNIGHT_R[i]) == KNIGHT) return true
            if (piece(RAY_F[i], RAY_R[i]) == KING) return true
        }
        for (i in 0 until 8) {
            var x = f + RAY_F[i]
            var y = r + RAY_R[i]
            while (x in 0..7 && y in 0..7) {
                val p = board[y * 8 + x] * s
                if (p != 0) {
                    if (p == QUEEN || p == (if (i < 4) ROOK else BISHOP)) return true
                    break
                }
                x += RAY_F[i]; y += RAY_R[i]
            }
        }
        return false
    }

    private fun generate(out: MutableList<ChessMove>) {
        for (from in 0 until 64) {
            val p = board[from] * sign
            if (p <= 0) continue
            val f = from % 8
            val r = from / 8
            when (p) {
                PAWN -> pawn(from, f, r, out)
                KNIGHT, KING -> for (i in 0 until 8) {
                    val x = f + if (p == KNIGHT) KNIGHT_F[i] else RAY_F[i]
                    val y = r + if (p == KNIGHT) KNIGHT_R[i] else RAY_R[i]
                    if (x in 0..7 && y in 0..7 && board[y * 8 + x] * sign <= 0) out += ChessMove(from, y * 8 + x)
                }
                else -> for (i in (if (p == BISHOP) 4 else 0) until (if (p == ROOK) 4 else 8)) {
                    var x = f + RAY_F[i]
                    var y = r + RAY_R[i]
                    while (x in 0..7 && y in 0..7) {
                        val t = board[y * 8 + x] * sign
                        if (t > 0) break
                        out += ChessMove(from, y * 8 + x)
                        if (t < 0) break
                        x += RAY_F[i]; y += RAY_R[i]
                    }
                }
            }
        }
        castles(out)
    }

    private fun pawn(from: Int, f: Int, r: Int, out: MutableList<ChessMove>) {
        fun add(to: Int) {
            if (to / 8 == 0 || to / 8 == 7) PieceKind.PROMOTIONS.forEach { out += ChessMove(from, to, it) } else out += ChessMove(from, to)
        }
        val one = from + 8 * sign
        if (one !in 0..63) return
        if (board[one] == 0) {
            add(one)
            val two = one + 8 * sign
            if (r == (if (sign > 0) 1 else 6) && board[two] == 0) out += ChessMove(from, two)
        }
        for (df in intArrayOf(-1, 1)) if (f + df in 0..7) {
            val to = one + df
            if (board[to] * sign < 0 || to == enPassant) add(to)
        }
    }

    private fun castles(out: MutableList<ChessMove>) {
        val home = if (sign > 0) 4 else 60
        val rights = if (sign > 0) castling else castling shr 2
        if (rights and 3 == 0 || attacked(home, turn.other)) return
        // The king may not pass over an attacked square; the one it lands on is checked like any other move.
        if (rights and 1 != 0 && board[home + 1] == 0 && board[home + 2] == 0 && !attacked(home + 1, turn.other)) out += ChessMove(home, home + 2)
        if (rights and 2 != 0 && board[home - 1] == 0 && board[home - 2] == 0 && board[home - 3] == 0 && !attacked(home - 1, turn.other)) out += ChessMove(home, home - 2)
    }

    private fun moved(m: ChessMove): IntArray {
        val b = board.copyOf()
        val p = b[m.from]
        b[m.from] = 0
        if (abs(p) == PAWN && m.to == enPassant) b[m.to - 8 * sign] = 0
        if (abs(p) == KING && abs(m.to - m.from) == 2) {
            val right = m.to > m.from
            val rook = if (right) m.to + 1 else m.to - 2
            b[if (right) m.to - 1 else m.to + 1] = b[rook]
            b[rook] = 0
        }
        b[m.to] = if (m.promotion != null) m.promotion.code * sign else p
        return b
    }

    private fun safe(m: ChessMove): Boolean {
        val next = ChessPosition(moved(m), turn.other, 0, -1, 0, 1)
        return !next.attacked(next.king(turn), turn.other)
    }

    /** Whether the piece on [from] could reach [to] but for its own king, which that would leave in check. */
    fun exposesKing(from: Int, to: Int) = ArrayList<ChessMove>().also { generate(it) }.any { it.from == from && it.to == to && !safe(it) }

    /** The piece [m] takes, counting en passant. */
    fun captured(m: ChessMove): PieceKind? = kind(m.to) ?: if (kind(m.from) == PieceKind.Pawn && m.to == enPassant) PieceKind.Pawn else null

    fun isCastle(m: ChessMove) = kind(m.from) == PieceKind.King && abs(m.to - m.from) == 2

    /** The position after [m], which must be one of [moves]. */
    fun after(m: ChessMove): ChessPosition {
        val b = moved(m)
        val pawn = abs(board[m.from]) == PAWN
        val rights = castling and KEEP[m.from] and KEEP[m.to]
        val nextNumber = number + if (turn == ChessSide.Black) 1 else 0
        val nextQuiet = if (pawn || board[m.to] != 0) 0 else quiet + 1
        if (pawn && abs(m.to - m.from) == 16) {
            val passed = (m.from + m.to) / 2
            val f = m.to % 8
            if ((f > 0 && b[m.to - 1] == -sign) || (f < 7 && b[m.to + 1] == -sign)) {
                val open = ChessPosition(b, turn.other, rights, passed, 0, nextNumber)
                if (open.moves.any { it.to == passed && abs(b[it.from]) == PAWN }) return open
            }
        }
        return ChessPosition(b, turn.other, rights, -1, nextQuiet, nextNumber)
    }

    /** [m] in standard notation: "e4", "Nbxd7+", "O-O", "exd8=Q#". */
    fun san(m: ChessMove): String {
        val next = after(m)
        val mark = if (next.check == null) "" else if (next.moves.isEmpty()) "#" else "+"
        if (isCastle(m)) return (if (m.to > m.from) "O-O" else "O-O-O") + mark
        val kind = kind(m.from)!!
        val takes = captured(m) != null
        val who = if (kind == PieceKind.Pawn) (if (takes) squareName(m.from).take(1) else "") else {
            val rivals = moves.filter { it.to == m.to && it.from != m.from && kind(it.from) == kind }
            val name = squareName(m.from)
            kind.letter + when {
                rivals.isEmpty() -> ""
                rivals.none { it.from % 8 == m.from % 8 } -> name.take(1)
                rivals.none { it.from / 8 == m.from / 8 } -> name.drop(1)
                else -> name
            }
        }
        return who + (if (takes) "x" else "") + squareName(m.to) + (m.promotion?.let { "=${it.letter}" } ?: "") + mark
    }

    /** Neither side could ever give mate: bare kings, one knight or bishop, or only bishops on squares of one colour. */
    val isDead: Boolean get() {
        val men = (0 until 64).filter { board[it] != 0 && abs(board[it]) != KING }
        if (men.any { abs(board[it]) != KNIGHT && abs(board[it]) != BISHOP }) return false
        return men.size <= 1 || men.all { abs(board[it]) == BISHOP } && men.map { (it / 8 + it % 8) % 2 }.toSet().size == 1
    }

    /** Whether [side] could mate by any run of legal moves, however unlikely. If not, it cannot win on time either. */
    fun canMate(side: ChessSide): Boolean {
        val s = if (side == ChessSide.White) 1 else -1
        val mine = (0 until 64).filter { board[it] * s > 0 && board[it] * s != KING }
        val theirs = (0 until 64).filter { board[it] * s < 0 && board[it] * s != -KING }
        fun shade(square: Int) = (square / 8 + square % 8) % 2
        return when {
            mine.isEmpty() -> false
            mine.size == 1 && board[mine[0]] * s == KNIGHT -> theirs.any { board[it] * s != -QUEEN }
            mine.all { board[it] * s == BISHOP } && mine.map(::shade).toSet().size == 1 ->
                theirs.any { val p = -board[it] * s; p == PAWN || p == KNIGHT || p == BISHOP && shade(it) != shade(mine[0]) }
            else -> true
        }
    }

    fun fen(): String = buildString {
        for (r in 7 downTo 0) {
            var gap = 0
            for (f in 0..7) {
                val p = board[r * 8 + f]
                if (p == 0) { gap++; continue }
                if (gap > 0) append(gap)
                gap = 0
                val c = PieceKind.of(p)!!.letter
                append(if (p > 0) c else c.lowercaseChar())
            }
            if (gap > 0) append(gap)
            if (r > 0) append('/')
        }
        append(if (turn == ChessSide.White) " w " else " b ")
        append(if (castling == 0) "-" else "KQkq".filterIndexed { i, _ -> castling and (1 shl i) != 0 })
        append(' ').append(if (enPassant < 0) "-" else squareName(enPassant))
        append(' ').append(quiet).append(' ').append(number)
    }

    override fun toString() = fen()
    override fun equals(other: Any?) = other is ChessPosition && fen() == other.fen()
    override fun hashCode() = fen().hashCode()

    companion object {
        private const val PAWN = 1
        private const val KNIGHT = 2
        private const val BISHOP = 3
        private const val ROOK = 4
        private const val QUEEN = 5
        private const val KING = 6
        private val KNIGHT_F = intArrayOf(1, 2, 2, 1, -1, -2, -2, -1)
        private val KNIGHT_R = intArrayOf(2, 1, -1, -2, -2, -1, 1, 2)

        /** Straight lines first, then diagonals. */
        private val RAY_F = intArrayOf(1, -1, 0, 0, 1, 1, -1, -1)
        private val RAY_R = intArrayOf(0, 0, 1, -1, 1, -1, 1, -1)

        /** The castling rights left after something leaves or lands on a square: bits K, Q, k, q. */
        private val KEEP = IntArray(64) { 15 }.also { it[4] = 12; it[7] = 14; it[0] = 13; it[60] = 3; it[63] = 11; it[56] = 7 }

        const val START_FEN = "rnbqkbnr/pppppppp/8/8/8/8/PPPPPPPP/RNBQKBNR w KQkq - 0 1"
        val START = parse(START_FEN)!!

        /** Reads a FEN; null if it isn't one, or no game could stand like that. */
        fun parse(fen: String): ChessPosition? {
            val part = fen.trim().split(Regex("\\s+"))
            if (part.size < 2) return null
            val rows = part[0].split('/')
            if (rows.size != 8) return null
            val b = IntArray(64)
            for ((i, row) in rows.withIndex()) {
                var f = 0
                for (c in row) {
                    if (c in '1'..'8') { f += c - '0'; continue }
                    val kind = PieceKind.entries.firstOrNull { it.letter == c.uppercaseChar() } ?: return null
                    if (f > 7) return null
                    b[(7 - i) * 8 + f++] = if (c.isUpperCase()) kind.code else -kind.code
                }
                if (f != 8) return null
            }
            if (b.count { it == KING } != 1 || b.count { it == -KING } != 1) return null
            if ((0..7).any { abs(b[it]) == PAWN || abs(b[56 + it]) == PAWN }) return null
            val turn = when (part[1]) { "w" -> ChessSide.White; "b" -> ChessSide.Black; else -> return null }
            var rights = 0
            for (c in part.getOrElse(2) { "-" }) if (c != '-') rights = rights or (1 shl "KQkq".indexOf(c).also { if (it < 0) return null })
            // Only what the pieces' places still allow.
            if (b[4] != KING) rights = rights and 12
            if (b[60] != -KING) rights = rights and 3
            if (b[7] != ROOK) rights = rights and 14
            if (b[0] != ROOK) rights = rights and 13
            if (b[63] != -ROOK) rights = rights and 11
            if (b[56] != -ROOK) rights = rights and 7
            val quiet = part.getOrNull(4)?.toIntOrNull()?.coerceAtLeast(0) ?: 0
            val number = part.getOrNull(5)?.toIntOrNull()?.coerceAtLeast(1) ?: 1
            var ep = part.getOrNull(3)?.let(::squareOf) ?: -1
            val s = if (turn == ChessSide.White) 1 else -1
            if (ep >= 0 && (ep / 8 != (if (s > 0) 5 else 2) || b[ep] != 0 || b[ep - 8 * s] != -PAWN * s)) ep = -1
            val at = ChessPosition(b, turn, rights, ep, quiet, number)
            if (at.attacked(at.king(turn.other), turn)) return null
            if (ep >= 0 && at.moves.none { it.to == ep && abs(b[it.from]) == PAWN }) return ChessPosition(b, turn, rights, -1, quiet, number)
            return at
        }
    }
}
