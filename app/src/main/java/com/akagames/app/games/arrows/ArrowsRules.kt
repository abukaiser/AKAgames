package com.akagames.app.games.arrows

import kotlin.math.abs
import kotlin.random.Random

/**
 * Arrow Out: a board of bent arrows, packed together. Tap an arrow and it slides off the board the
 * way it points, its tail following its head like a snake, but only if nothing lies straight ahead
 * of its head all the way to the edge. If something does, the arrow bumps into it and you lose a
 * heart. Clear every arrow to finish the level.
 */

/** The four ways an arrow can point, as steps across ([dx]) and down ([dy]) the board. */
enum class Heading(val dx: Int, val dy: Int) { Up(0, -1), Down(0, 1), Left(-1, 0), Right(1, 0) }

/** One arrow: the squares it covers, from its tail to its head, as y * width + x. */
data class Arrow(val id: Int, val cells: List<Int>) {
    val head: Int get() = cells.last()
    val length: Int get() = cells.size
}

enum class ArrowsDifficulty(
    val label: String,
    /** The board's size at level 1, and the most it grows to. */
    val width: Int, val height: Int, val maxWidth: Int, val maxHeight: Int,
    /** The board grows a square each way every this many levels. */
    val growEvery: Int,
    /** The longest arrow, in squares, and how often a growing arrow turns a corner. */
    val maxLength: Int, val turns: Float,
    /** Every this many levels the board takes a shape. */
    val shapeEvery: Int,
) {
    Easy("Easy", 5, 6, 7, 9, 4, 4, 0.25f, 4),
    Normal("Normal", 7, 9, 9, 12, 5, 7, 0.35f, 3),
    Hard("Hard", 9, 11, 12, 16, 5, 11, 0.42f, 3),
}

/** The outline the arrows are packed into. */
enum class ArrowsShape(val label: String) { Square("Square"), Heart("Heart"), Diamond("Diamond"), Round("Round") }

/** A level: the board ([width] × [height], with only the [open] squares used) and its arrows. */
data class ArrowsLevel(
    val difficulty: ArrowsDifficulty,
    val number: Int,
    val width: Int,
    val height: Int,
    val shape: ArrowsShape,
    val open: List<Boolean>,
    val arrows: List<Arrow>,
)

data class ArrowsState(
    val level: ArrowsLevel,
    /** The arrows already sent off the board. */
    val gone: Set<Int> = emptySet(),
    val hearts: Int = ArrowsRules.HEARTS,
    val hintsLeft: Int = ArrowsRules.HINTS,
) {
    val arrows: List<Arrow> get() = level.arrows.filter { it.id !in gone }
    val left: Int get() = level.arrows.size - gone.size
    val won: Boolean get() = gone.size == level.arrows.size
    val lost: Boolean get() = hearts <= 0 && !won
    val over: Boolean get() = won || lost
    val started: Boolean get() = gone.isNotEmpty() || hearts < ArrowsRules.HEARTS
}

/** What a tap did. */
sealed interface ArrowTap {
    val state: ArrowsState

    /** Nothing: the tap missed, or the level is over. */
    data class Missed(override val state: ArrowsState) : ArrowTap

    /** The arrow slid off the board, through [run] empty squares to the edge. */
    data class Out(override val state: ArrowsState, val arrow: Arrow, val run: Int) : ArrowTap

    /** The arrow ran [run] squares and bumped into arrow [by]; a heart is lost. */
    data class Bumped(override val state: ArrowsState, val arrow: Arrow, val by: Int, val run: Int) : ArrowTap
}

object ArrowsRules {
    const val HEARTS = 3
    const val HINTS = 3

    fun heading(a: Arrow, width: Int): Heading {
        val head = a.cells.last()
        val before = a.cells[a.cells.size - 2]
        return when (head - before) {
            -width -> Heading.Up
            width -> Heading.Down
            -1 -> Heading.Left
            else -> Heading.Right
        }
    }

    /** The squares straight ahead of the arrow's head, from the next one to the edge of the board. */
    fun ahead(a: Arrow, width: Int, height: Int): List<Int> {
        val h = heading(a, width)
        var x = a.head % width + h.dx
        var y = a.head / width + h.dy
        return buildList {
            while (x in 0 until width && y in 0 until height) {
                add(y * width + x)
                x += h.dx
                y += h.dy
            }
        }
    }

    /** Which arrow is on each square (-1 for none). */
    fun occupancy(s: ArrowsState): IntArray {
        val grid = IntArray(s.level.width * s.level.height) { -1 }
        for (a in s.arrows) for (c in a.cells) grid[c] = a.id
        return grid
    }

    /** The arrow on [cell], if any. */
    fun arrowAt(s: ArrowsState, cell: Int): Arrow? = s.arrows.firstOrNull { cell in it.cells }

    /** The first arrow in the way of [a], and how many empty squares come before it; null if the way is clear. */
    fun inTheWay(s: ArrowsState, a: Arrow, grid: IntArray = occupancy(s)): Pair<Int, Int>? {
        for ((i, c) in ahead(a, s.level.width, s.level.height).withIndex()) {
            if (grid[c] >= 0 && grid[c] != a.id) return grid[c] to i
        }
        return null
    }

    fun canLeave(s: ArrowsState, a: Arrow, grid: IntArray = occupancy(s)) = inTheWay(s, a, grid) == null

    /** Taps the arrow on [cell]. */
    fun tap(s: ArrowsState, cell: Int): ArrowTap {
        if (s.over) return ArrowTap.Missed(s)
        val a = arrowAt(s, cell) ?: return ArrowTap.Missed(s)
        val blocked = inTheWay(s, a)
        return if (blocked == null) {
            ArrowTap.Out(s.copy(gone = s.gone + a.id), a, ahead(a, s.level.width, s.level.height).size)
        } else {
            ArrowTap.Bumped(s.copy(hearts = s.hearts - 1), a, blocked.first, blocked.second)
        }
    }

    /** An arrow that can leave now, for a hint, or null if none (which never happens before the end). */
    fun free(s: ArrowsState): Arrow? {
        val grid = occupancy(s)
        return s.arrows.firstOrNull { canLeave(s, it, grid) }
    }

    /** Uses a hint: the arrow to show, and the state with one hint fewer; null if none are left. */
    fun hint(s: ArrowsState): Pair<Arrow, ArrowsState>? {
        if (s.hintsLeft <= 0 || s.over) return null
        val a = free(s) ?: return null
        return a to s.copy(hintsLeft = s.hintsLeft - 1)
    }

    /** Starts level [number] of [difficulty] afresh. */
    fun start(difficulty: ArrowsDifficulty, number: Int) = ArrowsState(level(difficulty, number))

    // ---------------------------------------------------------------- making levels

    fun size(d: ArrowsDifficulty, number: Int): Pair<Int, Int> {
        val grow = (number - 1) / d.growEvery
        return minOf(d.width + grow, d.maxWidth) to minOf(d.height + grow + grow / 2, d.maxHeight)
    }

    fun shapeOf(d: ArrowsDifficulty, number: Int): ArrowsShape {
        if (number % d.shapeEvery != 0) return ArrowsShape.Square
        val shaped = listOf(ArrowsShape.Heart, ArrowsShape.Diamond, ArrowsShape.Round)
        return shaped[(number / d.shapeEvery - 1) % shaped.size]
    }

    /** Which squares of a [width] × [height] board a [shape] uses. */
    fun outline(shape: ArrowsShape, width: Int, height: Int): List<Boolean> = List(width * height) { i ->
        // Square centres, from -1 to 1 across and down.
        val u = ((i % width) + 0.5f) / width * 2f - 1f
        val v = ((i / width) + 0.5f) / height * 2f - 1f
        when (shape) {
            ArrowsShape.Square -> true
            ArrowsShape.Diamond -> abs(u) + abs(v) <= 1.08f
            ArrowsShape.Round -> u * u + v * v <= 1.1f
            ArrowsShape.Heart -> {
                // The heart curve (x² + y² - 1)³ = x²y³, a little larger than the board so it fills it.
                val x = u * 1.22f
                val y = -v * 1.3f + 0.22f
                val r = x * x + y * y - 1f
                r * r * r - x * x * y * y * y <= 0f
            }
        }
    }

    /** Level [number] of [difficulty]: the same every time it is played. */
    fun level(d: ArrowsDifficulty, number: Int): ArrowsLevel {
        val (w, h) = size(d, number)
        val shape = shapeOf(d, number)
        val open = outline(shape, w, h)
        val random = Random(number * 7_919 + d.ordinal * 104_729 + 17)
        return ArrowsLevel(d, number, w, h, shape, open, pack(w, h, open, d, random))
    }

    /**
     * Packs arrows into the open squares so that the level can always be cleared.
     *
     * First the board is filled with bent lines, pointing either way. Then it is cleared in
     * imagination: again and again, an arrow that can leave does. When none can, one that could
     * leave if it pointed the other way is turned round (the arrows already gone never needed its
     * squares, so this changes nothing for them); and if none can even then, the arrow blocking the
     * most others is taken out of the level. What is left clears in that order, and because taking
     * an arrow off only ever clears the way for others, no order of taps can leave the board stuck.
     */
    fun pack(w: Int, h: Int, open: List<Boolean>, d: ArrowsDifficulty, random: Random): List<Arrow> {
        val owner = IntArray(w * h) { -1 }
        val paths = ArrayList<MutableList<Int>>()
        val steps = Heading.entries
        fun inside(x: Int, y: Int) = x in 0 until w && y in 0 until h

        fun place(path: List<Int>) {
            for (c in path) owner[c] = paths.size
            paths += path.toMutableList()
        }

        /** A random bent line from [start] through free squares, up to [want] squares long. */
        fun walk(start: Int, want: Int): List<Int> {
            val path = arrayListOf(start)
            var heading = steps[random.nextInt(4)]
            while (path.size < want) {
                val here = path.last()
                // Mostly straight on, sometimes round a corner.
                val options = if (random.nextFloat() < d.turns) steps.shuffled(random) else listOf(heading) + steps.shuffled(random)
                val next = options.firstNotNullOfOrNull { s ->
                    val x = here % w + s.dx
                    val y = here / w + s.dy
                    val c = y * w + x
                    if (inside(x, y) && open[c] && owner[c] < 0 && c !in path) s to c else null
                } ?: break
                heading = next.first
                path += next.second
            }
            return path
        }

        // 1. Fill the board.
        for (start in (0 until w * h).shuffled(random)) {
            if (!open[start] || owner[start] >= 0) continue
            val path = walk(start, 2 + random.nextInt(d.maxLength - 1))
            if (path.size >= 2) place(path)
        }
        // A square left on its own joins a neighbouring arrow's tail, where it can.
        for (c in 0 until w * h) {
            if (!open[c] || owner[c] >= 0) continue
            for (s in steps) {
                val x = c % w + s.dx
                val y = c / w + s.dy
                val n = y * w + x
                if (!inside(x, y) || owner[n] < 0) continue
                val path = paths[owner[n]]
                if (path.first() == n && path.size < d.maxLength + 1) {
                    path.add(0, c)
                    owner[c] = owner[n]
                    break
                }
            }
        }

        // 2. Clear it in imagination, turning arrows round, or taking them out, where needed.
        val left = paths.indices.toMutableSet()
        fun way(i: Int) = ahead(Arrow(i, paths[i]), w, h)
        // Clear of every arrow still there, its own body too.
        fun canGo(i: Int) = way(i).none { owner[it] >= 0 }
        while (left.isNotEmpty()) {
            val go = left.firstOrNull { canGo(it) }
                ?: left.firstOrNull { i -> paths[i].reverse(); canGo(i).also { if (!it) paths[i].reverse() } }
            if (go != null) {
                left -= go
                for (c in paths[go]) owner[c] = -1
                continue
            }
            // Stuck: take out the arrow in the way of the most others.
            val blocking = left.maxBy { i -> left.count { j -> j != i && way(j).any { owner[it] == i } } }
            left -= blocking
            for (c in paths[blocking]) owner[c] = -1
            paths[blocking].clear()
        }
        return paths.filter { it.isNotEmpty() }.mapIndexed { id, path -> Arrow(id, path) }
    }
}
