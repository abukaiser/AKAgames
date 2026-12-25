package com.akagames.app.games.glowgrid

import kotlin.random.Random

/**
 * Glow Grid's rules, as pure functions of [GlowState]. The 8×8 board is a set of 64 bits (square
 * `row * 8 + column`), so asking whether a piece fits, or whether a line is full, is a single
 * operation on a number: dealing and checking for the end take microseconds on any phone.
 */
const val GRID = 8

private const val ROW = 0xFFL
private const val COLUMN = 0x0101010101010101L

fun rowMask(r: Int) = ROW shl (r * GRID)
fun columnMask(c: Int) = COLUMN shl c

/** Every square set in this mask, in order. */
inline fun Long.forEachSquare(action: (Int) -> Unit) {
    var rest = this
    while (rest != 0L) {
        action(rest.countTrailingZeroBits())
        rest = rest and (rest - 1)
    }
}

/** A piece's outline: its squares from the top left corner of its box. [weight] is how often it is dealt. */
class GlowShape(val name: String, val weight: Int, vararg rows: String) {
    val width = rows.maxOf { it.length }
    val height = rows.size
    /** The squares as (column, row). */
    val squares: List<Pair<Int, Int>> = rows.flatMapIndexed { r, line -> line.indices.filter { line[it] == '#' }.map { it to r } }
    val size = squares.size
    /** The piece in the top left corner of the board. */
    private val bits = squares.fold(0L) { m, (c, r) -> m or (1L shl (r * GRID + c)) }

    /** The squares it covers with its box's corner at [col], [row], or 0 if that is over the edge. */
    fun at(col: Int, row: Int): Long =
        if (col < 0 || row < 0 || col + width > GRID || row + height > GRID) 0L else bits shl (row * GRID + col)

    fun fits(board: Long, col: Int, row: Int): Boolean = at(col, row).let { it != 0L && it and board == 0L }

    fun fitsSomewhere(board: Long): Boolean {
        for (row in 0..GRID - height) for (col in 0..GRID - width) if ((bits shl (row * GRID + col)) and board == 0L) return true
        return false
    }
}

object GlowShapes {
    /** The order is part of a saved game: add new ones at the end. */
    val all = listOf(
        GlowShape("single square", 2, "#"),
        GlowShape("bar of 2", 4, "##"), GlowShape("upright bar of 2", 4, "#", "#"),
        GlowShape("bar of 3", 7, "###"), GlowShape("upright bar of 3", 7, "#", "#", "#"),
        GlowShape("bar of 4", 7, "####"), GlowShape("upright bar of 4", 7, "#", "#", "#", "#"),
        GlowShape("bar of 5", 5, "#####"), GlowShape("upright bar of 5", 5, "#", "#", "#", "#", "#"),
        GlowShape("square", 11, "##", "##"),
        GlowShape("wide block", 7, "###", "###"), GlowShape("tall block", 7, "##", "##", "##"),
        GlowShape("big square", 6, "###", "###", "###"),
        GlowShape("small corner", 4, "##", "#."), GlowShape("small corner", 4, "##", ".#"),
        GlowShape("small corner", 4, "#.", "##"), GlowShape("small corner", 4, ".#", "##"),
        GlowShape("big corner", 3, "###", "#..", "#.."), GlowShape("big corner", 3, "###", "..#", "..#"),
        GlowShape("big corner", 3, "#..", "#..", "###"), GlowShape("big corner", 3, "..#", "..#", "###"),
        GlowShape("L piece", 3, "#.", "#.", "##"), GlowShape("L piece", 3, "###", "#.."),
        GlowShape("L piece", 3, "##", ".#", ".#"), GlowShape("L piece", 3, "..#", "###"),
        GlowShape("J piece", 3, ".#", ".#", "##"), GlowShape("J piece", 3, "#..", "###"),
        GlowShape("J piece", 3, "##", "#.", "#."), GlowShape("J piece", 3, "###", "..#"),
        GlowShape("T piece", 3, "###", ".#."), GlowShape("T piece", 3, ".#.", "###"),
        GlowShape("T piece", 3, "#.", "##", "#."), GlowShape("T piece", 3, ".#", "##", ".#"),
        GlowShape("S piece", 3, ".##", "##."), GlowShape("S piece", 3, "#.", "##", ".#"),
        GlowShape("Z piece", 3, "##.", ".##"), GlowShape("Z piece", 3, ".#", "##", "#."),
    )
}

/** A piece in the tray: which [shape] (its place in [GlowShapes]) and its [color], 1..[COLORS]. */
data class GlowPiece(val shape: Int, val color: Int) {
    val outline get() = GlowShapes.all[shape]

    companion object {
        const val COLORS = 7
    }
}

enum class GlowMode(val key: String) { Classic("classic"), Quest("quest") }

/**
 * A round. [colors] has the colour of each square, 0 where it is empty; [gems] marks the squares
 * that hold a gem (Quest only). [tray] has the three pieces dealt, null once played. [streak] counts
 * the clears in a row and [idle] the pieces played since the last one. [seed] decides the next deal,
 * so a round is the same whether or not it was saved in between.
 */
data class GlowState(
    val mode: GlowMode,
    val colors: List<Int>,
    val gems: Long,
    val tray: List<GlowPiece?>,
    val seed: Long,
    val level: Int = 0,
    val score: Int = 0,
    val streak: Int = 0,
    val idle: Int = 0,
    val moves: Int = 0,
) {
    val board: Long = colors.foldIndexed(0L) { i, m, c -> if (c != 0) m or (1L shl i) else m }
    val gemsLeft get() = gems.countOneBits()
    val won get() = mode == GlowMode.Quest && gems == 0L
    val stuck = tray.none { it != null && it.outline.fitsSomewhere(board) }
    val over get() = won || stuck
    val active get() = moves > 0 && !over
}

/**
 * What playing a piece did: the [state] after it, the squares it [placed], the full [rows] and
 * [columns] that burst, the [burst] squares with their colours, and what it scored.
 */
class GlowMove(
    val state: GlowState,
    val placed: Long,
    val rows: List<Int>,
    val columns: List<Int>,
    val burst: Long,
    val burstColors: List<Int>,
    val burstGems: Long,
    val points: Int,
    val boardCleared: Boolean,
) {
    val lines get() = rows.size + columns.size
}

object GlowRules {
    /** A streak goes on as long as a line bursts at least once in this many pieces. */
    const val STREAK_PIECES = 3
    const val BOARD_CLEAR = 300

    /** For the lines burst by one piece, before the streak multiplies it: 10, 30, 60, 100, 150, 210. */
    fun linePoints(lines: Int) = 5 * lines * (lines + 1)

    fun classic(seed: Long): GlowState {
        val (tray, next) = deal(0L, seed)
        return GlowState(GlowMode.Classic, List(GRID * GRID) { 0 }, 0L, tray, next)
    }

    /** Quest [level] (from 1), always the same board; [seed] decides the pieces, so another try is a new chance. */
    fun quest(level: Int, seed: Long): GlowState {
        val r = Random(level * 7919L + 17)
        val target = (12 + level).coerceAtMost(30)
        var board = 0L
        val colors = IntArray(GRID * GRID)
        // The same left and right, which looks made rather than spilt, and never a line that is nearly full.
        var tries = 0
        while (board.countOneBits() < target && tries++ < 400) {
            val row = r.nextInt(GRID)
            val col = r.nextInt(GRID / 2)
            val pair = (1L shl (row * GRID + col)) or (1L shl (row * GRID + GRID - 1 - col))
            val after = board or pair
            if (after == board || (after and rowMask(row)).countOneBits() > 6 || (after and columnMask(col)).countOneBits() > 6) continue
            board = after
            val color = 1 + (row + level) % GlowPiece.COLORS
            pair.forEachSquare { colors[it] = color }
        }
        val filled = buildList { board.forEachSquare { add(it) } }.shuffled(r)
        val gems = filled.take((3 + level / 2).coerceAtMost(14)).fold(0L) { m, i -> m or (1L shl i) }
        val (tray, next) = deal(board, seed)
        return GlowState(GlowMode.Quest, colors.toList(), gems, tray, next, level)
    }

    /** Plays the piece in [slot] with its box's corner at [col], [row]; null if it can't go there. */
    fun play(state: GlowState, slot: Int, col: Int, row: Int): GlowMove? {
        val piece = state.tray.getOrNull(slot) ?: return null
        if (state.over || !piece.outline.fits(state.board, col, row)) return null
        val placed = piece.outline.at(col, row)
        val full = state.board or placed
        val rows = (0 until GRID).filter { full and rowMask(it) == rowMask(it) }
        val columns = (0 until GRID).filter { full and columnMask(it) == columnMask(it) }
        val burst = rows.fold(0L) { m, r -> m or rowMask(r) } or columns.fold(0L) { m, c -> m or columnMask(c) }
        val lines = rows.size + columns.size
        val after = full and burst.inv()

        val idle = if (lines > 0) 0 else state.idle + 1
        val streak = when {
            lines > 0 -> state.streak + 1
            idle >= STREAK_PIECES -> 0
            else -> state.streak
        }
        val cleared = after == 0L && lines > 0
        val points = piece.outline.size + linePoints(lines) * streak.coerceAtLeast(1) + if (cleared) BOARD_CLEAR else 0
        val whole = state.colors.toMutableList()
        placed.forEachSquare { whole[it] = piece.color }
        val left = whole.toMutableList()
        burst.forEachSquare { left[it] = 0 }

        var tray: List<GlowPiece?> = state.tray.mapIndexed { i, p -> if (i == slot) null else p }
        var seed = state.seed
        if (tray.all { it == null }) deal(after, seed).let { (t, s) -> tray = t; seed = s }
        val next = state.copy(
            colors = left, gems = state.gems and burst.inv(), tray = tray, seed = seed,
            score = state.score + points, streak = streak, idle = idle, moves = state.moves + 1,
        )
        return GlowMove(next, placed, rows, columns, burst, whole, state.gems and burst, points, cleared)
    }

    /** The full lines that playing [shape] there would make, as squares: for the preview while dragging. */
    fun preview(board: Long, shape: GlowShape, col: Int, row: Int): Long {
        val full = board or shape.at(col, row)
        var lines = 0L
        for (i in 0 until GRID) {
            if (full and rowMask(i) == rowMask(i)) lines = lines or rowMask(i)
            if (full and columnMask(i) == columnMask(i)) lines = lines or columnMask(i)
        }
        return lines
    }

    /**
     * Three pieces for [board], and the seed for the next deal. The deal is always fair: each piece is
     * picked to fit once the ones before it have been played, so there is always a way to play all three.
     */
    fun deal(board: Long, seed: Long): Pair<List<GlowPiece>, Long> {
        val r = Random(seed)
        var b = board
        val colors = (1..GlowPiece.COLORS).shuffled(r)
        val pieces = List(3) { i ->
            val shape = pick(b, r)
            b = playedSomewhere(b, GlowShapes.all[shape], r)
            GlowPiece(shape, colors[i])
        }
        return pieces.shuffled(r) to r.nextLong()
    }

    private fun pick(board: Long, r: Random): Int {
        var total = 0
        val weights = IntArray(GlowShapes.all.size) { i -> GlowShapes.all[i].let { if (it.fitsSomewhere(board)) it.weight else 0 }.also { total += it } }
        var n = r.nextInt(total)
        for (i in weights.indices) {
            n -= weights[i]
            if (n < 0) return i
        }
        error("No shape picked")
    }

    /** [board] with [shape] played: where it bursts a line if it can, else anywhere it fits. */
    private fun playedSomewhere(board: Long, shape: GlowShape, r: Random): Long {
        var chosen = 0L
        var count = 0
        for (row in 0..GRID - shape.height) for (col in 0..GRID - shape.width) {
            if (!shape.fits(board, col, row)) continue
            val lines = preview(board, shape, col, row)
            val after = (board or shape.at(col, row)) and lines.inv()
            if (lines != 0L) return after
            if (r.nextInt(++count) == 0) chosen = after
        }
        return chosen
    }
}
