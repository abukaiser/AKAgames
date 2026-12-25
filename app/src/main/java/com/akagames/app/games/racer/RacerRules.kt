package com.akagames.app.games.racer

import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.min
import kotlin.math.max
import kotlin.random.Random

/**
 * Highway Dash: an endless top-down highway race. Pure Kotlin, advanced in fixed steps of [STEP]
 * seconds so it can be tested without a screen.
 *
 * The field is [WIDTH] units wide and [RacerState.height] tall. The road runs from [ROAD_LEFT] to
 * [ROAD_RIGHT] in [LANES] lanes; the player's car stays near the bottom and the traffic scrolls
 * down past it, faster the faster you drive.
 */
enum class RacerStatus { Ready, Running, Paused, Crashed }

/** One-way: all traffic drives with you. Two-way: the two left lanes are oncoming, for double points. */
enum class RoadMode(val label: String) { OneWay("ONE-WAY"), TwoWay("TWO-WAY") }

/** The traffic's vehicles. [length] and [width] are in field units. */
enum class VehicleKind(val length: Float, val width: Float) {
    Car(17f, 10f),
    Van(20f, 11f),
    Truck(28f, 12f),
    Bus(31f, 12f),
}

data class Vehicle(
    val id: Int,
    val kind: VehicleKind,
    val lane: Int,
    /** Centre of the vehicle. */
    val x: Float,
    val y: Float,
    /** Its own speed in km/h, along its direction of travel. */
    val speed: Float,
    /** Driving towards you (two-way roads only). */
    val oncoming: Boolean,
    val color: Int,
    /** Lane it is moving into, or -1. [signal] is the time left blinking before it starts to move. */
    val targetLane: Int = -1,
    val signal: Float = 0f,
    /** True once it is behind the player, so it is counted only once. */
    val passed: Boolean = false,
    /** True once it has knocked into the player: it costs a life only once, and you drive through it. */
    val hit: Boolean = false,
    /** Moving aside for your horn: it pulls over briskly. */
    val yielding: Boolean = false,
)

/** Points floating up after a close pass. */
data class RacerPopup(val x: Float, val y: Float, val points: Int, val age: Float = 0f)

data class RacerState(
    val status: RacerStatus = RacerStatus.Ready,
    val mode: RoadMode = RoadMode.OneWay,
    val height: Float = RacerRules.HEIGHT,
    val playerX: Float = RacerRules.laneCenter(2),
    /** km/h */
    val speed: Float = RacerRules.START_SPEED,
    val braking: Boolean = false,
    /** Holding the gas pedal: faster than the top speed, for more points. */
    val gas: Boolean = false,
    /** Held steering, -1 (left) to 1 (right), applied every step; see [RacerRules.STEER_SPEED]. */
    val steering: Float = 0f,
    /** How fast the car is moving across the road, in field units a second: eased towards the steering, so it glides. */
    val sideSpeed: Float = 0f,
    /** Where the car was after the last step, and how hard it is turning (-1..1); for the steering wheel. */
    val lastX: Float = playerX,
    val lean: Float = 0f,
    /** Field units driven; see [RacerRules.metres]. */
    val distance: Float = 0f,
    val points: Float = 0f,
    val vehicles: List<Vehicle> = emptyList(),
    val nextId: Int = 1,
    /** Distance left until the next traffic appears. */
    val spawnIn: Float = 40f,
    /** Lanes used by the last traffic row, so two rows never close every lane. */
    val lastRow: Set<Int> = emptySet(),
    val time: Float = 0f,
    val closePasses: Int = 0,
    val combo: Int = 0,
    val comboTime: Float = 0f,
    val popups: List<RacerPopup> = emptyList(),
    /** Seconds since the crash; drives the crash animation. */
    val crashAge: Float = 0f,
    /** Kilometres reached, for the milestone sound. */
    val milestones: Int = 0,
    /** Knocks left: each touch costs one, and the run ends when none are left. */
    val lives: Int = RacerRules.LIVES,
    /** Seconds since the last knock; for [RacerRules.SAFE_SECONDS] after it nothing else can hit you. */
    val hitAge: Float = 99f,
) {
    val score: Int get() = points.toInt()
    val isOver: Boolean get() = status == RacerStatus.Crashed
    val playerY: Float get() = height - RacerRules.PLAYER_LENGTH / 2 - 10f
    val kilometres: Float get() = RacerRules.metres(distance) / 1000f
    /** True while driving in an oncoming lane, which doubles the points. */
    val inOncoming: Boolean get() = mode == RoadMode.TwoWay && playerX < RacerRules.CENTER_LINE
    /** True just after a knock, while you can't be hit again (the car flashes). */
    val shielded: Boolean get() = status != RacerStatus.Crashed && hitAge < RacerRules.SAFE_SECONDS

    /**
     * How the run stands: what decides which panels and buttons are on the screen. It stays equal
     * from frame to frame while you drive, so they are not built again for every frame of the road.
     */
    fun stand() = RacerState(
        status = status, mode = mode, height = height, playerX = 0f, speed = 0f, braking = braking, gas = gas,
        distance = if (status == RacerStatus.Running) 0f else distance, points = if (isOver) points else 0f,
        closePasses = if (isOver) closePasses else 0, crashAge = if (crashAge >= CRASH_PANEL) CRASH_PANEL else 0f,
    )

    /** What the dials show, changing only when a figure on them does. */
    fun dials() = RacerState(
        status = status, mode = mode, playerX = RacerRules.laneCenter(if (inOncoming) 0 else RacerRules.LANES - 1),
        speed = speed.toInt().toFloat(), points = score.toFloat(), lives = lives,
        // To the hundredth of a kilometre; the dial shows tenths.
        distance = (distance / 20f).toInt() * 20f,
        combo = combo, popups = popups.takeLast(1), hitAge = if (hitAge < 1.4f) hitAge else 99f,
    )

    companion object {
        /** Seconds after the crash before its panel comes up. */
        const val CRASH_PANEL = 0.8f
    }
}

object RacerRules {
    const val STEP = 1f / 60f
    const val WIDTH = 100f
    const val HEIGHT = 170f
    const val LANES = 4
    const val ROAD_LEFT = 14f
    const val ROAD_RIGHT = 86f
    const val LANE_WIDTH = (ROAD_RIGHT - ROAD_LEFT) / LANES
    const val CENTER_LINE = (ROAD_LEFT + ROAD_RIGHT) / 2
    const val PLAYER_LENGTH = 17f
    const val PLAYER_WIDTH = 10f

    const val START_SPEED = 70f
    const val BRAKE_SPEED = 40f
    /** The top speed starts here and rises by [TOP_SPEED_GAIN] every second up to [MAX_SPEED]. */
    const val FIRST_TOP_SPEED = 110f
    const val TOP_SPEED_GAIN = 0.9f
    const val MAX_SPEED = 240f
    const val ACCELERATION = 16f
    const val BRAKING = 70f
    /** Holding the gas pedal pushes the car this much past its top speed, up to [BOOST_MAX]. */
    const val BOOST = 1.35f
    const val BOOST_MAX = 300f
    /** km/h gained each second while holding the gas pedal. */
    const val GAS_ACCELERATION = 48f
    /** Field units a second at full held steering. */
    const val STEER_SPEED = 46f
    /** How quickly the sideways speed follows the steering, per second: about a tenth of a second to get most of the way. */
    const val SIDE_EASE = 9f
    /** Near the edge of the road the sideways speed is at most this many times the room left, a second. */
    const val EDGE_EASE = 4f
    /** Field units a second for each km/h. */
    const val SCROLL = 0.6f
    /** A close pass leaves less than this gap, in field units. */
    const val CLOSE_GAP = 3.2f
    const val CLOSE_PASS_POINTS = 50
    /** Close passes within this many seconds of each other build a combo. */
    const val COMBO_SECONDS = 2.5f
    /** How long a vehicle blinks before it changes lane. */
    const val SIGNAL_SECONDS = 1.1f
    /** Knocks a run can take: the last one ends it. */
    const val LIVES = 3
    /** After a knock nothing can hit you for this long, so you can get clear. */
    const val SAFE_SECONDS = 2.2f
    /** A knock cuts your speed to this share of what it was. */
    const val KNOCK_SLOWDOWN = 0.6f

    fun laneCenter(lane: Int) = ROAD_LEFT + LANE_WIDTH * (lane + 0.5f)
    fun laneOf(x: Float) = ((x - ROAD_LEFT) / LANE_WIDTH).toInt().coerceIn(0, LANES - 1)
    fun metres(distance: Float) = distance * 0.5f
    fun topSpeed(time: Float) = (FIRST_TOP_SPEED + time * TOP_SPEED_GAIN).coerceAtMost(MAX_SPEED)
    /**
     * How hard the engine is revving, 0..1, for the rev counter and the engine sound: it climbs
     * through each gear (every [GEAR_KMH]), drops at each change, and the gas adds a little.
     */
    fun revs(speed: Float, gas: Boolean): Float {
        if (speed <= 1f) return 0.12f
        val inGear = (speed % GEAR_KMH) / GEAR_KMH
        return (0.25f + inGear * 0.6f + speed / BOOST_MAX * 0.07f + (if (gas) 0.08f else 0f)).coerceIn(0f, 1f)
    }
    const val GEAR_KMH = 55f

    fun boostSpeed(time: Float) = (topSpeed(time) * BOOST).coerceAtMost(BOOST_MAX)

    /** Spacing between rows of traffic, in field units: closer together the further you go, but never packed. */
    fun rowSpacing(distance: Float): Float = (100f - metres(distance) / 1000f * 7f).coerceAtLeast(56f)

    /** The chance a row of traffic has two vehicles rather than one, rising slowly with the kilometres. */
    fun pairChance(km: Float): Float = (0.12f + km * 0.03f).coerceAtMost(0.35f)

    /** How far below the bottom of the field traffic you have passed is kept: you see it in the mirrors. */
    const val BEHIND_KEPT = 110f

    /** Where traffic has closed the road, the vehicles either side of the split part to this much difference, km/h ... */
    const val WALL_SPREAD_KMH = 30f
    /** ... none faster than this, none slower than that ... */
    const val WALL_FAST_MAX = 120f
    const val WALL_SLOW_MIN = 40f
    /** ... changing speed by this many km/h a second. */
    const val WALL_EASE = 40f

    /** The gap, front to back, a car needs to slip from one lane into the next between two vehicles. */
    const val SLIP_GAP = PLAYER_LENGTH + 7f

    /**
     * A wall of traffic ahead: vehicles going your way, each too close to one in the next lane for
     * your car to slip between them, linked right across every lane you could pass in. Returns its
     * vehicles, front first, or null if there is a way through. Vehicles already knocked into don't
     * count (you drive through them), nor do those behind you. With [through], only a wall that
     * vehicle is part of counts.
     */
    fun wall(vehicles: List<Vehicle>, mode: RoadMode, playerY: Float, through: Vehicle? = null): List<Vehicle>? =
        walls(vehicles, mode, playerY, through).firstOrNull()

    /** Every [wall] across the road ahead. */
    fun walls(vehicles: List<Vehicle>, mode: RoadMode, playerY: Float, through: Vehicle? = null): List<List<Vehicle>> {
        val lanes = sameDirectionLanes(mode)
        val ahead = vehicles.filter { !it.oncoming && !it.hit && it.y - it.kind.length / 2 < playerY + PLAYER_LENGTH / 2 }
        if (ahead.size < lanes.count()) return emptyList()
        fun lanesOf(v: Vehicle) = if (v.targetLane >= 0) intArrayOf(v.lane, v.targetLane) else intArrayOf(v.lane)
        fun linked(a: Vehicle, b: Vehicle) =
            abs(a.y - b.y) - (a.kind.length + b.kind.length) / 2 < SLIP_GAP &&
                lanesOf(a).any { la -> lanesOf(b).any { lb -> abs(la - lb) <= 1 } }
        val seen = BooleanArray(ahead.size)
        val found = mutableListOf<List<Vehicle>>()
        for (start in ahead.indices) {
            if (seen[start]) continue
            if (through != null && ahead[start] !== through) continue
            // Gather everything linked to this vehicle, then see if it reaches across the road.
            val group = mutableListOf(start)
            seen[start] = true
            var i = 0
            while (i < group.size) {
                val a = ahead[group[i++]]
                for (j in ahead.indices) if (!seen[j] && linked(a, ahead[j])) {
                    seen[j] = true
                    group += j
                }
            }
            val covered = group.flatMap { lanesOf(ahead[it]).toList() }.toSet()
            if (lanes.all { it in covered }) found += group.map { ahead[it] }.sortedBy { it.y }
        }
        return found
    }

    fun newGame(mode: RoadMode = RoadMode.OneWay, height: Float = HEIGHT) = RacerState(mode = mode, height = height)

    fun start(s: RacerState) = if (s.status == RacerStatus.Ready || s.status == RacerStatus.Paused) s.copy(status = RacerStatus.Running) else s
    fun pause(s: RacerState) = if (s.status == RacerStatus.Running) s.copy(status = RacerStatus.Paused, braking = false, gas = false, steering = 0f) else s

    /** Steers by [dx] field units, keeping the car on the road. Only while the round runs. */
    fun steer(s: RacerState, dx: Float): RacerState {
        if (s.status != RacerStatus.Running) return s
        val half = PLAYER_WIDTH / 2
        return s.copy(playerX = (s.playerX + dx).coerceIn(ROAD_LEFT + half, ROAD_RIGHT - half))
    }

    fun brake(s: RacerState, on: Boolean) = if (s.braking == on) s else s.copy(braking = on && s.status == RacerStatus.Running)
    fun gas(s: RacerState, on: Boolean) = if (s.gas == on) s else s.copy(gas = on && s.status == RacerStatus.Running)
    /** Held steering from the arrow buttons, -1 to 1. */
    fun steering(s: RacerState, amount: Float) = s.copy(steering = if (s.status == RacerStatus.Running) amount.coerceIn(-1f, 1f) else 0f)

    /** Points a second at [speed]: more the faster you go, and double in an oncoming lane. */
    /** How far ahead, in field units, a driver hears your horn. */
    const val HORN_REACH = 200f
    /** Field units a second a driver who heard your horn moves across. */
    const val YIELD_SIDE_SPEED = 36f

    /**
     * Sounds the horn: the nearest vehicle ahead of you in your path, going your way, pulls into a
     * free lane beside it, the one away from you if both are free. Never a move that would close the
     * road. Returns [s] unchanged if nobody is there or there is no room.
     */
    fun honk(s: RacerState): RacerState {
        if (s.status != RacerStatus.Running) return s
        val py = s.playerY
        val front = s.vehicles.filter { v ->
            !v.oncoming && !v.hit && v.targetLane < 0 && v.y < py && py - v.y < HORN_REACH &&
                abs(v.x - s.playerX) < (v.kind.width + PLAYER_WIDTH) / 2
        }.maxByOrNull { it.y } ?: return s
        val lanes = listOf(front.lane - 1, front.lane + 1).filter { l ->
            l in sameDirectionLanes(s.mode) &&
                s.vehicles.none { o -> o !== front && (o.lane == l || o.targetLane == l) && abs(o.y - front.y) < (o.kind.length + front.kind.length) / 2 + 8f } &&
                front.copy(targetLane = l).let { moved -> wall(s.vehicles.map { if (it === front) moved else it }, s.mode, py, moved) == null }
        }.sortedByDescending { abs(laneCenter(it) - s.playerX) }
        val lane = lanes.firstOrNull() ?: return s
        return s.copy(vehicles = s.vehicles.map { if (it === front) it.copy(targetLane = lane, signal = 0.15f, yielding = true) else it })
    }

    fun pointsPerSecond(speed: Float, oncoming: Boolean) = speed / 10f * (if (speed >= 100f) 1.5f else 1f) * (if (oncoming) 2f else 1f)

    private fun overlaps(ax: Float, ay: Float, aw: Float, al: Float, bx: Float, by: Float, bw: Float, bl: Float) =
        abs(ax - bx) < (aw + bw) / 2 - 0.8f && abs(ay - by) < (al + bl) / 2 - 1f

    fun step(s: RacerState, random: Random): RacerState {
        if (s.status == RacerStatus.Crashed) {
            return if (s.crashAge < 3f) s.copy(crashAge = s.crashAge + STEP, popups = agePopups(s.popups)) else s
        }
        if (s.status != RacerStatus.Running) return s
        val dt = STEP
        val time = s.time + dt

        // Speed: the car speeds up by itself towards a top speed that rises over time.
        val target = if (s.braking) BRAKE_SPEED else if (s.gas) boostSpeed(time) else topSpeed(time)
        val speed = if (s.speed < target) (s.speed + (if (s.gas) GAS_ACCELERATION else ACCELERATION) * dt).coerceAtMost(target)
        else (s.speed - (if (s.braking) BRAKING else ACCELERATION) * dt).coerceAtLeast(target)
        // The car's sideways speed eases towards what the steering asks for, so it glides into a turn
        // and out of it rather than jerking; against the edge of the road it stops.
        val wantSide = s.steering * STEER_SPEED
        var side = s.sideSpeed + (wantSide - s.sideSpeed) * (1f - exp(-dt * SIDE_EASE))
        // Nearing the edge of the road it slows and stops at the edge, rather than stopping dead there.
        val half = PLAYER_WIDTH / 2
        // (It only ever slows the car: it never pushes it.)
        if (side < 0f) side = max(side, -max(0f, s.playerX - ROAD_LEFT - half) * EDGE_EASE)
        if (side > 0f) side = min(side, max(0f, ROAD_RIGHT - half - s.playerX) * EDGE_EASE)
        if (abs(side) < 0.05f && wantSide == 0f) side = 0f
        val steered = if (side != 0f) steer(s, side * dt) else s
        val turning = ((steered.playerX - s.lastX) / dt / 40f).coerceIn(-1f, 1f)
        val lean = s.lean + (turning - s.lean) * 0.2f
        val travelled = speed * SCROLL * dt
        val distance = s.distance + travelled

        // Traffic moves down the screen at the difference in speed (or the sum, when oncoming).
        val py0 = s.playerY
        var vehicles = s.vehicles.map { v ->
            var dy = (if (v.oncoming) speed + v.speed else speed - v.speed) * SCROLL * dt
            // Traffic behind you in your lane holds back rather than running into you when you brake.
            if (dy < 0f && v.y > py0 && abs(v.x - steered.playerX) < (v.kind.width + PLAYER_WIDTH) / 2 + 1f &&
                v.y - v.kind.length / 2 + dy < py0 + PLAYER_LENGTH / 2 + 2f
            ) dy = 0f
            var x = v.x
            var lane = v.lane
            var targetLane = v.targetLane
            var signal = v.signal
            // A driver whose new lane fills up drops the move and eases back into their own.
            if (targetLane >= 0 && s.vehicles.any { o ->
                    o.id != v.id && o.oncoming == v.oncoming && (o.lane == targetLane || o.targetLane == targetLane) &&
                        abs(o.y - v.y) < (o.kind.length + v.kind.length) / 2 + 3f
                }
            ) {
                targetLane = -1
                signal = 0f
            }
            if (targetLane < 0 && x != laneCenter(lane)) {
                val move = 14f * dt
                val home = laneCenter(lane)
                x = if (abs(home - x) <= move) home else x + move * if (home > x) 1 else -1
            }
            if (targetLane >= 0) {
                if (signal > 0f) signal = (signal - dt).coerceAtLeast(0f)
                else {
                    val tx = laneCenter(targetLane)
                    val move = (if (v.yielding) YIELD_SIDE_SPEED else 14f) * dt
                    x = if (abs(tx - x) <= move) tx else x + move * if (tx > x) 1 else -1
                    if (x == tx) { lane = targetLane; targetLane = -1 }
                }
            }
            v.copy(y = v.y + dy, x = x, lane = lane, targetLane = targetLane, signal = signal, yielding = v.yielding && targetLane >= 0)
        }.filter { it.y < s.height + BEHIND_KEPT && it.y > -80f }

        // Vehicles in the same lane never drive through each other: the one behind slows down.
        // (Ahead means higher up the screen for your direction, lower down for oncoming traffic.)
        vehicles = vehicles.map { v ->
            val ahead = vehicles.filter { o ->
                o !== v && o.oncoming == v.oncoming && (o.lane == v.lane || o.targetLane == v.lane) &&
                    (if (v.oncoming) o.y > v.y else o.y < v.y) && abs(v.y - o.y) < (v.kind.length + o.kind.length) / 2 + 8f
            }.minByOrNull { abs(it.y - v.y) }
            if (ahead != null && ahead.speed < v.speed) v.copy(speed = ahead.speed) else v
        }

        // From the second kilometre some drivers change lane, blinking first.
        val km = metres(distance) / 1000f
        if (km > 1f) {
            vehicles = vehicles.map { v ->
                if (v.oncoming || v.targetLane >= 0 || v.y < 0f || v.y > s.playerY - 40f) return@map v
                if (random.nextFloat() > 0.0025f * (1f + km * 0.3f).coerceAtMost(3f)) return@map v
                val options = listOf(v.lane - 1, v.lane + 1).filter { l ->
                    l in sameDirectionLanes(s.mode) && vehicles.none { o -> o !== v && (o.lane == l || o.targetLane == l) && abs(o.y - v.y) < 34f } &&
                        // Never a move that would close the road.
                        v.copy(targetLane = l).let { moved -> wall(vehicles.map { if (it === v) moved else it }, s.mode, s.playerY, moved) == null }
                }
                if (options.isEmpty()) v else v.copy(targetLane = options[random.nextInt(options.size)], signal = SIGNAL_SECONDS)
            }
        }

        // New traffic at the top, a row at a time, never closing every lane.
        var spawnIn = s.spawnIn - travelled
        var nextId = s.nextId
        var lastRow = s.lastRow
        if (spawnIn <= 0f) {
            spawnIn += rowSpacing(distance) * (0.75f + random.nextFloat() * 0.5f)
            val count = if (random.nextFloat() < pairChance(km)) 2 else 1
            val lanes = (0 until LANES).shuffled(random).filter { l ->
                vehicles.none { (it.lane == l || it.targetLane == l) && it.y < 30f }
            }
            val row = mutableSetOf<Int>()
            for (lane in lanes) {
                if (row.size >= count) break
                if ((lastRow + row + lane).size >= LANES) continue
                val oncoming = s.mode == RoadMode.TwoWay && lane < 2
                val kind = when (random.nextInt(10)) { in 0..5 -> VehicleKind.Car; 6, 7 -> VehicleKind.Van; 8 -> VehicleKind.Truck; else -> VehicleKind.Bus }
                val big = kind == VehicleKind.Truck || kind == VehicleKind.Bus
                val own = if (oncoming) 55f + random.nextFloat() * 30f else (if (big) 45f else 55f) + random.nextFloat() * 30f
                val v = Vehicle(nextId, kind, lane, laneCenter(lane), -kind.length, own, oncoming, random.nextInt(TRAFFIC_COLORS))
                // Never one that would close the road with the traffic already there.
                if (!oncoming && wall(vehicles + v, s.mode, s.playerY, v) != null) continue
                nextId++
                row += lane
                vehicles = vehicles + v
            }
            if (row.isNotEmpty()) lastRow = row
        }

        // If the traffic has still closed the road ahead, it opens up again where it is least tight:
        // the vehicles in front of the widest gap speed up a little and those behind it ease off,
        // until there is room to slip through.
        for (w in walls(vehicles, s.mode, s.playerY)) {
            if (w.size < 2) continue
            var split = 1
            for (k in 2 until w.size) if (w[k].y - w[k - 1].y > w[split].y - w[split - 1].y) split = k
            val front = w.subList(0, split)
            val back = w.subList(split, w.size)
            val fast = (back.maxOf { it.speed } + WALL_SPREAD_KMH).coerceAtMost(WALL_FAST_MAX)
            val slow = (front.minOf { it.speed } - WALL_SPREAD_KMH).coerceAtLeast(WALL_SLOW_MIN)
            val ease = WALL_EASE * dt
            val ids = front.map { it.id }.toSet()
            val all = w.map { it.id }.toSet()
            vehicles = vehicles.map { v ->
                when {
                    v.id !in all -> v
                    v.id in ids -> if (v.speed < fast) v.copy(speed = min(fast, v.speed + ease)) else v
                    else -> if (v.speed > slow) v.copy(speed = max(slow, v.speed - ease)) else v
                }
            }
        }

        // Scoring, close passes and crashes.
        val py = s.playerY
        val oncomingLane = s.inOncoming
        var points = s.points + pointsPerSecond(speed, oncomingLane) * dt
        var combo = s.combo
        var comboTime = (s.comboTime - dt).coerceAtLeast(0f)
        if (comboTime == 0f) combo = 0
        var closePasses = s.closePasses
        val popups = agePopups(s.popups).toMutableList()
        vehicles = vehicles.map { v ->
            if (v.passed || v.y - v.kind.length / 2 <= py + PLAYER_LENGTH / 2) return@map v
            val gap = abs(v.x - steered.playerX) - (v.kind.width + PLAYER_WIDTH) / 2
            // One you have just knocked into was no close pass.
            if (!v.hit && gap < CLOSE_GAP && speed >= 80f) {
                combo++
                comboTime = COMBO_SECONDS
                closePasses++
                val bonus = CLOSE_PASS_POINTS * combo.coerceAtMost(5) * (if (v.oncoming) 2 else 1)
                points += bonus
                popups += RacerPopup(steered.playerX, py - 14f, bonus)
            }
            v.copy(passed = true)
        }
        // Knocks: a touch costs a life, slows you down and leaves you a moment to get clear (anything
        // you touch meanwhile is driven through). The last life ends the run.
        var hitAge = s.hitAge + dt
        var lives = s.lives
        var knockedSpeed = speed
        val touching = { v: Vehicle -> !v.hit && overlaps(steered.playerX, py, PLAYER_WIDTH, PLAYER_LENGTH, v.x, v.y, v.kind.width, v.kind.length) }
        if (vehicles.any(touching)) {
            if (hitAge >= SAFE_SECONDS) {
                lives--
                hitAge = 0f
                knockedSpeed = max(speed * KNOCK_SLOWDOWN, BRAKE_SPEED)
                combo = 0
                comboTime = 0f
            }
            vehicles = vehicles.map { if (touching(it)) it.copy(hit = true) else it }
        }
        val crashed = lives <= 0
        val milestones = km.toInt()

        return s.copy(
            status = if (crashed) RacerStatus.Crashed else RacerStatus.Running,
            speed = if (crashed) 0f else knockedSpeed,
            lives = lives,
            hitAge = hitAge,
            braking = if (crashed) false else s.braking,
            gas = if (crashed) false else s.gas,
            steering = if (crashed) 0f else s.steering,
            sideSpeed = if (crashed) 0f else side,
            playerX = steered.playerX,
            lastX = steered.playerX,
            lean = if (crashed) 0f else lean,
            distance = distance,
            points = points,
            vehicles = vehicles,
            nextId = nextId,
            spawnIn = spawnIn,
            lastRow = lastRow,
            time = time,
            closePasses = closePasses,
            combo = combo,
            comboTime = comboTime,
            popups = popups,
            milestones = milestones,
        )
    }

    /**
     * What to draw [t] (0..1) of the way from step [a] to the step after it, [b]: where your car,
     * the road and the traffic are between the two. The game moves in steps of [STEP], but the
     * screen shows frames at its own rate (60, 90 or 120 a second), so a frame usually falls
     * between two steps; drawn this way, every frame moves on by the same amount and nothing
     * shudders. Only positions are blended: everything else is [b]'s.
     */
    fun between(a: RacerState, b: RacerState, t: Float): RacerState {
        if (a.status != b.status || t >= 1f) return b
        val k = t.coerceAtLeast(0f)
        fun mix(x: Float, y: Float) = x + (y - x) * k
        val before = a.vehicles.associateBy { it.id }
        val x = mix(a.playerX, b.playerX)
        return b.copy(
            playerX = x,
            lastX = x,
            sideSpeed = mix(a.sideSpeed, b.sideSpeed),
            lean = mix(a.lean, b.lean),
            speed = mix(a.speed, b.speed),
            distance = mix(a.distance, b.distance),
            time = mix(a.time, b.time),
            crashAge = mix(a.crashAge, b.crashAge),
            vehicles = b.vehicles.map { v ->
                val w = before[v.id] ?: return@map v
                v.copy(x = mix(w.x, v.x), y = mix(w.y, v.y))
            },
        )
    }

    private fun agePopups(popups: List<RacerPopup>) = popups.map { it.copy(age = it.age + STEP, y = it.y - 12f * STEP) }.filter { it.age < 1.1f }

    fun sameDirectionLanes(mode: RoadMode) = if (mode == RoadMode.TwoWay) 2 until LANES else 0 until LANES

    /** How many traffic colours there are; the screen picks the paint. */
    const val TRAFFIC_COLORS = 8
}
