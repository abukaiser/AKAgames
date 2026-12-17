package com.akagames.app.games.arrows

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.roundToInt
import kotlin.math.sin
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
    /** How many times every arrow is tried the other way round, to make the level harder. */
    val harden: Int,
    /** How many boards are packed for a level, keeping the hardest. */
    val tries: Int,
    /** Hearts and hints a level starts with. */
    val hearts: Int, val hints: Int,
    /**
     * The name progress and saves are kept under, and the seed its levels are made from. Easy and
     * Normal are the old Normal and Hard moved down a step, so they keep those names and seeds:
     * players keep their levels and stars, and every level stays the one they played.
     */
    val key: String, val seed: Int,
) {
    Easy("Easy", 7, 9, 9, 12, 5, 6, 0.35f, 3, 2, 4, 3, 3, "Normal", 1),
    Normal("Normal", 9, 12, 12, 16, 4, 7, 0.45f, 3, 3, 8, 3, 3, "Hard", 2),
    Hard("Hard", 11, 14, 13, 17, 4, 4, 0.55f, 3, 6, 16, 2, 1, "Expert", 3);

    companion object {
        /** The difficulty kept under [key], or null. */
        fun byKey(key: String?) = entries.firstOrNull { it.key == key }
    }

    /** Hard adds walls, locked arrows and frozen arrows. */
    val extras: Boolean get() = this == Hard
}

/**
 * The outline the arrows are packed into. Pictures ([aspect] width ÷ height) get a board of their own
 * proportions, as wide as the difficulty allows, so they read clearly; the others fill the level's board.
 */
enum class ArrowsShape(val label: String, val phrase: String, val aspect: Float? = null) {
    Square("Square", "a square"), Heart("Heart", "a heart"), Diamond("Diamond", "a diamond"), Round("Round", "a circle"),
    Star("Star", "a star", 1f), House("House", "a house", 1f), Tree("Tree", "a Christmas tree", 0.8f), Arrow("Arrow", "an arrow", 0.75f),
    Plus("Plus", "a plus", 1f), Moon("Moon", "a moon", 1f), Ring("Ring", "a ring", 1f), Hourglass("Hourglass", "an hourglass", 0.75f),
    Cat("Cat", "a cat", 1f), Fish("Fish", "a fish", 1.45f), Butterfly("Butterfly", "a butterfly", 1f), Rocket("Rocket", "a rocket", 0.7f),
    Crown("Crown", "a crown", 1.3f), Mushroom("Mushroom", "a mushroom", 1f), Snowman("Snowman", "a snowman", 0.62f),
    Dog("Dog", "a dog", 1.35f), Bird("Bird", "a bird", 1.2f), Rabbit("Rabbit", "a rabbit", 0.75f), Turtle("Turtle", "a turtle", 1.5f),
    Owl("Owl", "an owl", 0.85f), Bangladesh("Bangladesh", "the map of Bangladesh", 0.73f),
}

/** A level: the board ([width] × [height], with only the [open] squares used) and its arrows. */
data class ArrowsLevel(
    val difficulty: ArrowsDifficulty,
    val number: Int,
    val width: Int,
    val height: Int,
    val shape: ArrowsShape,
    val open: List<Boolean>,
    val arrows: List<Arrow>,
    /** Squares of stone: no arrow sits on them, and no arrow ever points into one. */
    val walls: Set<Int> = emptySet(),
    /** Locked arrows: each can only leave once its key arrow (the value) has left. */
    val locks: Map<Int, Int> = emptyMap(),
    /** Frozen arrows: each can only leave once this many arrows have left the board. */
    val ice: Map<Int, Int> = emptyMap(),
)

data class ArrowsState(
    val level: ArrowsLevel,
    /** The arrows already sent off the board. */
    val gone: Set<Int> = emptySet(),
    val hearts: Int = level.difficulty.hearts,
    val hintsLeft: Int = level.difficulty.hints,
) {
    val arrows: List<Arrow> get() = level.arrows.filter { it.id !in gone }
    val left: Int get() = level.arrows.size - gone.size
    val won: Boolean get() = gone.size == level.arrows.size
    val lost: Boolean get() = hearts <= 0 && !won
    val over: Boolean get() = won || lost
    val started: Boolean get() = gone.isNotEmpty() || hearts < level.difficulty.hearts

    /** Whether [a]'s key arrow is still on the board. */
    fun locked(a: Arrow): Boolean = level.locks[a.id]?.let { it !in gone } ?: false

    /** How many more arrows must leave before [a] thaws; 0 once it has. */
    fun iceLeft(a: Arrow): Int = ((level.ice[a.id] ?: 0) - gone.size).coerceAtLeast(0)

    /** Whether [a] is locked or frozen, and so can't move at all yet. */
    fun held(a: Arrow): Boolean = locked(a) || iceLeft(a) > 0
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

    /** The arrow is locked or frozen: it shakes and stays, and no heart is lost. */
    data class Held(override val state: ArrowsState, val arrow: Arrow) : ArrowTap
}

object ArrowsRules {
    /** The most hearts any difficulty starts with. */
    const val HEARTS = 3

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
            if (c in s.level.walls) return -1 to i
        }
        return null
    }

    fun canLeave(s: ArrowsState, a: Arrow, grid: IntArray = occupancy(s)) = inTheWay(s, a, grid) == null

    /** Taps the arrow on [cell]. */
    fun tap(s: ArrowsState, cell: Int): ArrowTap {
        if (s.over) return ArrowTap.Missed(s)
        val a = arrowAt(s, cell) ?: return ArrowTap.Missed(s)
        if (s.held(a)) return ArrowTap.Held(s, a)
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
        return s.arrows.firstOrNull { !s.held(it) && canLeave(s, it, grid) }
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

    /** Pictures need at least this many squares across to look like what they are. */
    const val PICTURE_WIDTH = 9
    const val PICTURE_HEIGHT = 17

    /** The shapes in the order they come round, every [ArrowsDifficulty.shapeEvery] levels. */
    val shapeCycle = listOf(
        ArrowsShape.Heart, ArrowsShape.Star, ArrowsShape.Cat, ArrowsShape.House, ArrowsShape.Fish, ArrowsShape.Dog,
        ArrowsShape.Bird, ArrowsShape.Bangladesh, ArrowsShape.Diamond, ArrowsShape.Tree, ArrowsShape.Butterfly, ArrowsShape.Rabbit,
        ArrowsShape.Moon, ArrowsShape.Round, ArrowsShape.Rocket, ArrowsShape.Turtle, ArrowsShape.Crown, ArrowsShape.Owl,
        ArrowsShape.Arrow, ArrowsShape.Mushroom, ArrowsShape.Plus, ArrowsShape.Snowman, ArrowsShape.Hourglass, ArrowsShape.Ring,
    )

    fun shapeOf(d: ArrowsDifficulty, number: Int): ArrowsShape {
        if (number % d.shapeEvery != 0) return ArrowsShape.Square
        return shapeCycle[(number / d.shapeEvery - 1) % shapeCycle.size]
    }

    /** The board for level [number]: a picture gets its own proportions, as wide as the difficulty allows. */
    fun boardSize(d: ArrowsDifficulty, number: Int, shape: ArrowsShape = shapeOf(d, number)): Pair<Int, Int> {
        val aspect = shape.aspect ?: return size(d, number)
        // An odd width gives the picture a middle column, for a star's point or a house's door.
        fun odd(n: Int) = if (n % 2 == 0) n + 1 else n
        val base = odd(maxOf(d.maxWidth, PICTURE_WIDTH))
        return when {
            // Wide pictures (a fish, a crown) keep the height a tall one would have across.
            aspect > 1f -> (base - 2).let { h -> odd((h * aspect).roundToInt()) to h }
            // Tall ones stop short of squares too small to tap.
            (base / aspect).roundToInt() > PICTURE_HEIGHT -> odd((PICTURE_HEIGHT * aspect).roundToInt()) to PICTURE_HEIGHT
            else -> base to (base / aspect).roundToInt()
        }
    }

    /** The board for level [number]: its size and open squares, with any empty rows or columns at the edges of a picture cut off. */
    fun board(d: ArrowsDifficulty, number: Int, shape: ArrowsShape = shapeOf(d, number)): Triple<Int, Int, List<Boolean>> {
        val (w, h) = boardSize(d, number, shape)
        val open = outline(shape, w, h)
        if (shape.aspect == null) return Triple(w, h, open)
        val xs = open.indices.filter { open[it] }.map { it % w }
        val ys = open.indices.filter { open[it] }.map { it / w }
        val left = xs.min()
        val top = ys.min()
        val cw = xs.max() - left + 1
        val ch = ys.max() - top + 1
        return Triple(cw, ch, List(cw * ch) { open[(top + it / cw) * w + left + it % cw] })
    }

    /** Whether ([u], [v]) is inside the polygon of [points] (x, y pairs). */
    private fun inside(u: Float, v: Float, points: List<Pair<Float, Float>>): Boolean {
        var hit = false
        var j = points.size - 1
        for (i in points.indices) {
            val (xi, yi) = points[i]
            val (xj, yj) = points[j]
            if ((yi > v) != (yj > v) && u < (xj - xi) * (v - yi) / (yj - yi) + xi) hit = !hit
            j = i
        }
        return hit
    }

    /** A five-pointed star, point up, its points reaching the board's edges. */
    private val starPoints = List(10) { i ->
        val a = -PI / 2 + i * PI / 5
        val r = if (i % 2 == 0) 1.16f else 0.6f
        (cos(a).toFloat() * r) to (sin(a).toFloat() * r * 0.98f + 0.13f)
    }

    /**
     * The outline of Bangladesh, traced by hand from longitude and latitude (clockwise from the northern tip,
     * round Sylhet, the Tripura notch, the Chittagong coast down to Teknaf, the Sundarbans and the west),
     * squeezed across by cos 23.7° so it keeps its proportions.
     */
    private val bangladeshPoints: List<Pair<Float, Float>> = run {
        val lonLat = floatArrayOf(
            88.4f, 26.6f, 88.7f, 26.6f, 89.0f, 26.25f, 89.35f, 26.0f, 89.85f, 25.95f, 89.85f, 25.3f, 90.6f, 25.2f,
            91.4f, 25.15f, 92.05f, 25.2f, 92.45f, 24.95f, 92.7f, 24.55f, 92.3f, 24.2f, 91.9f, 24.2f, 91.6f, 24.05f,
            91.3f, 23.75f, 91.2f, 23.45f, 91.35f, 23.05f, 91.6f, 22.95f, 91.9f, 23.2f, 92.35f, 23.25f, 92.6f, 22.5f,
            92.6f, 21.6f, 92.3f, 20.75f, 92.05f, 21.15f, 91.85f, 21.9f, 91.6f, 22.5f, 91.2f, 22.7f,
            90.8f, 22.2f, 90.5f, 22.0f, 90.1f, 21.85f, 89.6f, 21.8f, 89.1f, 21.75f, 89.05f, 22.3f, 88.95f, 22.9f,
            88.75f, 23.25f, 88.6f, 23.65f, 88.15f, 24.0f, 88.05f, 24.35f, 88.5f, 24.5f, 88.1f, 24.85f, 88.25f, 25.2f,
            88.7f, 25.3f, 88.55f, 25.75f, 88.15f, 25.95f, 88.1f, 26.3f,
        )
        val west = 88.05f
        val north = 26.6f
        val squeeze = cos(23.7 * PI / 180).toFloat()
        val across = (92.7f - west) * squeeze
        val down = north - 20.75f
        List(lonLat.size / 2) { i ->
            ((lonLat[2 * i] - west) * squeeze / across * 2f - 1f) to ((north - lonLat[2 * i + 1]) / down * 2f - 1f)
        }
    }

    /** Inside the triangle [a], [b], [c] (x, y pairs). */
    private fun triangle(u: Float, v: Float, a: Pair<Float, Float>, b: Pair<Float, Float>, c: Pair<Float, Float>): Boolean {
        fun side(p: Pair<Float, Float>, q: Pair<Float, Float>) = (u - q.first) * (p.second - q.second) - (p.first - q.first) * (v - q.second)
        val d1 = side(a, b)
        val d2 = side(b, c)
        val d3 = side(c, a)
        return !((d1 < 0 || d2 < 0 || d3 < 0) && (d1 > 0 || d2 > 0 || d3 > 0))
    }

    /** Inside the ellipse around ([cx], [cy]) with half-widths [rx] and [ry]. */
    private fun ellipse(u: Float, v: Float, cx: Float, cy: Float, rx: Float, ry: Float) =
        ((u - cx) / rx).let { it * it } + ((v - cy) / ry).let { it * it } <= 1f

    /** Inside a triangle with its point at ([top]) and its base, [half] wide each side, at [bottom]. */
    private fun tier(u: Float, v: Float, top: Float, bottom: Float, half: Float) =
        v in top..bottom && abs(u) <= half * (v - top) / (bottom - top) + 0.08f

    /** Which squares of a [width] × [height] board a [shape] uses. */
    fun outline(shape: ArrowsShape, width: Int, height: Int): List<Boolean> = List(width * height) { i ->
        // Square centres, from -1 to 1 across and down.
        val u = ((i % width) + 0.5f) / width * 2f - 1f
        val v = ((i / width) + 0.5f) / height * 2f - 1f
        when (shape) {
            ArrowsShape.Square -> true
            ArrowsShape.Diamond -> abs(u) + abs(v) <= 1.08f
            ArrowsShape.Round -> u * u + v * v <= 1.1f
            ArrowsShape.Star -> inside(u, v, starPoints)
            // A pitched roof with a chimney, walls, and a door.
            ArrowsShape.House -> {
                val roof = v <= -0.08f && abs(u) <= (v + 1.08f) * 1.08f
                val chimney = u in 0.4f..0.68f && v in -0.92f..-0.3f
                val walls = v > -0.08f && abs(u) <= 0.64f
                val door = abs(u) <= 0.2f && v >= 0.4f
                (roof || chimney || walls) && !door
            }
            // Three tiers of branches on a trunk.
            ArrowsShape.Tree -> tier(u, v, -1.05f, -0.35f, 0.5f) || tier(u, v, -0.7f, 0.15f, 0.78f) ||
                tier(u, v, -0.3f, 0.62f, 1.02f) || (abs(u) <= 0.2f && v > 0.6f)
            ArrowsShape.Arrow -> (v <= 0.02f && abs(u) <= (v + 1.05f) * 1.0f) || (v > 0f && abs(u) <= 0.38f)
            ArrowsShape.Plus -> abs(u) <= 0.36f || abs(v) <= 0.36f
            ArrowsShape.Ring -> (u * u + v * v).let { it <= 1.1f && it >= 0.2f }
            ArrowsShape.Moon -> u * u + v * v <= 1.12f && (u - 0.6f).let { it * it } + (v + 0.2f).let { it * it } > 0.8f
            ArrowsShape.Hourglass -> abs(u) <= 0.2f + 0.85f * abs(v) || abs(v) >= 0.84f
            // A cat's face: a round head, two pointed ears and two eyes.
            ArrowsShape.Cat -> {
                val head = ellipse(u, v, 0f, 0.22f, 1f, 0.8f)
                val ears = triangle(u, v, -0.95f to -0.05f, -0.78f to -1.05f, -0.2f to -0.5f) ||
                    triangle(u, v, 0.95f to -0.05f, 0.78f to -1.05f, 0.2f to -0.5f)
                val eyes = ellipse(u, v, -0.4f, 0.12f, 0.16f, 0.16f) || ellipse(u, v, 0.4f, 0.12f, 0.16f, 0.16f)
                (head || ears) && !eyes
            }
            // A fish swimming left: a round body, a forked tail and an eye.
            ArrowsShape.Fish -> {
                val body = ellipse(u, v, -0.22f, 0f, 0.78f, 0.92f)
                val tail = triangle(u, v, 0.3f to 0f, 1.05f to -0.95f, 1.05f to 0.95f)
                val eye = ellipse(u, v, -0.6f, -0.2f, 0.13f, 0.17f)
                (body || tail) && !eye
            }
            // Two pairs of wings either side of a slim body.
            ArrowsShape.Butterfly -> {
                val au = abs(u)
                val upper = ellipse(au, v, 0.58f, -0.42f, 0.48f, 0.6f)
                val lower = ellipse(au, v, 0.5f, 0.55f, 0.4f, 0.45f)
                val body = au <= 0.12f && v in -0.75f..0.95f
                val middle = v in -0.3f..0.35f
                val join = au <= 0.3f && middle
                val gap = au > 0.12f && au < 0.3f && !middle
                (upper || lower || body || join) && !gap
            }
            // A pointed nose, a round window, fins and a flame.
            ArrowsShape.Rocket -> {
                val nose = v <= -0.4f && abs(u) <= (v + 1.1f) * 0.63f
                val body = v in -0.4f..0.55f && abs(u) <= 0.44f
                val fins = v in 0.15f..0.85f && abs(u) <= 0.44f + (v - 0.15f) * 0.9f
                val flame = abs(u) <= 0.2f && v > 0.5f
                val window = ellipse(u, v, 0f, -0.15f, 0.17f, 0.13f)
                (nose || body || fins || flame) && !window
            }
            ArrowsShape.Crown -> (v in 0.2f..0.9f && abs(u) <= 0.95f) ||
                listOf(-0.7f, 0f, 0.7f).any { cx -> triangle(u, v, cx - 0.32f to 0.25f, cx to -0.95f, cx + 0.32f to 0.25f) }
            ArrowsShape.Mushroom -> (v <= 0.1f && ellipse(u, v, 0f, 0.1f, 1.05f, 1.05f)) || (v > 0f && abs(u) <= 0.32f + v * 0.08f)
            // Three snowballs, smaller to the top.
            ArrowsShape.Snowman -> ellipse(u, v, 0f, 0.47f, 0.88f, 0.53f) || ellipse(u, v, 0f, -0.29f, 0.64f, 0.38f) ||
                ellipse(u, v, 0f, -0.78f, 0.46f, 0.27f)
            // A dog side on, facing left: ear up, a snout, four legs seen as two, and its tail up.
            ArrowsShape.Dog -> {
                val body = u in -0.45f..0.75f && v in -0.25f..0.35f
                val legs = listOf(-0.32f, 0.6f).any { x -> abs(u - x) <= 0.14f && v in 0.3f..1f }
                val head = ellipse(u, v, -0.6f, -0.35f, 0.32f, 0.38f)
                val snout = u in -1.05f..-0.6f && v in -0.35f..0f
                val ear = triangle(u, v, -0.72f to -0.55f, -0.55f to -1.05f, -0.38f to -0.55f)
                val tail = triangle(u, v, 0.55f to -0.2f, 1f to -0.95f, 1f to -0.2f)
                val eye = ellipse(u, v, -0.62f, -0.42f, 0.09f, 0.1f)
                (body || legs || head || snout || ear || tail) && !eye
            }
            // A little bird on a perch, facing left, with a beak, an eye and its tail down.
            ArrowsShape.Bird -> {
                val body = ellipse(u, v, 0.12f, 0.12f, 0.62f, 0.55f)
                val head = ellipse(u, v, -0.4f, -0.45f, 0.4f, 0.5f)
                val beak = triangle(u, v, -0.7f to -0.75f, -1.05f to -0.5f, -0.7f to -0.25f)
                val tail = triangle(u, v, 0.45f to 0f, 1.05f to 0.35f, 0.8f to 0.75f)
                val leg = abs(u) <= 0.12f && v in 0.55f..1f
                val perch = u in -0.45f..0.5f && v >= 0.82f
                val eye = ellipse(u, v, -0.42f, -0.5f, 0.11f, 0.12f)
                (body || head || beak || tail || leg || perch) && !eye
            }
            // A rabbit's face: two long ears over a round head with two eyes.
            ArrowsShape.Rabbit -> {
                val head = ellipse(u, v, 0f, 0.45f, 0.9f, 0.52f)
                val ears = ellipse(u, v, -0.38f, -0.45f, 0.22f, 0.58f) || ellipse(u, v, 0.38f, -0.45f, 0.22f, 0.58f)
                val eyes = ellipse(u, v, -0.35f, 0.33f, 0.15f, 0.11f) || ellipse(u, v, 0.35f, 0.33f, 0.15f, 0.11f)
                (head || ears) && !eyes
            }
            // A turtle side on, facing left: a domed shell, its head, legs and a little tail.
            ArrowsShape.Turtle -> {
                val shell = v <= 0.4f && ellipse(u, v, 0.08f, 0.4f, 0.72f, 1.4f)
                val head = ellipse(u, v, -0.8f, 0.12f, 0.25f, 0.3f)
                val legs = listOf(-0.4f, 0.52f).any { x -> abs(u - x) <= 0.17f && v in 0.3f..1f }
                val tail = triangle(u, v, 0.7f to 0.1f, 1.05f to 0.4f, 0.7f to 0.4f)
                shell || head || legs || tail
            }
            // An owl: a round body, two ear tufts, big eyes and two feet.
            ArrowsShape.Owl -> {
                val body = ellipse(u, v, 0f, 0.15f, 0.9f, 0.85f)
                val tufts = triangle(u, v, -0.9f to -0.3f, -0.85f to -1.05f, -0.35f to -0.55f) ||
                    triangle(u, v, 0.9f to -0.3f, 0.85f to -1.05f, 0.35f to -0.55f)
                val eyes = ellipse(u, v, -0.38f, -0.2f, 0.2f, 0.17f) || ellipse(u, v, 0.38f, -0.2f, 0.2f, 0.17f)
                val feet = v > 0.85f && (abs(u + 0.3f) <= 0.18f || abs(u - 0.3f) <= 0.18f)
                (body || tufts || feet) && !eyes
            }
            ArrowsShape.Bangladesh -> inside(u, v, bangladeshPoints)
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
        val shape = shapeOf(d, number)
        val (w, h, open) = board(d, number, shape)
        val random = Random(number * 7_919 + d.seed * 104_729 + 17)
        val walls = if (d.extras) walls(w, h, open, number, random) else emptySet()
        val free = if (walls.isEmpty()) open else open.mapIndexed { c, o -> o && c !in walls }
        // The hardest of a few packings: the most rounds to clear, then the fewest arrows free at the start.
        val arrows = List(d.tries) { pack(w, h, free, d, random, walls) }.maxBy { a ->
            val (rounds, first) = rounds(a.map { it.cells }, w, h, walls)!!
            rounds * 1_000 - first
        }
        if (!d.extras) return ArrowsLevel(d, number, w, h, shape, open, arrows)
        val (locks, ice) = holds(arrows.map { it.cells }, w, h, walls, number, random)
        return ArrowsLevel(d, number, w, h, shape, open, arrows, walls, locks, ice)
    }

    /** A few small pieces of wall, one or two squares each, more of them further on. */
    private fun walls(w: Int, h: Int, open: List<Boolean>, number: Int, random: Random): Set<Int> {
        val walls = HashSet<Int>()
        val squares = (0 until w * h).filter { open[it] }
        repeat((2 + number / 8).coerceAtMost(5)) {
            val c = squares[random.nextInt(squares.size)]
            walls += c
            if (random.nextBoolean()) {
                val s = Heading.entries[random.nextInt(4)]
                val x = c % w + s.dx
                val y = c / w + s.dy
                if (x in 0 until w && y in 0 until h && open[y * w + x]) walls += y * w + x
            }
        }
        return walls
    }

    /**
     * Locks and ice for the arrows that would be free early on: each is kept only if the board still
     * clears (a lock's key, and enough other arrows for the ice, can always leave first), so the
     * level can always be finished; they make the early, easy arrows wait.
     */
    private fun holds(paths: List<List<Int>>, w: Int, h: Int, walls: Set<Int>, number: Int, random: Random): Pair<Map<Int, Int>, Map<Int, Int>> {
        val locks = HashMap<Int, Int>()
        val ice = HashMap<Int, Int>()
        val order = clearOrder(paths, w, h, walls) ?: return locks to ice
        val last = order.max()
        val early = paths.indices.filter { order[it] <= 2 }.shuffled(random)
        val late = paths.indices.filter { order[it] >= maxOf(2, last / 2) }
        val wantLocks = (1 + number / 6).coerceAtMost(4)
        val wantIce = (1 + number / 6).coerceAtMost(4)
        for (a in early) {
            if (locks.size >= wantLocks && ice.size >= wantIce) break
            if (a in locks.values) continue
            fun depth() = clearOrder(paths, w, h, walls, locks, ice)?.max() ?: -1
            if (locks.size < wantLocks && late.isNotEmpty() && (ice.size >= wantIce || random.nextBoolean())) {
                // Of a few possible keys, the one that keeps the board waiting longest.
                val best = late.shuffled(random).take(6).filter { it != a && it !in locks && it !in ice }
                    .map { k -> locks[a] = k; (k to depth()).also { locks.remove(a) } }
                    .filter { it.second > 0 }.maxByOrNull { it.second } ?: continue
                locks[a] = best.first
            } else if (ice.size < wantIce) {
                // As much ice as the board allows, up to a limit that grows with the levels.
                val most = (5 + number / 6).coerceAtMost(minOf(12, paths.size / 2))
                for (n in most downTo 3) {
                    ice[a] = n
                    if (depth() > 0) break
                    ice.remove(a)
                }
            }
        }
        return locks to ice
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
    fun pack(w: Int, h: Int, open: List<Boolean>, d: ArrowsDifficulty, random: Random, walls: Set<Int> = emptySet()): List<Arrow> {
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
        fun canGo(i: Int) = way(i).none { owner[it] >= 0 || it in walls }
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
        val kept = paths.filter { it.isNotEmpty() }
        harden(kept, w, h, d.harden, random, walls)
        return kept.mapIndexed { id, path -> Arrow(id, path) }
    }

    /**
     * How hard [paths] are to clear: how many rounds it takes if every arrow that can leave does so at
     * once, and how many can leave at the start; null if the board gets stuck. Like [pack], an arrow's
     * way must be clear of its own body too, which is stricter than the game, so a board that clears
     * here always clears in play.
     */
    internal fun rounds(
        paths: List<List<Int>>, w: Int, h: Int, walls: Set<Int> = emptySet(),
        locks: Map<Int, Int> = emptyMap(), ice: Map<Int, Int> = emptyMap(),
    ): Pair<Int, Int>? {
        val order = clearOrder(paths, w, h, walls, locks, ice) ?: return null
        return (order.maxOrNull() ?: 0) to order.count { it == 1 }
    }

    /** The round (from 1) in which each arrow leaves when every arrow that can, does at once; null if the board gets stuck. */
    internal fun clearOrder(
        paths: List<List<Int>>, w: Int, h: Int, walls: Set<Int> = emptySet(),
        locks: Map<Int, Int> = emptyMap(), ice: Map<Int, Int> = emptyMap(),
    ): IntArray? {
        val owner = IntArray(w * h) { -1 }
        paths.forEachIndexed { i, p -> for (c in p) owner[c] = i }
        val ways = paths.mapIndexed { i, p -> ahead(Arrow(i, p), w, h) }
        val order = IntArray(paths.size)
        val left = paths.indices.toMutableList()
        var gone = 0
        var round = 0
        while (left.isNotEmpty()) {
            round++
            val go = left.filter { i ->
                ways[i].none { owner[it] >= 0 || it in walls } &&
                    (locks[i]?.let { order[it] > 0 } ?: true) && (ice[i] ?: 0) <= gone
            }
            if (go.isEmpty()) return null
            for (i in go) {
                for (c in paths[i]) owner[c] = -1
                order[i] = round
            }
            gone += go.size
            left -= go.toSet()
        }
        return order
    }

    /**
     * Makes a level harder by turning arrows round, one at a time, [passes] times over: a turn is kept
     * when the board still clears and takes more rounds to clear, or as many with fewer arrows free at
     * the start. More rounds means longer chains of arrows waiting on each other, so fewer can go at
     * any moment and more of them bump.
     */
    private fun harden(paths: List<MutableList<Int>>, w: Int, h: Int, passes: Int, random: Random, walls: Set<Int>) {
        var best = rounds(paths, w, h, walls) ?: return
        repeat(passes) {
            for (i in paths.indices.shuffled(random)) {
                paths[i].reverse()
                val now = rounds(paths, w, h, walls)
                if (now != null && (now.first > best.first || (now.first == best.first && now.second < best.second))) best = now
                else paths[i].reverse()
            }
        }
    }
}
