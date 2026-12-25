package com.akagames.app.games.racer.city

import com.akagames.app.games.racer.city.CityMap.BLOCK
import com.akagames.app.games.racer.city.CityMap.LANE_CENTER
import com.akagames.app.games.racer.city.CityMap.ROAD_HALF
import kotlin.math.abs
import kotlin.math.atan
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sign
import kotlin.math.sin
import kotlin.math.sqrt
import kotlin.math.tan
import kotlin.random.Random

enum class Gear { Drive, Reverse }

enum class CityStatus { Ready, Running, Paused, Won, Failed }

/** A box in the world: centre, heading (0 north, clockwise) and half sizes. */
class Box(var x: Float, var y: Float, var heading: Float, val halfLength: Float, val halfWidth: Float)

/** One other car on the streets. It follows its lane from crossing to crossing and obeys the lights. */
class TrafficCar(
    val id: Int,
    val kind: Int,
    val color: Int,
    val length: Float,
    val width: Float,
    val cruise: Float,
) {
    /** The crossing it left, the way it is going, and how far it is past that crossing's centre. */
    var ai = 0
    var aj = 0
    var dir = Dir.North
    var s = 0f
    /** Where it turns at the next crossing. */
    var next = Dir.North
    var inJunction = false
    /** Progress through the turn, 0 to 1. */
    var u = 0f
    var speed = 0f
    var x = 0f
    var y = 0f
    var heading = 0f
    var braking = false
    var stunned = 0f
    var stuck = 0f
    var ghost = 0f
    /** Seconds since it appeared, for a fade-in. */
    var age = 0f
    /** Seconds left pulled over for your horn, and how far towards the kerb it has moved, in metres. */
    var aside = 0f
    var shift = 0f

    /** -1 indicating left, 1 right, 0 straight on. */
    val signal get() = when (next) { dir.left() -> -1; dir.right() -> 1; else -> 0 }
}

data class CityResult(
    val won: Boolean,
    val reason: String,
    val stars: Int,
    val timeLeft: Float,
    val fuelLeft: Float,
    val damage: Float,
    val violations: Int,
)

/**
 * City Missions: one drive through the town. Mutable on purpose: it is stepped sixty times a
 * second and drawn straight from these fields, so nothing is copied per frame.
 *
 * The car is a simple bicycle model: the front wheels turn, the car follows them, and it turns
 * more tightly when slow. Knocks cost damage, the engine uses fuel, and the mission's own rules
 * (red lights, keeping right, a speed limit) are checked as you go.
 */
class CitySim(val mission: Mission, val spec: CarSpec, seed: Int = 1) {
    private val random = Random(seed)

    var status = CityStatus.Ready
        private set

    // ---- Your car ----
    var x = mission.start.x
        private set
    var y = mission.start.y
        private set
    var heading = mission.start.heading
        private set
    /** Metres a second along the heading; negative when reversing. */
    var speed = 0f
        private set
    var gear = Gear.Drive
    /** The steering wheel, -1 full left to 1 full right. */
    var steer = 0f
        set(value) { field = value.coerceIn(-1f, 1f) }
    var throttle = 0f
        set(value) { field = value.coerceIn(0f, 1f) }
    var brake = 0f
        set(value) { field = value.coerceIn(0f, 1f) }
    /** The angle of the front wheels, which follows [steer] quickly but not at once. */
    var wheelAngle = 0f
        private set
    var fuel = mission.fuel
        private set
    var damage = 0f
        private set

    // ---- The mission ----
    /** Seconds since the start. */
    var elapsed = 0f
        private set
    /** The town's clock, for the lights. Starts somewhere in the cycle so the lights differ each time. */
    var clock = random.nextFloat() * CityMap.CYCLE
        private set
    val timeLeft get() = (mission.timeLimit - elapsed).coerceAtLeast(0f)
    /** The next gate or spot for Reach and Tour. */
    var spotIndex = 0
        private set
    var violations = 0
        private set
    var hits = 0
        private set
    /** Strength of the last knock, for the shake and the sound. */
    var lastImpact = 0f
        private set
    var lastHitAt = -10f
        private set
    /** How long you have been parked correctly, or stopped in the target. */
    var holdTime = 0f
        private set
    var warning: String? = null
        private set
    private var warningUntil = 0f
    var result: CityResult? = null
        private set
    private var wrongSide = 0f
    private var overLimit = 0f
    private var lastCrossing: Pair<Int, Int>? = null

    val traffic = ArrayList<TrafficCar>()
    private var nextId = 0

    val parked: List<Box> = CityMap.parkedCars.map { b ->
        Box(b.x, b.y, if (b.vertical) 0f else HALF_PI, 2.15f, 0.9f)
    }

    /** Where the arrow points: the next gate, the stopping spot or the bay. */
    val target: Pair<Float, Float>
        get() = mission.bay?.let { it.x to it.y } ?: mission.spots.getOrNull(spotIndex)?.let { it.x to it.y } ?: (x to y)

    val currentSpot: Spot? get() = if (mission.goal == Goal.Park) null else mission.spots.getOrNull(spotIndex)

    val distanceToTarget get() = target.let { hypot(it.first - x, it.second - y) }

    init {
        repeat(mission.traffic) { spawn(initial = true) }
    }

    fun start() {
        if (status == CityStatus.Ready || status == CityStatus.Paused) status = CityStatus.Running
    }

    fun pause() {
        if (status == CityStatus.Running) {
            status = CityStatus.Paused
            throttle = 0f
            brake = 0f
        }
    }

    val isOver get() = status == CityStatus.Won || status == CityStatus.Failed

    /** Puts the car somewhere, standing still. For tests. */
    internal fun teleport(px: Float, py: Float, h: Float, v: Float = 0f) {
        x = px; y = py; heading = h; speed = v
        lastCrossing = CityMap.crossingAt(px, py)
    }

    /** Advances the drive by [dt] seconds, in steps of at most [STEP]. */
    fun advance(dt: Float) {
        var left = dt.coerceAtMost(0.25f)
        while (left > 1e-4f) {
            val h = min(left, STEP)
            step(h)
            left -= h
        }
    }

    fun step(dt: Float) {
        // Paused, the lights and the traffic wait as well.
        if (status == CityStatus.Paused) return
        // Traffic keeps moving behind the result panel and the start card, so the town feels alive.
        clock += dt
        stepTraffic(dt)
        if (status != CityStatus.Running) {
            if (isOver) coast(dt)
            return
        }
        elapsed += dt
        drive(dt)
        checkRules(dt)
        checkGoal(dt)
        if (status == CityStatus.Running) {
            when {
                damage >= 100f -> fail("The car is wrecked")
                elapsed >= mission.timeLimit -> fail("Out of time")
                fuel <= 0f && abs(speed) < 0.3f -> fail("Out of fuel")
            }
        }
        if (warning != null && elapsed > warningUntil) warning = null
    }

    // ---- Driving ----

    private fun drive(dt: Float) {
        val hasFuel = fuel > 0f
        val gas = if (hasFuel) throttle else 0f
        // The wheels follow the steering wheel at a limited rate.
        val wantAngle = steer * maxWheel(speed)
        val rate = 3.2f * dt
        wheelAngle += (wantAngle - wheelAngle).coerceIn(-rate, rate)

        val top = spec.topSpeed
        var a = 0f
        when (gear) {
            Gear.Drive -> {
                a += if (speed >= 0f) spec.acceleration * gas * (1f - (speed / top).coerceIn(0f, 1f)) else spec.braking * gas
            }
            Gear.Reverse -> {
                a -= if (speed <= 0f) spec.acceleration * 0.7f * gas * (1f - (-speed / REVERSE_TOP).coerceIn(0f, 1f)) else spec.braking * gas
            }
        }
        // Rolling resistance and air, and the engine holding back when you lift off.
        val drag = 0.25f + 0.0016f * speed * speed + if (gas < 0.05f) 0.9f else 0f
        val stop = drag + spec.braking * brake
        var v = speed + a * dt
        val dv = stop * dt
        v = if (abs(v) <= dv) 0f else v - sign(v) * dv
        // You can't roll backwards in drive or forwards in reverse without the engine.
        speed = v

        // Fuel: a little to idle, more for the gas, and more the faster the engine turns.
        val burn = (0.035f + gas * (0.5f + 0.55f * abs(speed) / top)) * spec.thirst
        fuel = (fuel - burn * dt).coerceAtLeast(0f)

        val yaw = speed / WHEELBASE * tan(wheelAngle) * spec.handling
        val nh = wrap(heading + yaw * dt)
        val nx = x + sin(nh) * speed * dt
        val ny = y + cos(nh) * speed * dt
        moveTo(nx, ny, nh, dt)
    }

    /** After the end the car rolls to a stop. */
    private fun coast(dt: Float) {
        if (speed == 0f) return
        val dv = 6f * dt
        speed = if (abs(speed) <= dv) 0f else speed - sign(speed) * dv
        val nx = x + sin(heading) * speed * dt
        val ny = y + cos(heading) * speed * dt
        if (clearOfWalls(nx, ny, heading) && hitBox(nx, ny, heading) == null) { x = nx; y = ny } else speed = 0f
    }

    private fun moveTo(nx: Float, ny: Float, nh: Float, dt: Float) {
        val ox = x
        val oy = y
        val oh = heading
        // Walls and kerbs: slide along them if you can, otherwise stop dead.
        when {
            clearOfWalls(nx, ny, nh) -> { x = nx; y = ny; heading = nh }
            clearOfWalls(ox, ny, nh) -> {
                x = ox; y = ny; heading = nh
                knock(abs(sin(nh) * speed))
                speed *= abs(cos(nh)) * 0.92f
            }
            clearOfWalls(nx, oy, nh) -> {
                x = nx; y = oy; heading = nh
                knock(abs(cos(nh) * speed))
                speed *= abs(sin(nh)) * 0.92f
            }
            clearOfWalls(ox, oy, nh) -> {
                heading = nh
                knock(abs(speed))
                speed *= -0.2f
            }
            else -> {
                knock(abs(speed))
                speed *= -0.2f
            }
        }
        // Parked cars and traffic: push apart along the shallowest side.
        repeat(2) {
            val hit = hitBox(x, y, heading) ?: return@repeat
            val (other, push) = hit
            val nxp = x + push.first
            val nyp = y + push.second
            if (clearOfWalls(nxp, nyp, heading)) { x = nxp; y = nyp } else { x = ox; y = oy }
            val len = hypot(push.first, push.second).coerceAtLeast(1e-4f)
            val nX = push.first / len
            val nY = push.second / len
            val ovx = other?.let { sin(it.heading) * it.speed } ?: 0f
            val ovy = other?.let { cos(it.heading) * it.speed } ?: 0f
            val rel = (sin(heading) * speed - ovx) * nX + (cos(heading) * speed - ovy) * nY
            knock(abs(rel))
            other?.let { it.stunned = 1.6f; it.speed *= 0.3f }
            speed = if (abs(rel) > 1.5f) speed * -0.25f else speed * 0.6f
        }
    }

    private fun knock(impact: Float) {
        // A touch or a slow nudge only bumps the cars apart; real knocks cost damage.
        if (impact < KNOCK_SPEED) return
        if (elapsed - lastHitAt < 0.35f && impact <= lastImpact) return
        lastImpact = impact
        lastHitAt = elapsed
        hits++
        damage = (damage + (impact - 1f) * 4f * spec.toughness).coerceAtMost(100f)
    }

    fun clearOfWalls(px: Float, py: Float, h: Float): Boolean {
        val hl = spec.length / 2
        val hw = spec.width / 2
        val fx = sin(h)
        val fy = cos(h)
        val rx = cos(h)
        val ry = -sin(h)
        for (a in SAMPLE_ALONG) for (b in SAMPLE_ACROSS) {
            val cx = px + fx * hl * a + rx * hw * b
            val cy = py + fy * hl * a + ry * hw * b
            if (CityMap.solidAt(cx, cy)) return false
        }
        return true
    }

    /** The first parked or moving car the player's box overlaps, and the push that separates them. */
    private fun hitBox(px: Float, py: Float, h: Float): Pair<TrafficCar?, Pair<Float, Float>>? {
        val me = Box(px, py, h, spec.length / 2, spec.width / 2)
        for (p in parked) {
            if (abs(p.x - px) > 8f || abs(p.y - py) > 8f) continue
            sat(me, p)?.let { return null to it }
        }
        for (t in traffic) {
            if (abs(t.x - px) > 12f || abs(t.y - py) > 12f) continue
            sat(me, Box(t.x, t.y, t.heading, t.length / 2, t.width / 2))?.let { return t to it }
        }
        return null
    }

    // ---- Rules ----

    private fun checkRules(dt: Float) {
        // Red lights: entering a crossing while your light is red.
        val c = CityMap.crossingAt(x, y)
        if (c != null && c != lastCrossing && lastCrossing == null && abs(speed) > 0.5f) {
            val ns = abs(cos(heading)) >= abs(sin(heading))
            if (CityMap.light(c.first, c.second, ns, clock) == CityMap.Light.Red) {
                violations++
                if (mission.failOnRedLight) fail("You ran a red light") else warn("Red light!")
            }
        }
        lastCrossing = c

        if (mission.keepRight) {
            val off = laneOffset()
            if (off != null && off < -0.5f && speed > 0.5f) {
                wrongSide += dt
                warn("Keep right!")
                if (wrongSide > 1.6f) fail("You drove on the wrong side")
            } else wrongSide = max(0f, wrongSide - dt * 2f)
        }

        mission.speedLimit?.let { limit ->
            if (abs(speed) > limit + 0.8f) {
                overLimit += dt
                warn("Slow down!")
                if (overLimit > 2.2f) fail("You broke the speed limit")
            } else overLimit = max(0f, overLimit - dt)
        }

        if (fuel in 0.01f..10f && mission.fuel > 10f && warning == null) warn("Low fuel", 1.2f)
    }

    /**
     * How far right of the centre line you are on a plain street, in metres (negative on the wrong
     * side), or null in a crossing, a car park or when you're not driving along the street.
     */
    fun laneOffset(): Float? {
        if (CityMap.crossingAt(x, y) != null || !CityMap.onStreet(x, y)) return null
        val fx = sin(heading)
        val fy = cos(heading)
        val i = Math.round(x / BLOCK)
        val j = Math.round(y / BLOCK)
        val onNs = abs(x - i * BLOCK) <= ROAD_HALF
        return when {
            onNs && abs(fy) > 0.6f -> (x - i * BLOCK) * sign(fy)
            !onNs && abs(fx) > 0.6f -> -(y - j * BLOCK) * sign(fx)
            else -> null
        }
    }

    private fun warn(text: String, seconds: Float = 1.4f) {
        warning = text
        warningUntil = elapsed + seconds
    }

    // ---- Goals ----

    private fun checkGoal(dt: Float) {
        when (mission.goal) {
            Goal.Reach, Goal.Tour -> {
                val spot = mission.spots.getOrNull(spotIndex) ?: return
                val inside = hypot(spot.x - x, spot.y - y) <= spot.radius
                if (!spot.stop) {
                    if (inside) spotIndex++
                    return
                }
                if (inside && abs(speed) < 0.6f) {
                    holdTime += dt
                    if (holdTime >= 0.5f) win()
                } else holdTime = 0f
            }
            Goal.Park -> {
                if (parkedWell() && abs(speed) < 0.4f) {
                    holdTime += dt
                    if (holdTime >= 1f) win()
                } else holdTime = 0f
            }
        }
    }

    /** True when every corner of the car is in the bay and the car lines up with it. */
    fun parkedWell(): Boolean {
        val bay = mission.bay ?: return false
        val hl = spec.length / 2
        val hw = spec.width / 2
        val fx = sin(heading)
        val fy = cos(heading)
        val rx = cos(heading)
        val ry = -sin(heading)
        val bx = if (bay.vertical) bay.width / 2 else bay.length / 2
        val by = if (bay.vertical) bay.length / 2 else bay.width / 2
        for (a in CORNERS) for (b in CORNERS) {
            val cx = x + fx * hl * a + rx * hw * b
            val cy = y + fy * hl * a + ry * hw * b
            if (abs(cx - bay.x) > bx + 0.25f || abs(cy - bay.y) > by + 0.25f) return false
        }
        val axis = if (bay.vertical) abs(fy) else abs(fx)
        return axis > cos(20f * PI_F / 180f)
    }

    /** How well you're parked, 0 to 1, for the bay's colour: corners inside, and alignment. */
    fun parkingProgress(): Float {
        val bay = mission.bay ?: return 0f
        val d = hypot(bay.x - x, bay.y - y)
        return if (parkedWell()) 1f else (1f - d / 12f).coerceIn(0f, 0.9f)
    }

    private fun win() {
        status = CityStatus.Won
        throttle = 0f
        val timeStar = if (mission.fuelStar) fuel >= mission.fuel * 0.35f else timeLeft >= mission.timeLimit * 0.3f
        val cleanStar = damage < 1f && violations == 0
        val stars = 1 + (if (timeStar) 1 else 0) + (if (cleanStar) 1 else 0)
        result = CityResult(true, "Mission complete", stars, timeLeft, fuel, damage, violations)
    }

    private fun fail(reason: String) {
        if (isOver) return
        status = CityStatus.Failed
        throttle = 0f
        result = CityResult(false, reason, 0, timeLeft, fuel, damage, violations)
    }

    // ---- Traffic ----

    private fun inGrid(i: Int, j: Int) = i in 0 until CityMap.COLS && j in 0 until CityMap.ROWS

    private fun chooseNext(t: TrafficCar) {
        val bi = t.ai + t.dir.dx
        val bj = t.aj + t.dir.dy
        val options = listOf(t.dir, t.dir.left(), t.dir.right()).filter { inGrid(bi + it.dx, bj + it.dy) }
        val straight = t.dir in options
        val roll = random.nextFloat()
        t.next = when {
            straight && roll < 0.5f -> t.dir
            else -> options.filter { it != t.dir }.let { if (it.isEmpty()) t.dir else it[random.nextInt(it.size)] }
        }
    }

    private fun junctionLength(t: TrafficCar) = when (t.next) {
        t.dir -> 2 * ROAD_HALF
        t.dir.right() -> 0.5f * PI_F * (ROAD_HALF - LANE_CENTER)
        else -> 0.5f * PI_F * (ROAD_HALF + LANE_CENTER)
    }

    private fun place(t: TrafficCar) {
        if (!t.inJunction) {
            val r = t.dir.right()
            t.x = t.ai * BLOCK + t.dir.dx * t.s + r.dx * (LANE_CENTER + t.shift)
            t.y = t.aj * BLOCK + t.dir.dy * t.s + r.dy * (LANE_CENTER + t.shift)
            t.heading = t.dir.heading
            return
        }
        val bx = (t.ai + t.dir.dx) * BLOCK
        val by = (t.aj + t.dir.dy) * BLOCK
        val d = t.dir
        val n = t.next
        val rd = d.right()
        val rn = n.right()
        val p0x = bx - d.dx * ROAD_HALF + rd.dx * LANE_CENTER
        val p0y = by - d.dy * ROAD_HALF + rd.dy * LANE_CENTER
        val p2x = bx + n.dx * ROAD_HALF + rn.dx * LANE_CENTER
        val p2y = by + n.dy * ROAD_HALF + rn.dy * LANE_CENTER
        val p1x: Float
        val p1y: Float
        if (n == d) {
            p1x = (p0x + p2x) / 2; p1y = (p0y + p2y) / 2
        } else {
            p1x = bx + (rd.dx + rn.dx) * LANE_CENTER; p1y = by + (rd.dy + rn.dy) * LANE_CENTER
        }
        val u = t.u.coerceIn(0f, 1f)
        val a = (1 - u) * (1 - u)
        val b = 2 * (1 - u) * u
        val c = u * u
        t.x = a * p0x + b * p1x + c * p2x
        t.y = a * p0y + b * p1y + c * p2y
        val dx = 2 * (1 - u) * (p1x - p0x) + 2 * u * (p2x - p1x)
        val dy = 2 * (1 - u) * (p1y - p0y) + 2 * u * (p2y - p1y)
        t.heading = atan2(dx, dy)
    }

    /**
     * Sounds the horn: the nearest car ahead of you in your lane, going your way, pulls onto the
     * shoulder and slows right down for a few seconds so you can get by. Not in a crossing, nor just
     * before one. Returns the car, or null if nobody is there.
     */
    fun honk(): TrafficCar? {
        if (status != CityStatus.Running) return null
        val fx = sin(heading)
        val fy = cos(heading)
        var best: TrafficCar? = null
        var bestAlong = HORN_REACH
        for (t in traffic) {
            if (t.ghost > 0f || t.inJunction || t.aside > 0f) continue
            if (BLOCK - ROAD_HALF - t.s < 12f) continue
            if (sin(t.heading) * fx + cos(t.heading) * fy < 0.7f) continue
            val dx = t.x - x
            val dy = t.y - y
            val along = dx * fx + dy * fy
            if (along <= 0f || along >= bestAlong) continue
            if (abs(dx * fy - dy * fx) > (t.width + spec.width) / 2 + 0.4f) continue
            best = t
            bestAlong = along
        }
        best?.aside = PULL_OVER_SECONDS
        return best
    }

    private fun stepTraffic(dt: Float) {
        for (t in traffic) {
            t.age += dt
            // A car that heard your horn eases onto the shoulder, then back into its lane before the crossing.
            if (t.aside > 0f) t.aside -= dt
            val toBox = BLOCK - ROAD_HALF - t.s
            val wantShift = if (t.aside > 0f && !t.inJunction && toBox > 8f) CityMap.SHOULDER_CENTER - LANE_CENTER else 0f
            val sideMove = 2.6f * dt
            t.shift = if (abs(wantShift - t.shift) <= sideMove) wantShift else t.shift + sideMove * (if (wantShift > t.shift) 1 else -1)
            if (t.ghost > 0f) t.ghost -= dt
            if (t.stunned > 0f) {
                t.stunned -= dt
                t.speed = max(0f, t.speed - 8f * dt)
                t.braking = true
                advanceTraffic(t, dt)
                continue
            }
            var want = t.cruise
            var waitingForLight = false
            if (!t.inJunction) {
                val stopS = BLOCK - CityMap.STOP_LINE - t.length / 2
                val toStop = stopS - t.s
                if (toStop > -0.3f) {
                    val bi = t.ai + t.dir.dx
                    val bj = t.aj + t.dir.dy
                    val light = CityMap.light(bi, bj, t.dir.northSouth, clock)
                    val mustStop = light == CityMap.Light.Red ||
                        (light == CityMap.Light.Amber && toStop > t.speed * t.speed / (2 * 5f)) ||
                        (t.next == t.dir.left() && oncoming(t, bi, bj))
                    if (mustStop) {
                        waitingForLight = true
                        want = min(want, if (toStop < 0.3f) 0f else sqrt(2 * 4.5f * toStop))
                    }
                }
                // Ease off for a turn.
                if (t.next != t.dir) {
                    val toBox = BLOCK - ROAD_HALF - t.s
                    if (toBox < 18f) want = min(want, 5.5f + toBox * 0.4f)
                }
            } else if (t.next != t.dir) want = min(want, 5.5f)
            if (t.aside > 0f) want = min(want, PULL_OVER_SPEED)

            val gap = gapAhead(t)
            if (gap < 40f) want = min(want, sqrt(2 * 4f * max(0f, gap - 2.2f)))

            t.braking = want < t.speed - 0.3f
            t.speed = if (t.speed < want) min(want, t.speed + 2.6f * dt) else max(want, t.speed - 7.5f * dt)

            if (t.speed < 0.2f && !waitingForLight) {
                t.stuck += dt
                if (t.stuck > 5f) { t.ghost = 2.5f; t.stuck = 0f }
            } else t.stuck = 0f

            advanceTraffic(t, dt)
        }
        // Cars that wander far away come back somewhere out of sight.
        for (t in traffic) {
            if (hypot(t.x - x, t.y - y) > FAR) respawn(t)
        }
    }

    /** True if a car is coming the other way towards crossing (bi, bj), so a left turn must wait. */
    private fun oncoming(t: TrafficCar, bi: Int, bj: Int): Boolean {
        val back = t.dir.opposite()
        val oi = bi + t.dir.dx
        val oj = bj + t.dir.dy
        for (o in traffic) {
            if (o === t || o.dir != back) continue
            val approaching = !o.inJunction && o.ai == oi && o.aj == oj && o.s > BLOCK - 34f
            val crossing = o.inJunction && o.ai + o.dir.dx == bi && o.aj + o.dir.dy == bj && o.next != o.dir.left()
            if (approaching || crossing) return true
        }
        // You count too, if you're coming the other way.
        val px = bi * BLOCK - x
        val py = bj * BLOCK - y
        val toward = (px * sin(heading) + py * cos(heading))
        if (speed > 1f && toward in 0f..30f && sin(heading) * back.dx + cos(heading) * back.dy > 0.8f) {
            val lateral = abs(px * cos(heading) - py * sin(heading))
            if (lateral < ROAD_HALF) return true
        }
        return false
    }

    /** Metres of clear road ahead of [t] in its lane, up to 40. */
    private fun gapAhead(t: TrafficCar): Float {
        val fx = sin(t.heading)
        val fy = cos(t.heading)
        var best = 40f
        fun consider(ox: Float, oy: Float, oh: Float, ol: Float, ow: Float) {
            val dx = ox - t.x
            val dy = oy - t.y
            val along = dx * fx + dy * fy
            if (along <= 0f || along > 40f) return
            val lateral = abs(dx * fy - dy * fx)
            if (lateral > (t.width + ow) / 2 + 0.5f) return
            if (sin(oh) * fx + cos(oh) * fy < -0.3f) return
            best = min(best, along - (t.length + ol) / 2)
        }
        if (t.ghost <= 0f) {
            for (o in traffic) if (o !== t && o.ghost <= 0f) consider(o.x, o.y, o.heading, o.length, o.width)
        }
        // Drivers stop for you, whichever way you face.
        val dx = x - t.x
        val dy = y - t.y
        val along = dx * fx + dy * fy
        if (along > 0f && along < 40f && abs(dx * fy - dy * fx) < (t.width + spec.width) / 2 + 0.6f) {
            best = min(best, along - (t.length + spec.length) / 2)
        }
        return best
    }

    private fun advanceTraffic(t: TrafficCar, dt: Float) {
        val move = t.speed * dt
        if (!t.inJunction) {
            t.s += move
            if (t.s >= BLOCK - ROAD_HALF) {
                t.inJunction = true
                t.shift = 0f
                t.u = (t.s - (BLOCK - ROAD_HALF)) / junctionLength(t)
            }
        } else {
            t.u += move / junctionLength(t)
        }
        if (t.inJunction && t.u >= 1f) {
            val extra = (t.u - 1f) * junctionLength(t)
            t.ai += t.dir.dx
            t.aj += t.dir.dy
            t.dir = t.next
            t.s = ROAD_HALF + extra
            t.inJunction = false
            chooseNext(t)
        }
        place(t)
    }

    private fun spawn(initial: Boolean) {
        val kind = when (random.nextInt(12)) { 0 -> 2; 1, 2 -> 1; else -> 0 }
        val (len, wid) = when (kind) { 2 -> 9.5f to 2.5f; 1 -> 5.4f to 2.0f; else -> 4.2f + random.nextFloat() * 0.5f to 1.8f }
        val t = TrafficCar(nextId++, kind, random.nextInt(TRAFFIC_COLORS), len, wid, if (kind == 2) 8f else 9f + random.nextFloat() * 4f)
        traffic.add(t)
        if (!respawn(t, initial)) traffic.remove(t)
    }

    /** Puts [t] on a random free lane away from you. Returns false if no place was found. */
    private fun respawn(t: TrafficCar, initial: Boolean = false): Boolean {
        repeat(40) {
            val dir = Dir.entries[random.nextInt(4)]
            val ai = random.nextInt(CityMap.COLS)
            val aj = random.nextInt(CityMap.ROWS)
            if (!inGrid(ai + dir.dx, aj + dir.dy)) return@repeat
            val s = ROAD_HALF + 8f + random.nextFloat() * (BLOCK - 2 * ROAD_HALF - 20f)
            val r = dir.right()
            val px = ai * BLOCK + dir.dx * s + r.dx * LANE_CENTER
            val py = aj * BLOCK + dir.dy * s + r.dy * LANE_CENTER
            val d = hypot(px - x, py - y)
            val behind = (px - x) * sin(heading) + (py - y) * cos(heading) < 0f
            val ok = if (initial) d > 26f else d in 50f..FAR - 20f && (behind || d > 110f)
            if (!ok) return@repeat
            if (traffic.any { it !== t && hypot(it.x - px, it.y - py) < 14f }) return@repeat
            t.ai = ai; t.aj = aj; t.dir = dir; t.s = s
            t.inJunction = false; t.u = 0f
            t.speed = if (initial) t.cruise * 0.6f else t.cruise
            t.stunned = 0f; t.stuck = 0f; t.ghost = 0f; t.age = if (initial) 5f else 0f
            t.aside = 0f; t.shift = 0f
            chooseNext(t)
            place(t)
            return true
        }
        return false
    }

    companion object {
        /** Metres ahead a driver hears your horn, and how long and how slowly they pull over. */
        const val HORN_REACH = 32f
        const val PULL_OVER_SECONDS = 4.5f
        const val PULL_OVER_SPEED = 2.2f

        const val STEP = 1f / 60f
        const val WHEELBASE = 2.6f
        /** The furthest the front wheels turn, in radians. */
        const val MAX_WHEEL = 0.62f
        const val REVERSE_TOP = 6f
        /** The fastest tilting the phone turns the car, in radians a second: a street corner in a little over a second. */
        const val TILT_YAW = 1.3f

        /**
         * How much of the steering wheel's travel a full lean of the phone gives at [speed] (m/s) with
         * [handling]: all of it when slow, for tight corners and parking, and less the faster you go,
         * so the car never turns faster than [TILT_YAW]. Without it, the same lean that eases you round
         * a corner at walking pace would whip the car round at speed, and every wobble of the hands
         * would swing it about.
         */
        fun tiltReach(speed: Float, handling: Float): Float {
            val v = abs(speed)
            if (v < 0.5f) return 1f
            // The wheel angle that turns at TILT_YAW: yaw = v / WHEELBASE * tan(angle) * handling.
            val angle = atan(TILT_YAW * WHEELBASE / (v * handling))
            val full = maxWheel(v)
            return (angle / full).coerceIn(0f, 1f)
        }
        /** Slower bumps than this (metres a second) cost no damage. */
        const val KNOCK_SPEED = 2.2f
        const val FAR = 170f
        const val TRAFFIC_COLORS = 10
        private val SAMPLE_ALONG = floatArrayOf(-1f, 0f, 1f)
        private val SAMPLE_ACROSS = floatArrayOf(-1f, 1f)
        private val CORNERS = floatArrayOf(-1f, 1f)

        /** How far the front wheels turn at full steering at [speed]: less the faster you go. */
        fun maxWheel(speed: Float) = MAX_WHEEL / (1f + abs(speed) / 22f)

        fun wrap(a: Float): Float {
            var h = a
            while (h > PI_F) h -= 2 * PI_F
            while (h < -PI_F) h += 2 * PI_F
            return h
        }

        /**
         * Separating-axis test for two boxes. Returns the push that moves [a] out of [b], or null if
         * they don't touch.
         */
        fun sat(a: Box, b: Box): Pair<Float, Float>? {
            var bestDepth = Float.MAX_VALUE
            var bx = 0f
            var by = 0f
            val axes = floatArrayOf(
                sin(a.heading), cos(a.heading), cos(a.heading), -sin(a.heading),
                sin(b.heading), cos(b.heading), cos(b.heading), -sin(b.heading),
            )
            val dx = b.x - a.x
            val dy = b.y - a.y
            for (k in 0 until 4) {
                val ax = axes[k * 2]
                val ay = axes[k * 2 + 1]
                val ra = radius(a, ax, ay)
                val rb = radius(b, ax, ay)
                val dist = dx * ax + dy * ay
                val depth = ra + rb - abs(dist)
                if (depth <= 0f) return null
                if (depth < bestDepth) {
                    bestDepth = depth
                    // Push a away from b.
                    val s = if (dist > 0f) -1f else 1f
                    bx = ax * s * (depth + 0.01f)
                    by = ay * s * (depth + 0.01f)
                }
            }
            return bx to by
        }

        private fun radius(b: Box, ax: Float, ay: Float): Float {
            val fx = sin(b.heading)
            val fy = cos(b.heading)
            return b.halfLength * abs(fx * ax + fy * ay) + b.halfWidth * abs(fy * ax - fx * ay)
        }
    }
}
