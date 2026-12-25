package com.akagames.app.games.skyline

import kotlin.math.abs
import kotlin.math.exp
import kotlin.random.Random

/** What stands in a lane, and how to get past it. Heights and lengths are in metres. */
enum class Hurdle(val bottom: Float, val top: Float, val length: Float) {
    /** A roof vent: jump it. */
    Vent(0f, 0.8f, 0.9f),
    /** Pipes across the roof: jump them. */
    Pipes(0f, 0.7f, 1.1f),
    /** A washing line: slide under it. */
    Washing(1.1f, 2.5f, 0.3f),
    /** A drone that flies at you: slide under it. */
    Drone(1.15f, 2.6f, 0.9f),
    /** A water tank: go round. */
    Tank(0f, 3.2f, 2.4f),
    /** The little house at the top of the stairs: go round. */
    Stairs(0f, 3f, 7f),
    ;

    val jump get() = top < 1f
    val slide get() = bottom > 0f
    /** Nothing but another lane will do. */
    val wall get() = !jump && !slide
}

class Obstacle(val kind: Hurdle, val lane: Int, val s: Float) {
    val end get() = s + kind.length

    /** Where it is when the runner is at [runner]: a drone comes towards them, and is at [s] just as they are. */
    fun at(runner: Float) = if (kind == Hurdle.Drone && runner < s) s + (s - runner) * DRONE_PACE else s

    companion object {
        const val DRONE_PACE = 0.45f
    }
}

class Coin(var s: Float, var x: Float, var z: Float) {
    var taken = false
}

enum class Power(val label: String, val seconds: Float) {
    Magnet("Magnet", 9f),
    Double("Double points", 12f),
    /** Lasts until it saves you once. */
    Shield("Shield", 0f),
}

class PowerUp(val power: Power, val lane: Int, val s: Float) {
    var taken = false
}

/** One roof, from [start] to [end]; past it is a gap. */
class Roof(val start: Float, val end: Float, val style: Int)

/**
 * The rooftops ahead, made as they are needed and always the same for the same [seed]. Every row of
 * obstacles leaves a way through, and rows are far enough apart for the speed there to reach it.
 */
class RunCourse(seed: Int) {
    private val random = Random(seed)
    val roofs = ArrayList<Roof>()
    val obstacles = ArrayList<Obstacle>()
    val coins = ArrayList<Coin>()
    val powers = ArrayList<PowerUp>()
    private var made = 0f
    private var nextPower = 170f
    private var way = 1

    init {
        // A long first roof, with nothing on it to begin with.
        roof(-20f, 130f, 42f)
    }

    /** Makes the course as far as [to]. */
    fun extend(to: Float) {
        while (made < to) {
            val start = made + gapAt(made)
            coinArc((made + start) / 2, way)
            roof(start, start + 10f * random.nextInt(6, 13), start + speedAt(start) * 0.95f)
        }
    }

    /** Forgets everything the runner left behind before [s]. */
    fun trim(s: Float) {
        while (roofs.size > 1 && roofs[0].end < s) roofs.removeAt(0)
        while (obstacles.isNotEmpty() && obstacles[0].end < s) obstacles.removeAt(0)
        while (coins.isNotEmpty() && coins[0].s < s) coins.removeAt(0)
        while (powers.isNotEmpty() && powers[0].s < s) powers.removeAt(0)
    }

    /** True if there is a roof underfoot at [s], with [grace] metres to spare at its edges. */
    fun roofAt(s: Float, grace: Float = 0f): Boolean {
        for (i in roofs.indices) if (s >= roofs[i].start - grace && s <= roofs[i].end + grace) return true
        return false
    }

    private fun roof(start: Float, end: Float, first: Float) {
        roofs += Roof(start, end, random.nextInt(STYLES))
        var s = first
        // Room to see the edge coming and jump after the last row.
        while (s < end - speedAt(s) * 0.75f - 3f) {
            val length = row(s, end)
            s += length + speedAt(s) * paceAt(s)
        }
        made = end
    }

    /** Lays one row of obstacles at [s]; returns how long it is. */
    private fun row(s: Float, end: Float): Float {
        val hard = (s / 2200f).coerceIn(0f, 1f)
        val lanes = arrayOfNulls<Hurdle>(LANES)
        val roll = random.nextFloat()
        // The way through: often another lane than last time, so there is always something to do.
        way = if (random.nextFloat() < 0.35f) way else random.nextInt(LANES)
        val room = end - s - speedAt(s) * 0.75f
        fun wall() = if (room > Hurdle.Stairs.length + 2f && random.nextFloat() < 0.4f) Hurdle.Stairs else Hurdle.Tank
        when {
            // One to go round.
            roll < 0.30f - 0.18f * hard -> lanes[(way + 1 + random.nextInt(2)) % LANES] = wall()
            // Two to go round.
            roll < 0.52f -> for (l in 0 until LANES) if (l != way) lanes[l] = wall()
            // All the way across: jump, or slide.
            roll < 0.66f -> { val k = low(); lanes.fill(k) }
            roll < 0.79f -> lanes.fill(Hurdle.Washing)
            // A choice of two, or only one.
            roll < 0.90f -> {
                lanes[way] = if (random.nextBoolean()) low() else high(s)
                lanes[(way + 1) % LANES] = wall()
                if (random.nextFloat() < 0.4f + 0.5f * hard) lanes[(way + 2) % LANES] = wall()
            }
            else -> {
                lanes[(way + 1) % LANES] = low()
                lanes[(way + 2) % LANES] = high(s)
                if (random.nextFloat() < hard) lanes[way] = if (random.nextBoolean()) low() else high(s)
            }
        }
        for (l in 0 until LANES) lanes[l]?.let { obstacles += Obstacle(it, l, s) }
        val length = lanes.maxOf { it?.length ?: 0f }
        when {
            // A power-up now and then, in the way through, in place of coins.
            s > nextPower && lanes[way] == null -> {
                powers += PowerUp(Power.entries[random.nextInt(Power.entries.size)], way, s)
                nextPower = s + 240f + random.nextFloat() * 200f
            }
            lanes[way]?.jump == true -> coinArc(s + length / 2, way)
            random.nextFloat() < 0.72f -> coinLine(s - 4f, s + length + 3f, way)
        }
        return length
    }

    private fun low() = if (random.nextBoolean()) Hurdle.Vent else Hurdle.Pipes
    private fun high(s: Float) = if (s > 350f && random.nextFloat() < 0.6f) Hurdle.Drone else Hurdle.Washing

    private fun coinLine(from: Float, to: Float, lane: Int) {
        var s = from
        while (s <= to) {
            coins += Coin(s, laneX(lane), 0.55f)
            s += COIN_STEP
        }
    }

    /** Coins along the path of a jump whose highest point is at [middle]. */
    private fun coinArc(middle: Float, lane: Int) {
        val v = speedAt(middle)
        for (k in -2..2) {
            val t = k * RunSim.AIR_TIME / 6f
            val z = RunSim.JUMP_HEIGHT - RunSim.GRAVITY * t * t / 2f
            coins += Coin(middle + t * v, laneX(lane), z + 0.75f)
        }
    }

    companion object {
        const val LANES = 3
        const val LANE = 2.2f
        const val STYLES = 4
        const val COIN_STEP = 1.9f
        const val START_SPEED = 10.5f
        const val TOP_SPEED = 23f

        fun laneX(lane: Int) = (lane - 1) * LANE

        /** Metres a second at [s] metres: quicker and quicker, ever more gently. */
        fun speedAt(s: Float) = TOP_SPEED - (TOP_SPEED - START_SPEED) * exp(-s.coerceAtLeast(0f) / 1700f)

        /** The gap after a roof ending at [s]: a comfortable part of a jump at the speed there. */
        fun gapAt(s: Float) = (speedAt(s) * 0.34f).coerceIn(3.5f, 7.5f)

        /** Seconds between rows of obstacles. */
        fun paceAt(s: Float) = 1.35f - 0.5f * (s / 3000f).coerceIn(0f, 1f)

        /** True if a body of half width [half] at [x] reaches into [lane]'s obstacle. */
        fun overlaps(x: Float, lane: Int, half: Float) = abs(x - laneX(lane)) < half + OBSTACLE_HALF

        const val OBSTACLE_HALF = 0.95f
    }
}
