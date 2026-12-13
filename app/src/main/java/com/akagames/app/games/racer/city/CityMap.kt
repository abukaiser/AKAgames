package com.akagames.app.games.racer.city

import kotlin.math.abs
import kotlin.math.floor
import kotlin.random.Random

/**
 * The town for City Missions: a grid of two-way streets with a traffic light at every crossing.
 * World units are metres: x runs east, y runs north. Crossing (i, j) is at (i, j) × [BLOCK].
 *
 * Each street has one driving lane each way, [LANE] wide, and a parking shoulder outside it; traffic
 * keeps to the right. Between the streets are blocks: buildings on a raised pavement, parks, or open
 * car parks that you can drive into.
 */
object CityMap {
    const val COLS = 6
    const val ROWS = 6
    const val BLOCK = 64f
    /** Half the street, kerb to kerb: a lane each way and a shoulder each side. */
    const val ROAD_HALF = 6f
    const val LANE = 3.6f
    /** Centre of the driving lane, right of the centre line. */
    const val LANE_CENTER = 1.8f
    /** Centre of the parking shoulder. */
    const val SHOULDER_CENTER = 4.8f
    const val PAVEMENT = 3f
    /** The stop line is this far from the centre of a crossing. */
    const val STOP_LINE = ROAD_HALF + 2.2f

    val width get() = (COLS - 1) * BLOCK
    val height get() = (ROWS - 1) * BLOCK

    enum class BlockKind { Buildings, Park, CarPark }

    /** A building: an axis-aligned box. */
    data class Building(val x0: Float, val y0: Float, val x1: Float, val y1: Float, val height: Float, val color: Int, val seed: Int)

    /** A parking bay in a car park: centre, size and whether it is lengthwise north-south. */
    data class Bay(val x: Float, val y: Float, val vertical: Boolean, val length: Float = 5.4f, val width: Float = 2.9f)

    data class Block(val i: Int, val j: Int, val kind: BlockKind) {
        val x0 get() = i * BLOCK + ROAD_HALF
        val y0 get() = j * BLOCK + ROAD_HALF
        val x1 get() = (i + 1) * BLOCK - ROAD_HALF
        val y1 get() = (j + 1) * BLOCK - ROAD_HALF
        val cx get() = (x0 + x1) / 2
        val cy get() = (y0 + y1) / 2
    }

    /** Which blocks are not buildings. Everything else is built up. */
    private val special = mapOf(
        (1 to 3) to BlockKind.CarPark,
        (3 to 1) to BlockKind.CarPark,
        (2 to 2) to BlockKind.Park,
        (4 to 3) to BlockKind.Park,
        (0 to 0) to BlockKind.Park,
    )

    val blocks: List<Block> = buildList {
        for (i in 0 until COLS - 1) for (j in 0 until ROWS - 1) add(Block(i, j, special[i to j] ?: BlockKind.Buildings))
    }

    fun block(i: Int, j: Int): Block? = blocks.firstOrNull { it.i == i && it.j == j }

    /** The buildings, the same every time: one to four on each built-up block, and a ring of them round the town. */
    val buildings: List<Building> = buildList {
        val r = Random(42)
        for (b in blocks) {
            if (b.kind != BlockKind.Buildings) continue
            val x0 = b.x0 + PAVEMENT
            val y0 = b.y0 + PAVEMENT
            val x1 = b.x1 - PAVEMENT
            val y1 = b.y1 - PAVEMENT
            val splitX = r.nextFloat() < 0.7f
            val splitY = r.nextFloat() < 0.6f
            val mx = x0 + (x1 - x0) * (0.4f + r.nextFloat() * 0.2f)
            val my = y0 + (y1 - y0) * (0.4f + r.nextFloat() * 0.2f)
            val xs = if (splitX) listOf(x0 to mx - 1f, mx + 1f to x1) else listOf(x0 to x1)
            val ys = if (splitY) listOf(y0 to my - 1f, my + 1f to y1) else listOf(y0 to y1)
            // Taller towards the middle of town.
            val central = 1f - (abs(b.cx - width / 2) + abs(b.cy - height / 2)) / (width + height) * 1.6f
            for ((ax, bx) in xs) for ((ay, by) in ys) {
                val h = 8f + r.nextFloat() * 14f + central.coerceAtLeast(0f) * 26f * r.nextFloat()
                add(Building(ax, ay, bx, by, h, r.nextInt(BUILDING_COLORS), r.nextInt()))
            }
        }
        // The outer ring: a wall of buildings just past the edge streets, so the town is closed.
        val out = ROAD_HALF + PAVEMENT
        var x = -BLOCK / 2
        while (x < width + BLOCK / 2) {
            val w = 14f + r.nextFloat() * 10f
            add(Building(x, -out - 16f, x + w - 1f, -out, 10f + r.nextFloat() * 16f, r.nextInt(BUILDING_COLORS), r.nextInt()))
            add(Building(x, height + out, x + w - 1f, height + out + 16f, 10f + r.nextFloat() * 16f, r.nextInt(BUILDING_COLORS), r.nextInt()))
            x += w
        }
        var y = -out
        while (y < height + out) {
            val w = 14f + r.nextFloat() * 10f
            val y1 = (y + w - 1f).coerceAtMost(height + out)
            add(Building(-out - 16f, y, -out, y1, 10f + r.nextFloat() * 16f, r.nextInt(BUILDING_COLORS), r.nextInt()))
            add(Building(width + out, y, width + out + 16f, y1, 10f + r.nextFloat() * 16f, r.nextInt(BUILDING_COLORS), r.nextInt()))
            y += w
        }
    }

    /** Trees in the parks. */
    val trees: List<Pair<Float, Float>> = buildList {
        val r = Random(7)
        for (b in blocks) {
            if (b.kind != BlockKind.Park) continue
            repeat(14) { add(b.x0 + 5f + r.nextFloat() * (b.x1 - b.x0 - 10f) to b.y0 + 5f + r.nextFloat() * (b.y1 - b.y0 - 10f)) }
        }
    }

    /** The bays of each car park: two rows facing each other across an aisle. */
    val bays: List<Bay> = buildList {
        for (b in blocks) {
            if (b.kind != BlockKind.CarPark) continue
            val n = 8
            // Eight metres clear at each end, so you can drive in from the side streets.
            val span = b.x1 - b.x0 - 16f
            for (k in 0 until n) {
                val x = b.x0 + 8f + span * (k + 0.5f) / n
                add(Bay(x, b.y0 + 9f, vertical = true))
                add(Bay(x, b.y1 - 9f, vertical = true))
            }
        }
    }

    /** Bays with a parked car in them; the rest are free. Missions pick a free one. */
    val parkedCars: List<Bay> = bays.filterIndexed { k, _ -> k % 3 != 1 && k % 5 != 3 }

    /** True if the point is inside a solid thing: a built-up or park block (with its pavement) or off the edge of town. */
    fun solidAt(x: Float, y: Float): Boolean {
        if (x < -ROAD_HALF || y < -ROAD_HALF || x > width + ROAD_HALF || y > height + ROAD_HALF) return true
        val b = blockAt(x, y) ?: return false
        return b.kind != BlockKind.CarPark
    }

    /** The block the point is in, or null on a street. */
    fun blockAt(x: Float, y: Float): Block? {
        val i = floor(x / BLOCK).toInt()
        val j = floor(y / BLOCK).toInt()
        if (i !in 0 until COLS - 1 || j !in 0 until ROWS - 1) return null
        val lx = x - i * BLOCK
        val ly = y - j * BLOCK
        if (lx < ROAD_HALF || lx > BLOCK - ROAD_HALF || ly < ROAD_HALF || ly > BLOCK - ROAD_HALF) return null
        return block(i, j)
    }

    /** The crossing whose box contains the point, or null. */
    fun crossingAt(x: Float, y: Float): Pair<Int, Int>? {
        val i = Math.round(x / BLOCK)
        val j = Math.round(y / BLOCK)
        if (i !in 0 until COLS || j !in 0 until ROWS) return null
        return if (abs(x - i * BLOCK) <= ROAD_HALF && abs(y - j * BLOCK) <= ROAD_HALF) i to j else null
    }

    /** True on the tarmac of a street or a crossing. */
    fun onStreet(x: Float, y: Float): Boolean {
        val nearX = abs(x - Math.round(x / BLOCK) * BLOCK) <= ROAD_HALF && y >= -ROAD_HALF && y <= height + ROAD_HALF
        val nearY = abs(y - Math.round(y / BLOCK) * BLOCK) <= ROAD_HALF && x >= -ROAD_HALF && x <= width + ROAD_HALF
        return nearX || nearY
    }

    // ---- Traffic lights ----

    /** One light cycle: north-south green, amber, all red, then east-west the same. */
    const val GREEN = 8f
    const val AMBER = 2f
    const val ALL_RED = 0.8f
    const val CYCLE = (GREEN + AMBER + ALL_RED) * 2
    /** Seconds between neighbouring lights in the green wave. */
    const val WAVE = 5.5f

    enum class Light { Green, Amber, Red }

    /** The light facing traffic that moves north-south ([northSouth]) or east-west through crossing (i, j). */
    fun light(i: Int, j: Int, northSouth: Boolean, time: Float): Light {
        // A green wave: driving north or east at about 40 km/h you meet the next light as it turns green.
        val t = ((time - (i + j) * WAVE) % CYCLE + CYCLE) % CYCLE
        val phase = GREEN + AMBER + ALL_RED
        val local = if (northSouth) t else (t - phase + CYCLE) % CYCLE
        return when {
            local < GREEN -> Light.Green
            local < GREEN + AMBER -> Light.Amber
            else -> Light.Red
        }
    }

    const val BUILDING_COLORS = 8
}

/** The four ways a street runs. [dx], [dy] is one step in that direction on the crossing grid. */
enum class Dir(val dx: Int, val dy: Int) {
    North(0, 1), East(1, 0), South(0, -1), West(-1, 0);

    val northSouth get() = dx == 0
    /** The heading in radians: 0 is north, clockwise positive. */
    val heading get() = when (this) { North -> 0f; East -> HALF_PI; South -> PI_F; West -> -HALF_PI }
    fun opposite() = entries[(ordinal + 2) % 4]
    fun left() = entries[(ordinal + 3) % 4]
    fun right() = entries[(ordinal + 1) % 4]
}

const val PI_F = Math.PI.toFloat()
const val HALF_PI = PI_F / 2
