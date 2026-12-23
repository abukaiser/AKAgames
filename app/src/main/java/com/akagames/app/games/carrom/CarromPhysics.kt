package com.akagames.app.games.carrom

import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.sin
import kotlin.math.sqrt
import kotlin.random.Random

/**
 * The board's measurements. One unit is a millimetre of a full-size board (74 cm of playing surface);
 * the pieces and pockets are a little larger than life so they are easy to see and hit on a phone.
 * The origin is the top left corner of the playing surface and y grows downwards.
 */
object CarromBoard {
    const val SIZE = 740.0
    const val CENTRE = SIZE / 2

    /** The wooden frame around the playing surface, for drawing only. */
    const val FRAME = 46.0
    const val COIN_R = 21.5
    const val STRIKER_R = 28.0
    const val POCKET_R = 33.0

    /** How far the middle of a pocket is from the two cushions beside it. */
    const val POCKET_IN = 31.0

    /** The line the striker is shot from: its distance from the cushion and the reach to either side of the middle. */
    const val BASE = 119.0
    const val BASE_REACH = 206.0
    const val CENTRE_R = 111.0

    val pocketX = doubleArrayOf(POCKET_IN, SIZE - POCKET_IN, SIZE - POCKET_IN, POCKET_IN)
    val pocketY = doubleArrayOf(POCKET_IN, POCKET_IN, SIZE - POCKET_IN, SIZE - POCKET_IN)

    /** The base line as the player behind it sees it, at the bottom of the board. */
    const val BASE_Y = SIZE - BASE

    /**
     * Turns a point a quarter turn anticlockwise [quarters] times. The board's sides are numbered that
     * way round: 0 the bottom, 1 the right, 2 the top, 3 the left, so this takes a point as the player on
     * side [quarters] sees it to its place on the board.
     */
    fun turn(x: Double, y: Double, quarters: Int): Pair<Double, Double> = when (Math.floorMod(quarters, 4)) {
        0 -> x to y
        1 -> y to SIZE - x
        2 -> SIZE - x to SIZE - y
        else -> SIZE - y to x
    }
}

/** What each piece on the board is, by its index in [CarromWorld]. */
object Pieces {
    const val STRIKER = 0
    val WHITE = 1..9
    val BLACK = 10..18
    const val QUEEN = 19
    const val COUNT = 20

    fun radius(i: Int) = if (i == STRIKER) CarromBoard.STRIKER_R else CarromBoard.COIN_R

    /** The striker is 15 g to a coin's 5.5 g. */
    fun mass(i: Int) = if (i == STRIKER) 2.7 else 1.0

    /** The coins of a team: the one that breaks plays white. */
    fun of(team: Int): IntRange = if (team == 0) WHITE else BLACK
}

/**
 * A shot as the player making it sees it, with their base line at the bottom: where the striker stands,
 * the direction it goes (radians, 0 is right and down is positive) and 0..1 of full power.
 */
data class CarromShot(val x: Double, val angle: Double, val power: Double)

/** Something the pieces did during a step, for sounds, effects and the referee. */
sealed interface PhysicsEvent {
    /** Two pieces ([b] is -1 for a cushion) met at [speed]. */
    data class Hit(val a: Int, val b: Int, val speed: Double) : PhysicsEvent

    /** [piece] dropped into [pocket] from ([x], [y]). */
    data class Sunk(val piece: Int, val pocket: Int, val x: Double, val y: Double) : PhysicsEvent
}

/**
 * The pieces on the board and the physics that moves them.
 *
 * Time goes in fixed steps of [DT]. Within a step the exact moment of every contact is worked out,
 * so nothing passes through anything else however fast it goes, cut angles are true, and the same
 * shot always gives the same result, whatever the phone's frame rate.
 */
class CarromWorld private constructor(
    val x: DoubleArray,
    val y: DoubleArray,
    val vx: DoubleArray,
    val vy: DoubleArray,
    /** Which pieces are on the board. */
    val on: BooleanArray,
) {
    constructor() : this(DoubleArray(Pieces.COUNT), DoubleArray(Pieces.COUNT), DoubleArray(Pieces.COUNT), DoubleArray(Pieces.COUNT), BooleanArray(Pieces.COUNT))

    fun copy() = CarromWorld(x.copyOf(), y.copyOf(), vx.copyOf(), vy.copyOf(), on.copyOf())

    /** The board at rest as the player on [side] sees it, with their own base line at the bottom. */
    fun seenFrom(side: Int): CarromWorld = copy().also { w ->
        for (i in x.indices) {
            val (px, py) = CarromBoard.turn(x[i], y[i], -side)
            w.x[i] = px
            w.y[i] = py
        }
    }

    val moving: Boolean get() = on.indices.any { on[it] && (vx[it] != 0.0 || vy[it] != 0.0) }

    fun put(i: Int, px: Double, py: Double) {
        x[i] = px; y[i] = py; vx[i] = 0.0; vy[i] = 0.0; on[i] = true
    }

    fun remove(i: Int) {
        on[i] = false; vx[i] = 0.0; vy[i] = 0.0
    }

    fun count(pieces: IntRange): Int = pieces.count { on[it] }

    /** Whether a piece of radius [r] fits at ([px], [py]) without touching a piece other than [except]. */
    fun isFree(px: Double, py: Double, r: Double, except: Int = -1): Boolean = on.indices.none { i ->
        i != except && on[i] && hypot(x[i] - px, y[i] - py) < r + Pieces.radius(i) - 1e-6
    }

    /** Puts piece [i] on the free spot nearest the centre of the board. */
    fun putNearCentre(i: Int) {
        val c = CarromBoard.CENTRE
        var ring = 0
        while (true) {
            val d = ring * 3.0
            val spots = if (ring == 0) 1 else 12 + ring * 3
            for (k in 0 until spots) {
                val a = 2 * PI * k / spots
                val px = c + d * cos(a)
                val py = c + d * sin(a)
                if (isFree(px, py, Pieces.radius(i) + 0.05, except = i)) return put(i, px, py)
            }
            ring++
        }
    }

    /** Stands the striker on [side]'s base line and sends it off. */
    fun shoot(side: Int, shot: CarromShot) {
        val (px, py) = CarromBoard.turn(shot.x, CarromBoard.BASE_Y, side)
        put(Pieces.STRIKER, px, py)
        val v = speedOf(shot.power)
        val a = shot.angle - side * PI / 2
        vx[Pieces.STRIKER] = v * cos(a)
        vy[Pieces.STRIKER] = v * sin(a)
    }

    /** Moves everything on by one step of [DT]. Things that happen are added to [events]. */
    fun step(events: MutableList<PhysicsEvent>? = null) {
        var left = DT
        var contacts = 0
        while (left > 0) {
            // The first thing to happen in what is left of the step.
            var t = left
            var a = -1
            var b = NOTHING
            for (i in x.indices) {
                if (!on[i] || (vx[i] == 0.0 && vy[i] == 0.0)) continue
                val p = pocketTime(i, t)
                if (p.time < t || (p.time == 0.0 && b == NOTHING)) { t = p.time; a = i; b = POCKET - p.pocket }
                val wx = wallTime(x[i], vx[i], Pieces.radius(i))
                if (wx < t) { t = wx; a = i; b = WALL_X }
                val wy = wallTime(y[i], vy[i], Pieces.radius(i))
                if (wy < t) { t = wy; a = i; b = WALL_Y }
                for (j in x.indices) {
                    // A pair that both move is looked at once.
                    if (j == i || !on[j] || (j < i && (vx[j] != 0.0 || vy[j] != 0.0))) continue
                    val c = pairTime(i, j, t)
                    if (c < t) { t = c; a = i; b = j }
                }
            }
            for (i in x.indices) if (on[i]) { x[i] += vx[i] * t; y[i] += vy[i] * t }
            left -= t
            if (b == NOTHING) break
            when {
                b <= POCKET -> {
                    events?.add(PhysicsEvent.Sunk(a, POCKET - b, x[a], y[a]))
                    remove(a)
                }
                b == WALL_X -> {
                    events?.add(PhysicsEvent.Hit(a, -1, kotlin.math.abs(vx[a])))
                    vx[a] = bounce(vx[a], CUSHION); vy[a] *= CUSHION_GRIP
                }
                b == WALL_Y -> {
                    events?.add(PhysicsEvent.Hit(a, -1, kotlin.math.abs(vy[a])))
                    vy[a] = bounce(vy[a], CUSHION); vx[a] *= CUSHION_GRIP
                }
                else -> collide(a, b, events)
            }
            // A tight, pressed-together cluster can touch very many times at once; the rest waits for the next step.
            if (++contacts > MAX_CONTACTS) break
        }
        if (contacts > 0) separate()
        for (i in x.indices) if (on[i]) {
            val v = hypot(vx[i], vy[i])
            if (v == 0.0) continue
            val slow = (FRICTION + DRAG * v) * DT
            if (v <= slow) { vx[i] = 0.0; vy[i] = 0.0 } else { vx[i] *= 1 - slow / v; vy[i] *= 1 - slow / v }
        }
    }

    /** Runs until everything has come to rest; what happened, in order. */
    fun settle(events: MutableList<PhysicsEvent> = mutableListOf()): List<PhysicsEvent> {
        var steps = 0
        while (moving && steps++ < MAX_STEPS) step(events)
        for (i in x.indices) { vx[i] = 0.0; vy[i] = 0.0 }
        return events
    }

    private fun bounce(v: Double, e: Double) = if (kotlin.math.abs(v) < SOFT) 0.0 else -v * e

    private fun collide(i: Int, j: Int, events: MutableList<PhysicsEvent>?) {
        val dx = x[j] - x[i]
        val dy = y[j] - y[i]
        val d = hypot(dx, dy)
        val nx = dx / d
        val ny = dy / d
        // How fast they close in along the line between them.
        val closing = (vx[i] - vx[j]) * nx + (vy[i] - vy[j]) * ny
        val mi = Pieces.mass(i)
        val mj = Pieces.mass(j)
        val push = (1 + if (closing < SOFT) 0.0 else COIN_BOUNCE) * closing / (1 / mi + 1 / mj)
        vx[i] -= push / mi * nx; vy[i] -= push / mi * ny
        vx[j] += push / mj * nx; vy[j] += push / mj * ny
        events?.add(PhysicsEvent.Hit(i, j, closing))
    }

    private class PocketTime(@JvmField var time: Double = 0.0, @JvmField var pocket: Int = 0)

    private val pocketTime = PocketTime()

    /** When piece [i]'s middle passes over the edge of a pocket, or [limit] if it doesn't before then. */
    private fun pocketTime(i: Int, limit: Double): PocketTime {
        val out = pocketTime
        out.time = limit
        // Only near a corner.
        val reach = 160.0
        val px = x[i]
        val py = y[i]
        if ((px > reach && px < CarromBoard.SIZE - reach) || (py > reach && py < CarromBoard.SIZE - reach)) return out
        for (k in 0..3) {
            val dx = CarromBoard.pocketX[k] - px
            val dy = CarromBoard.pocketY[k] - py
            val t = approach(dx, dy, -vx[i], -vy[i], CarromBoard.POCKET_R, limit, inside = true)
            if (t < out.time || t == 0.0) { out.time = t; out.pocket = k }
        }
        return out
    }

    private fun wallTime(p: Double, v: Double, r: Double): Double = when {
        v < 0 -> ((p - r) / -v).coerceAtLeast(0.0)
        v > 0 -> ((CarromBoard.SIZE - r - p) / v).coerceAtLeast(0.0)
        else -> NEVER
    }

    private fun pairTime(i: Int, j: Int, limit: Double) =
        approach(x[j] - x[i], y[j] - y[i], vx[j] - vx[i], vy[j] - vy[i], Pieces.radius(i) + Pieces.radius(j), limit, inside = false)

    /** Makes room between pieces that overlap, as in a match saved when the pieces were smaller. */
    fun makeRoom() {
        var rounds = 0
        while (rounds++ < 500 && on.indices.any { on[it] && !isFree(x[it], y[it], Pieces.radius(it), except = it) }) separate()
    }

    /** Pushes apart pieces that rounding, or more contacts than a step allows, has left overlapping. */
    private fun separate() {
        for (i in x.indices) if (on[i]) {
            for (j in i + 1 until x.size) if (on[j]) {
                val dx = x[j] - x[i]
                val dy = y[j] - y[i]
                val need = Pieces.radius(i) + Pieces.radius(j)
                val d2 = dx * dx + dy * dy
                if (d2 >= need * need || d2 == 0.0) continue
                val d = sqrt(d2)
                val push = (need - d) / 2 + 1e-9
                x[i] -= dx / d * push; y[i] -= dy / d * push
                x[j] += dx / d * push; y[j] += dy / d * push
            }
        }
        for (i in x.indices) if (on[i]) {
            val r = Pieces.radius(i)
            x[i] = x[i].coerceIn(r, CarromBoard.SIZE - r)
            y[i] = y[i].coerceIn(r, CarromBoard.SIZE - r)
        }
    }

    companion object {
        /** Physics steps per second, whatever the screen's frame rate. */
        const val RATE = 240
        const val DT = 1.0 / RATE

        const val MIN_SPEED = 260.0
        const val MAX_SPEED = 3300.0

        /** Speed lost to the board every second: a constant part, and one that grows with the speed. */
        const val FRICTION = 430.0
        const val DRAG = 0.42

        /** How much speed is kept in a hit between pieces, off a cushion, and along a cushion. */
        const val COIN_BOUNCE = 0.9
        const val CUSHION = 0.72
        const val CUSHION_GRIP = 0.96

        /** Below this speed pieces and cushions don't bounce, they just push. */
        private const val SOFT = 9.0
        private const val MAX_CONTACTS = 600

        /** Twenty seconds: far longer than any shot lasts. */
        private const val MAX_STEPS = RATE * 20
        private const val NEVER = Double.MAX_VALUE
        private const val NOTHING = -1
        private const val WALL_X = -2
        private const val WALL_Y = -3
        private const val POCKET = -4

        fun speedOf(power: Double) = MIN_SPEED + (MAX_SPEED - MIN_SPEED) * power.coerceIn(0.0, 1.0)

        fun powerOf(speed: Double) = ((speed - MIN_SPEED) / (MAX_SPEED - MIN_SPEED)).coerceIn(0.0, 1.0)

        /**
         * When two things [dx], [dy] apart and moving apart at [dvx], [dvy] come within [r] of each
         * other, or [limit] if they don't before then. If they are that close already, it is now when
         * [inside] (a pocket) or when they are still closing in.
         */
        internal fun approach(dx: Double, dy: Double, dvx: Double, dvy: Double, r: Double, limit: Double, inside: Boolean): Double {
            val gap = dx * dx + dy * dy - r * r
            if (inside && gap <= 0) return 0.0
            val b = dx * dvx + dy * dvy
            // Moving apart, or side by side.
            if (b >= -1e-6) return limit
            if (gap <= 0) return 0.0
            val a = dvx * dvx + dvy * dvy
            val root = b * b - a * gap
            if (root < 0) return limit
            val t = gap / (-b + sqrt(root))
            return if (t < limit) t else limit
        }

        /**
         * The pieces set up for a new game: [queen] in the middle, six coins round it and twelve round
         * those, the colours taking turns. [random] nudges each coin a hair, as fingers do, so no two breaks are the same.
         */
        fun rack(queen: Boolean, random: Random): CarromWorld {
            val w = CarromWorld()
            val gap = CarromBoard.COIN_R * 2 + 0.35
            var white = Pieces.WHITE.first
            var black = Pieces.BLACK.first
            fun place(ring: Double, degrees: Double, isWhite: Boolean) {
                val a = Math.toRadians(degrees)
                w.put(
                    if (isWhite) white++ else black++,
                    CarromBoard.CENTRE + ring * cos(a) + (random.nextDouble() - 0.5) * 0.16,
                    CarromBoard.CENTRE + ring * sin(a) + (random.nextDouble() - 0.5) * 0.16,
                )
            }
            if (queen) w.put(Pieces.QUEEN, CarromBoard.CENTRE, CarromBoard.CENTRE)
            for (k in 0..5) place(gap, 30.0 + 60.0 * k, k % 2 == 0)
            for (k in 0..5) {
                // The corners of the outer ring carry on the inner ring's colours, making the white Y.
                place(gap * 2, 30.0 + 60.0 * k, k % 2 == 0)
                place(gap * sqrt(3.0), 60.0 + 60.0 * k, k % 2 != 0)
            }
            return w
        }
    }
}

/** What the aiming line shows: where the striker first meets something, and where the two go from there. */
data class AimPreview(
    /** The striker's path: from the base line, off a cushion if it meets one first, to the first piece, pocket or second cushion. */
    val path: List<Pair<Double, Double>>,
    /** The piece it hits, or -1. */
    val hit: Int,
    /** Unit direction the piece hit goes in, if any. */
    val coinX: Double = 0.0,
    val coinY: Double = 0.0,
    /** Unit direction the striker leaves in after the hit. */
    val strikerX: Double = 0.0,
    val strikerY: Double = 0.0,
    /** 0..1: how full the hit is; a thin one sends the coin off slowly. */
    val fullness: Double = 0.0,
)

/** Follows a straight shot from ([sx], [sy]) at [angle] to the first piece it meets. Uses the same contact sums as the physics. */
fun aimPreview(world: CarromWorld, sx: Double, sy: Double, angle: Double): AimPreview {
    var x = sx
    var y = sy
    var dx = cos(angle)
    var dy = sin(angle)
    val r = CarromBoard.STRIKER_R
    val path = mutableListOf(x to y)
    repeat(2) {
        val far = CarromBoard.SIZE * 2
        var t = far
        var hit = -1
        for (i in 1 until Pieces.COUNT) if (world.on[i]) {
            val c = CarromWorld.approach(world.x[i] - x, world.y[i] - y, -dx, -dy, r + CarromBoard.COIN_R, t, inside = false)
            if (c < t) { t = c; hit = i }
        }
        var pocket = false
        for (k in 0..3) {
            val c = CarromWorld.approach(CarromBoard.pocketX[k] - x, CarromBoard.pocketY[k] - y, -dx, -dy, CarromBoard.POCKET_R, t, inside = false)
            if (c < t) { t = c; pocket = true; hit = -1 }
        }
        val wx = if (dx < 0) (x - r) / -dx else if (dx > 0) (CarromBoard.SIZE - r - x) / dx else far
        val wy = if (dy < 0) (y - r) / -dy else if (dy > 0) (CarromBoard.SIZE - r - y) / dy else far
        val wall = minOf(wx, wy).coerceAtLeast(0.0)
        if (wall < t) { t = wall; pocket = false; hit = -1 }
        x += dx * t
        y += dy * t
        path += x to y
        if (pocket) return AimPreview(path, -1)
        if (hit >= 0) {
            val nx = (world.x[hit] - x) / (r + CarromBoard.COIN_R)
            val ny = (world.y[hit] - y) / (r + CarromBoard.COIN_R)
            val along = dx * nx + dy * ny
            val ms = Pieces.mass(Pieces.STRIKER)
            val push = (1 + CarromWorld.COIN_BOUNCE) * along / (1 / ms + 1.0)
            val ax = dx - push / ms * nx
            val ay = dy - push / ms * ny
            val a = hypot(ax, ay).coerceAtLeast(1e-9)
            return AimPreview(path, hit, nx, ny, ax / a, ay / a, along)
        }
        // Off the cushion, and on for one more leg.
        if (wx < wy) { dx = -dx * CarromWorld.CUSHION; dy *= CarromWorld.CUSHION_GRIP } else { dy = -dy * CarromWorld.CUSHION; dx *= CarromWorld.CUSHION_GRIP }
        val n = hypot(dx, dy)
        dx /= n; dy /= n
    }
    return AimPreview(path, -1)
}
