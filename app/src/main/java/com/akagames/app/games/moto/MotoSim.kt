package com.akagames.app.games.moto

import kotlin.math.abs
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin
import kotlin.random.Random

/** Endless one-way traffic, a two-way road with oncoming lanes, or a race against the clock. */
enum class MotoMode(val label: String, val blurb: String) {
    Endless("ENDLESS", "One-way traffic. Ride as far and as fast as you can."),
    TwoWay("TWO-WAY", "Oncoming traffic on the left. Riding there scores double."),
    TimeTrial("TIME TRIAL", "Reach each checkpoint before the clock runs out."),
}

/** Where you ride: each has its own roadside, sky and light. */
enum class MotoScene(val label: String) {
    Countryside("Countryside"),
    Snow("Snowy Pass"),
    City("Night City"),
    Desert("Desert Canyon"),
}

enum class MotoStatus { Ready, Running, Paused, Crashed, TimeUp }

/** The traffic's vehicles, sized to their 3D models: hatchback, saloon, coupé, SUV, van, lorry and bus. */
enum class MotoVehicle(val length: Float, val width: Float) {
    Hatch(3.7f, 1.78f), Saloon(4.6f, 1.85f), Coupe(4.4f, 1.85f), Pickup(4.5f, 2.0f), Van(5.4f, 2.0f), Lorry(8.6f, 2.45f), Bus(11f, 2.5f),
}

/** One vehicle on the road, in road coordinates: [s] metres along it, [d] metres across (right is +). */
class MotoCar(
    val id: Int,
    val kind: MotoVehicle,
    var lane: Int,
    var s: Float,
    var d: Float,
    /** m/s along its own direction of travel. */
    var speed: Float,
    /** Its cruising speed, which it goes back to when the road ahead clears. */
    val cruise: Float,
    val oncoming: Boolean,
    val color: Int,
) {
    /** The lane it is moving into, or -1, and how long it blinks before it moves. */
    var targetLane = -1
    var signal = 0f
    var braking = false
    /** Counted once it is behind you. */
    var passed = false
    /** True once you have knocked into it: it costs a life only once, and you ride through it. */
    var hit = false
    /** Added to its cruising speed, m/s: drivers in a line of traffic that closes the road spread out. */
    var hurry = 0f
    /** Moving aside for your horn: it pulls over briskly. */
    var yielding = false
}

/** Points floating up after a near miss. */
class MotoPopup(val text: String, val d: Float, var age: Float = 0f)

/**
 * Moto Rush: a motorbike ride along an endless highway. Pure Kotlin and mutable, advanced by the
 * screen's frames; tested without a screen.
 *
 * The road has [LANES] lanes of [LANE] metres; [d] runs across it from the centre (right is +).
 * On the two-way road the two left lanes are oncoming.
 */
class MotoSim(
    val mode: MotoMode,
    val scene: MotoScene,
    val spec: BikeSpec,
    seed: Int,
) {
    private val random = Random(seed)

    var status = MotoStatus.Ready
        private set

    /** Where you are: metres along the road and across it. */
    var s = 0f
        private set
    var d = LANE * 0.5f
        private set
    /** m/s. */
    var speed = START_SPEED
        private set
    /** Sideways speed in m/s, and how far the bike leans (radians, right is +). */
    var sideSpeed = 0f
        private set
    var lean = 0f
        private set

    // Controls, set by the screen.
    var throttle = false
    var brake = false
    /** -1 (left) to 1 (right). */
    var steer = 0f

    var time = 0f
        private set
    var points = 0f
        private set
    val score get() = points.toInt()
    var nearMisses = 0
        private set
    var combo = 0
        private set
    private var comboTime = 0f
    /** Seconds above [HIGH_SPEED] in a row. */
    var highSpeedTime = 0f
        private set
    var topSpeedReached = 0f
        private set
    val popups = ArrayList<MotoPopup>()

    /** Time trial: seconds left, checkpoints reached, and where the next one is. */
    var timeLeft = if (mode == MotoMode.TimeTrial) FIRST_TIME else 0f
        private set
    var checkpoints = 0
        private set
    val nextCheckpoint get() = (checkpoints + 1) * CHECKPOINT_EVERY

    /** Lives left: each knock costs one, and the last ends the ride. */
    var lives = LIVES
        private set
    /** Seconds since the last knock. */
    var hitAge = 99f
        private set
    /** Knocks taken this ride, for the screen's sounds and banner. */
    var knocks = 0
        private set
    /** True for a moment after a knock, while nothing can hit you. */
    val shielded get() = !isOver && hitAge < SAFE_SECONDS

    /** Seconds since the crash, the vehicle you hit, and how far you slid sideways. */
    var crashAge = 0f
        private set
    var crashedInto: MotoCar? = null
        private set

    val cars = ArrayList<MotoCar>()
    private var nextId = 1
    /** Where the next row of traffic goes, metres along the road. */
    private var nextRow = 70f
    private var lastRow = emptySet<Int>()

    val km get() = s / 1000f
    val kmh get() = speed * 3.6f

    /** The engine's revs and gear, for its sound and the dashboard. */
    val gearbox = MotoGearbox(spec.bike.engine(), spec.topSpeed * 3.6f, cvt = spec.bike == Bike.Breeze)
    val isOver get() = status == MotoStatus.Crashed || status == MotoStatus.TimeUp
    /** True while riding in an oncoming lane, which doubles the points. */
    val wrongWay get() = mode == MotoMode.TwoWay && d < 0f
    val highSpeed get() = kmh >= HIGH_SPEED_KMH

    init {
        // A few cars already on the road ahead.
        while (nextRow < s + 150f) spawnRow()
    }

    fun start() {
        if (status == MotoStatus.Ready || status == MotoStatus.Paused) status = MotoStatus.Running
    }

    fun pause() {
        if (status == MotoStatus.Running) status = MotoStatus.Paused
        throttle = false
        brake = false
        steer = 0f
    }

    /** Moves everything on by [dt] seconds, in small steps. */
    fun advance(dt: Float) {
        var left = dt.coerceAtMost(0.1f)
        while (left > 1e-5f) {
            val h = min(left, STEP)
            step(h)
            left -= h
        }
        val riding = status == MotoStatus.Running
        gearbox.update(dt.coerceAtMost(0.1f), if (riding || status == MotoStatus.Paused) kmh else 0f, riding && throttle, riding && brake)
    }

    private fun step(dt: Float) {
        popups.forEach { it.age += dt }
        popups.removeAll { it.age > 1.2f }
        if (status == MotoStatus.Crashed || status == MotoStatus.TimeUp) {
            crashAge += dt
            // Slide to a stop; the traffic carries on.
            speed = (speed - 14f * dt).coerceAtLeast(0f)
            s += speed * dt
            moveTraffic(dt)
            return
        }
        if (status != MotoStatus.Running) return
        time += dt
        hitAge += dt

        // Speed: the throttle pulls hard at first and fades towards the top speed.
        val top = spec.topSpeed
        speed = when {
            brake -> (speed - spec.braking * dt).coerceAtLeast(0f)
            throttle -> {
                val r = (speed / top).coerceIn(0f, 1f)
                (speed + spec.acceleration * (1f - r * r) * dt).coerceAtMost(top)
            }
            else -> (speed - (0.9f + speed * 0.018f) * dt).coerceAtLeast(0f)
        }
        topSpeedReached = max(topSpeedReached, kmh)

        // Across the road: quicker at speed, and the bike leans into it.
        val reach = (2.2f + speed * 0.12f).coerceAtMost(7.2f) * spec.handling * (speed / (speed + 2f))
        val target = steer.coerceIn(-1f, 1f) * reach
        sideSpeed += (target - sideSpeed) * min(1f, dt * 7f)
        d += sideSpeed * dt
        val edge = ROAD_HALF + SHOULDER - BIKE_HALF_WIDTH
        if (abs(d) > edge) {
            // Scraping the rail slows you down.
            d = d.coerceIn(-edge, edge)
            sideSpeed = 0f
            speed = (speed - 6f * dt).coerceAtLeast(0f)
        }
        val wantLean = (sideSpeed / 7.2f).coerceIn(-1f, 1f) * MAX_LEAN * (speed / (speed + 6f))
        lean += (wantLean - lean) * min(1f, dt * 8f)
        s += speed * dt

        moveTraffic(dt)
        while (nextRow < s + SPAWN_AHEAD) spawnRow()
        cars.removeAll { it.s < s - 60f || it.s > s + SPAWN_AHEAD + 120f }

        // Points: more the faster you go, half again over 100 km/h, double on the wrong side.
        val kmhNow = kmh
        if (kmhNow > 30f) points += kmhNow / 10f * dt * (if (highSpeed) 1.5f else 1f) * (if (wrongWay) 2f else 1f)
        highSpeedTime = if (highSpeed) highSpeedTime + dt else 0f
        comboTime = (comboTime - dt).coerceAtLeast(0f)
        if (comboTime == 0f) combo = 0

        // Near misses, then crashes.
        for (c in cars) {
            if (c.passed || c.s + c.kind.length / 2 > s - BIKE_HALF_LENGTH) continue
            c.passed = true
            val gap = abs(c.d - d) - c.kind.width / 2 - BIKE_HALF_WIDTH
            // One you have just ridden into was no miss.
            if (!c.hit && gap < NEAR_MISS_GAP && kmhNow >= NEAR_MISS_KMH) {
                combo++
                comboTime = COMBO_SECONDS
                nearMisses++
                val bonus = NEAR_MISS_POINTS * combo.coerceAtMost(5) * (if (c.oncoming) 2 else 1)
                points += bonus
                popups += MotoPopup(if (combo > 1) "NEAR MISS +$bonus  x$combo" else "NEAR MISS +$bonus", c.d)
            }
        }
        // A knock costs a life, slows you and bumps you off the vehicle, then leaves you a moment to
        // get clear (anything you touch meanwhile you ride through). The last life ends the ride.
        val touching = cars.filter { c ->
            !c.hit && abs(c.s - s) < c.kind.length / 2 + BIKE_HALF_LENGTH - 0.15f &&
                abs(c.d - d) < c.kind.width / 2 + BIKE_HALF_WIDTH - 0.08f
        }
        touching.forEach { it.hit = true }
        val hit = touching.firstOrNull()?.takeIf { hitAge >= SAFE_SECONDS }
        if (hit != null && lives > 1) {
            lives--
            knocks++
            hitAge = 0f
            speed *= KNOCK_SLOWDOWN
            sideSpeed = if (d >= hit.d) 3f else -3f
            combo = 0
            comboTime = 0f
        } else if (hit != null) {
            lives = 0
            knocks++
            hitAge = 0f
            status = MotoStatus.Crashed
            crashedInto = hit
            throttle = false; brake = false; steer = 0f
            sideSpeed = 0f
            speed *= 0.45f
            return
        }

        if (mode == MotoMode.TimeTrial) {
            if (s >= nextCheckpoint) {
                checkpoints++
                timeLeft += checkpointTime(checkpoints)
                points += CHECKPOINT_POINTS
                popups += MotoPopup("CHECKPOINT  +${checkpointTime(checkpoints).toInt()} s", d)
            }
            timeLeft = (timeLeft - dt).coerceAtLeast(0f)
            if (timeLeft == 0f) {
                status = MotoStatus.TimeUp
                throttle = false; brake = false; steer = 0f
            }
        }
    }

    /**
     * Sounds the horn: the nearest vehicle ahead in your path, going your way, pulls into a free lane
     * beside it, the one away from you if both are free, never closing the road. Returns the vehicle
     * that moves, or null if nobody is there or there is no room.
     */
    fun honk(): MotoCar? {
        if (status != MotoStatus.Running) return null
        val front = cars.filter { c ->
            !c.oncoming && !c.hit && c.targetLane < 0 && c.s > s && c.s - s < HORN_REACH && abs(c.d - d) < c.kind.width / 2 + 0.9f
        }.minByOrNull { it.s } ?: return null
        val lanes = listOf(front.lane - 1, front.lane + 1).filter { l ->
            l in sameDirectionLanes() &&
                cars.none { o -> o !== front && (o.lane == l || o.targetLane == l) && abs(o.s - front.s) < (o.kind.length + front.kind.length) / 2 + 5f } &&
                front.targetLane.let { was -> front.targetLane = l; val closes = wall(front) != null; front.targetLane = was; !closes }
        }.sortedByDescending { abs(laneCenter(it) - d) }
        val lane = lanes.firstOrNull() ?: return null
        front.targetLane = lane
        front.signal = 0.15f
        front.yielding = true
        return front
    }

    private fun moveTraffic(dt: Float) {
        val km = this.km
        for (c in cars) {
            // Keep a gap behind whatever is ahead in the same lane.
            var want = (c.cruise + c.hurry).coerceIn(MIN_TRAFFIC, MAX_TRAFFIC)
            for (o in cars) {
                if (o === c || o.oncoming != c.oncoming) continue
                if (o.lane != c.lane && o.targetLane != c.lane) continue
                val ahead = if (c.oncoming) c.s - o.s else o.s - c.s
                val room = ahead - (c.kind.length + o.kind.length) / 2
                if (ahead > 0f && room < 14f) want = min(want, o.speed * (room / 14f).coerceIn(0.3f, 1f))
            }
            // Traffic catching you up from behind in your lane holds back rather than running you down.
            if (!c.oncoming && c.s < s && abs(c.d - d) < c.kind.width / 2 + 1.2f && s - c.s < c.kind.length / 2 + 9f) {
                want = min(want, speed * 0.9f)
            }
            c.braking = want < c.speed - 0.5f
            c.speed += (want - c.speed).coerceIn(-7f * dt, 3f * dt)
            c.s += if (c.oncoming) -c.speed * dt else c.speed * dt

            if (c.targetLane >= 0) {
                if (c.signal > 0f) c.signal = (c.signal - dt).coerceAtLeast(0f)
                else {
                    val tx = laneCenter(c.targetLane)
                    val move = (if (c.yielding) YIELD_SIDE_SPEED else 1.7f) * dt
                    c.d = if (abs(tx - c.d) <= move) tx else c.d + move * (if (tx > c.d) 1 else -1)
                    if (c.d == tx) { c.lane = c.targetLane; c.targetLane = -1; c.yielding = false }
                }
            }
        }
        // A line of traffic that has closed the road spreads out again where it is least tight: those
        // in front of the widest gap speed up a little and those behind it ease off.
        for (w in walls()) {
            var split = 1
            for (k in 2 until w.size) if (w[k - 1].s - w[k].s > w[split - 1].s - w[split].s) split = k
            for ((k, c) in w.withIndex()) {
                c.hurry = if (k < split) min(c.hurry + WALL_EASE * dt, WALL_SPREAD) else max(c.hurry - WALL_EASE * dt, -WALL_SPREAD)
            }
        }
        // From the second kilometre some drivers change lane, blinking first. Never right beside you.
        if (km > 1f && status == MotoStatus.Running) {
            for (c in cars) {
                if (c.oncoming || c.targetLane >= 0 || c.s < s + 35f) continue
                if (random.nextFloat() > dt * 0.18f * (1f + km * 0.25f).coerceAtMost(2.5f)) continue
                val options = listOf(c.lane - 1, c.lane + 1).filter { l ->
                    l in sameDirectionLanes() && cars.none { o -> o !== c && (o.lane == l || o.targetLane == l) && abs(o.s - c.s) < 16f } &&
                        // Never a move that would close the road.
                        c.targetLane.let { was -> c.targetLane = l; val closes = wall(c) != null; c.targetLane = was; !closes }
                }
                if (options.isNotEmpty()) {
                    c.targetLane = options[random.nextInt(options.size)]
                    c.signal = SIGNAL_SECONDS
                }
            }
        }
    }

    private fun sameDirectionLanes() = if (mode == MotoMode.TwoWay) 2 until LANES else 0 until LANES

    /**
     * A wall of traffic ahead: vehicles going your way, each too close to one in the next lane to
     * ride between them comfortably, linked right across every lane you could pass in. Returns its
     * vehicles, front first, or null. Vehicles you have knocked into, or that are behind you, don't
     * count. With [through], only a wall that vehicle is part of.
     */
    fun wall(through: MotoCar? = null): List<MotoCar>? = walls(through).firstOrNull()

    private fun walls(through: MotoCar? = null): List<List<MotoCar>> {
        val lanes = sameDirectionLanes()
        val ahead = cars.filter { !it.oncoming && !it.hit && it.s + it.kind.length / 2 > s - BIKE_HALF_LENGTH }
        if (ahead.size < lanes.count()) return emptyList()
        fun touches(a: MotoCar, la: Int, b: MotoCar) =
            abs(la - b.lane) <= 1 || (b.targetLane >= 0 && abs(la - b.targetLane) <= 1)
        fun linked(a: MotoCar, b: MotoCar) =
            abs(a.s - b.s) - (a.kind.length + b.kind.length) / 2 < SLIP_GAP &&
                (touches(a, a.lane, b) || (a.targetLane >= 0 && touches(a, a.targetLane, b)))
        val seen = BooleanArray(ahead.size)
        val found = ArrayList<List<MotoCar>>()
        for (start in ahead.indices) {
            if (seen[start] || (through != null && ahead[start] !== through)) continue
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
            val covered = HashSet<Int>()
            for (k in group) ahead[k].let { covered += it.lane; if (it.targetLane >= 0) covered += it.targetLane }
            // One vehicle alone, even across two lanes, leaves room to ride by.
            if (group.size > 1 && lanes.all { it in covered }) found += group.map { ahead[it] }.sortedByDescending { it.s }
        }
        return found
    }

    /** A row of one or two vehicles, never closing every lane. */
    private fun spawnRow() {
        val km = nextRow / 1000f
        val count = if (random.nextFloat() < pairChance(km)) 2 else 1
        val row = HashSet<Int>()
        for (lane in (0 until LANES).shuffled(random)) {
            if (row.size >= count) break
            if ((lastRow + row + lane).size >= LANES) continue
            if (cars.any { (it.lane == lane || it.targetLane == lane) && abs(it.s - nextRow) < 18f }) continue
            val oncoming = mode == MotoMode.TwoWay && lane < 2
            val kind = when (random.nextInt(20)) {
                in 0..3 -> MotoVehicle.Hatch
                in 4..8 -> MotoVehicle.Saloon
                9, 10 -> MotoVehicle.Coupe
                11, 12 -> MotoVehicle.Pickup
                13, 14, 15 -> MotoVehicle.Van
                16, 17 -> MotoVehicle.Lorry
                else -> MotoVehicle.Bus
            }
            val big = kind == MotoVehicle.Lorry || kind == MotoVehicle.Bus
            val cruise = (if (big) 15f else 17.5f) + random.nextFloat() * (if (big) 5f else 9f)
            val car = MotoCar(nextId, kind, lane, nextRow, laneCenter(lane), cruise, cruise, oncoming, random.nextInt(1000))
            // Never one that would close the road with the traffic already there.
            if (!oncoming) {
                cars += car
                val closes = wall(car) != null
                cars.remove(car)
                if (closes) continue
            }
            nextId++
            row += lane
            cars += car
        }
        if (row.isNotEmpty()) lastRow = row
        nextRow += rowSpacing(km) * (0.7f + random.nextFloat() * 0.6f)
    }

    /** For tests: puts a vehicle on the road. */
    internal fun place(kind: MotoVehicle, lane: Int, s: Float, speed: Float, oncoming: Boolean = false): MotoCar {
        val c = MotoCar(nextId++, kind, lane, s, laneCenter(lane), speed, speed, oncoming, 0)
        cars += c
        return c
    }

    /** For tests: clears the traffic and stops new traffic for [metres]. */
    internal fun clearRoad(metres: Float = 100_000f) {
        cars.clear()
        nextRow = s + metres
    }

    /** For tests: sets the lives left. */
    internal fun setLives(n: Int) {
        lives = n
    }

    /** For tests: sets the time trial's clock. */
    internal fun setClock(seconds: Float) {
        timeLeft = seconds
    }

    /** For tests: moves you. */
    internal fun teleport(s: Float, d: Float, speed: Float) {
        this.s = s
        this.d = d
        this.speed = speed
    }

    companion object {
        const val STEP = 1f / 120f
        const val LANES = 4
        const val LANE = 3.5f
        const val ROAD_HALF = LANES * LANE / 2
        /** Room beside the outer lanes, before the rail. */
        const val SHOULDER = 1.4f
        const val BIKE_HALF_WIDTH = 0.38f
        const val BIKE_HALF_LENGTH = 1.0f
        const val START_SPEED = 0f
        const val MAX_LEAN = 0.5f
        const val HIGH_SPEED_KMH = 100f
        const val NEAR_MISS_KMH = 80f
        /** A near miss leaves less than this gap, in metres. */
        const val NEAR_MISS_GAP = 1.0f
        const val NEAR_MISS_POINTS = 100
        const val COMBO_SECONDS = 3f
        const val SIGNAL_SECONDS = 1.2f
        /** Metres ahead a driver hears your horn. */
        const val HORN_REACH = 70f
        /** Metres a second a driver who heard your horn moves across. */
        const val YIELD_SIDE_SPEED = 3.6f
        const val SPAWN_AHEAD = 260f

        const val FIRST_TIME = 60f
        const val CHECKPOINT_EVERY = 2500f
        const val CHECKPOINT_POINTS = 500

        fun laneCenter(lane: Int) = -ROAD_HALF + LANE * (lane + 0.5f)
        fun laneOf(d: Float) = floor((d + ROAD_HALF) / LANE).toInt().coerceIn(0, LANES - 1)

        /** Metres between rows of traffic: closer together the further you ride. */
        fun rowSpacing(km: Float) = (85f - km * 6f).coerceAtLeast(40f)

        /** The chance a row of traffic has two vehicles rather than one, rising slowly with the kilometres. */
        fun pairChance(km: Float) = (0.15f + km * 0.04f).coerceAtMost(0.4f)

        /** Lives at the start of a ride, and how long after a knock nothing can hit you. */
        const val LIVES = 3
        const val SAFE_SECONDS = 2.2f
        /** A knock leaves you at this share of your speed. */
        const val KNOCK_SLOWDOWN = 0.6f

        /** The gap, front to back, between vehicles in neighbouring lanes that you can comfortably ride through, metres. */
        const val SLIP_GAP = 10f
        /** Traffic in a line that closes the road spreads out by up to this much, m/s, changing by WALL_EASE a second. */
        const val WALL_SPREAD = 8f
        const val WALL_EASE = 10f
        /** The slowest and fastest the traffic goes, m/s. */
        const val MIN_TRAFFIC = 10f
        const val MAX_TRAFFIC = 34f

        /** Seconds added at each checkpoint: a little less each time. */
        fun checkpointTime(n: Int) = (40f - n * 2f).coerceAtLeast(26f)

        /** Coins for a ride. */
        fun coinsFor(score: Int) = score / 8

        // ---- The road's shape, shared with the renderer ----

        /** The road runs straight for the first kilometre, then the bends ease in over the next one. */
        fun bendAmount(s: Float): Float {
            val t = ((s - 1000f) / 1000f).coerceIn(0f, 1f)
            return t * t * (3f - 2f * t)
        }

        /** How sharply the road bends at [s] metres (1/m, right is +). */
        fun curvature(s: Float) = bendAmount(s) * (0.0022f * sin(s / 260f) + 0.0011f * sin(s / 97f + 1.3f))
    }
}
