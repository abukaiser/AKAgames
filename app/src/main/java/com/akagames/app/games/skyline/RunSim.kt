package com.akagames.app.games.skyline

import kotlin.math.PI
import kotlin.math.floor
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sign

enum class RunStatus { Ready, Running, Paused, Over }

/** What just happened, for the sounds, the sparks and the buzz. */
enum class RunEvent { Step, Jump, Land, Slide, Swerve, Coin, Power, Stumble, Saved, Crash, Fall, Milestone, Flap }

/** What a run came to, for the missions. */
data class RunTally(
    val metres: Int = 0,
    val coins: Int = 0,
    val jumps: Int = 0,
    val slides: Int = 0,
    val powers: Int = 0,
    val score: Int = 0,
)

/**
 * One run over the rooftops: where the runner is and what happens to them. Drawing reads it; only
 * [advance] and the four moves change it. The same seed and the same moves give the same run at any
 * frame rate, because it always moves on in [STEP]s.
 */
class RunSim(seed: Int) {
    val course = RunCourse(seed)
    var status = RunStatus.Ready
        private set

    /** Metres run, metres right of the middle, and metres above the roof. */
    var s = 0f
        private set
    var x = 0f
        private set
    var z = 0f
        private set
    var lane = 1
        private set
    private var from = 1
    private var vz = 0f
    var grounded = true
        private set

    /** Seconds of slide left. */
    var sliding = 0f
        private set
    private var wantJump = 0f
    private var wantSlide = false

    /** Seconds since the last stumble; another one soon after it ends the run. */
    var stumbleAge = 99f
        private set

    /** Seconds for which nothing can hurt the runner, after a shield or a second chance. */
    var ghost = 0f
        private set
    var overAge = 0f
        private set
    var fell = false
        private set
    private var fellAt = 0f
    /** How many times this run has been carried on. */
    var carried = 0
        private set

    var magnet = 0f
        private set
    var double = 0f
        private set
    var shield = false
        private set
    /** Seconds of flight left. */
    var wings = 0f
        private set
    /** Coming down after a flight: slower than from a jump. */
    private var gliding = false

    /** Seconds since the app started this run, standing still or not: for things that sway and spin. */
    var clock = 0f
        private set
    private var points = 0f
    val score get() = points.toInt()
    var coins = 0
        private set
    private var jumps = 0
    private var slides = 0
    private var powers = 0
    private var left = 0f

    // Sideways speed, and where everything was one step ago.
    private var vx = 0f
    private var slip = 0f
    private var wasS = 0f
    private var wasX = 0f
    private var wasZ = 0f

    /**
     * Where the runner is at the very moment of a frame, between the last two steps. Drawing uses these:
     * a frame rarely falls just on a step, and the difference would be seen as a tremble.
     */
    val atS get() = wasS + (s - wasS) * part
    val atX get() = wasX + (x - wasX) * part + slip
    val atZ get() = wasZ + (z - wasZ) * part
    val atClock get() = (clock - STEP + left).coerceAtLeast(0f)
    private val part get() = (left / STEP).coerceIn(0f, 1f)

    /** How fast it goes sideways, -1 to 1. */
    val drift get() = (vx / SIDE_SPEED).coerceIn(-1f, 1f)

    /** Takes the runner somewhere else at once, with nothing drawn in between. */
    private fun placed() { wasS = s; wasX = x; wasZ = z }
    val speed get() = if (status == RunStatus.Running) RunCourse.speedAt(s) else 0f
    val tally get() = RunTally(s.toInt(), coins, jumps, slides, powers, score)

    /** Called for each [RunEvent] as it happens. */
    var onEvent: (RunEvent) -> Unit = {}

    init {
        course.extend(AHEAD)
    }

    fun start() {
        if (status == RunStatus.Ready || status == RunStatus.Paused) status = RunStatus.Running
    }

    fun pause() {
        if (status == RunStatus.Running) status = RunStatus.Paused
    }

    // ---- The four moves ----

    fun swerve(dir: Int) {
        if (status != RunStatus.Running || dir == 0) return
        val to = lane + dir.sign
        if (to !in 0 until RunCourse.LANES) return
        from = lane
        lane = to
        onEvent(RunEvent.Swerve)
    }

    /** Jumps now, or on landing if that is only a moment away. */
    fun jump() {
        if (status != RunStatus.Running) return
        wantJump = EARLY
        wantSlide = false
    }

    /** Slides; in the air, drops to the roof first. */
    fun slide() {
        if (status != RunStatus.Running) return
        wantJump = 0f
        wantSlide = true
        if (!grounded) vz = min(vz, -DROP)
    }

    /** Carries on after a crash, up to [CARRIES] times a run. */
    fun carryOn(): Boolean {
        if (status != RunStatus.Over || carried >= CARRIES) return false
        carried++
        // The next roof after the edge: the runner drifts on while falling, maybe past where it begins.
        if (fell) course.roofs.firstOrNull { it.start > fellAt - 1f }?.let { s = it.start + 1.5f }
        fell = false
        z = 0f; vz = 0f; grounded = true; sliding = 0f
        lane = nearestLane(); from = lane; x = RunCourse.laneX(lane)
        ghost = 2.5f
        gliding = false
        stumbleAge = 99f
        overAge = 0f
        vx = 0f; slip = 0f
        placed()
        status = RunStatus.Running
        return true
    }

    private fun nearestLane() = (0 until RunCourse.LANES).minBy { abs(RunCourse.laneX(it) - x) }

    // ---- Time ----

    fun advance(dt: Float) {
        if (status == RunStatus.Paused) return
        left += dt.coerceIn(0f, 0.1f)
        while (left >= STEP) {
            left -= STEP
            step()
        }
    }

    private fun step() {
        placed()
        slip -= slip * SLIP_RATE * STEP
        clock += STEP
        when (status) {
            RunStatus.Running -> run()
            RunStatus.Over -> {
                overAge += STEP
                if (fell && overAge < 2f) { vz -= GRAVITY * STEP; z += vz * STEP; s += 3f * STEP }
            }
            else -> Unit
        }
    }

    private fun run() {
        val ds = RunCourse.speedAt(s) * STEP
        val before = s.toInt() / MILESTONE
        val foot = strideAt(s)
        s += ds
        if (grounded && sliding <= 0f && floor(strideAt(s) / PI.toFloat() + 0.5f) > floor(foot / PI.toFloat() + 0.5f)) onEvent(RunEvent.Step)
        points += ds * (if (double > 0f) 2 else 1)
        if (s.toInt() / MILESTONE > before) onEvent(RunEvent.Milestone)
        course.extend(s + AHEAD)
        course.trim(s - BEHIND)

        magnet = max(0f, magnet - STEP)
        double = max(0f, double - STEP)
        ghost = max(0f, ghost - STEP)
        if (wings > 0f) {
            wings = max(0f, wings - STEP)
            // Down again, with a moment to find a way through.
            if (wings == 0f) { ghost = max(ghost, 2.4f); gliding = true }
        }
        stumbleAge += STEP

        val target = RunCourse.laneX(lane)
        // Like a spring without a bounce: it sets off and arrives gently, but is quick on the way.
        vx += ((target - x) * PULL * PULL - 2f * PULL * vx) * STEP
        x += vx * STEP
        upAndDown()
        if (status == RunStatus.Running && wings <= 0f) hits()
        if (status == RunStatus.Running) divers(ds)
        if (status == RunStatus.Running) pickUp()
    }

    /** A beat of wings as something dives in. */
    private fun divers(ds: Float) {
        for (i in course.obstacles.indices) {
            val away = course.obstacles[i].s - s
            if (away > NEAR) return
            if (course.obstacles[i].kind == Hurdle.Diver && away > NEAR - ds) return onEvent(RunEvent.Flap)
        }
    }

    private fun upAndDown() {
        if (wings > 0f) {
            // Up gently, and then level.
            wantJump = 0f; wantSlide = false; sliding = 0f; grounded = false
            vz += ((FLY_HEIGHT - z) * 30f - 11f * vz) * STEP
            z += vz * STEP
            return
        }
        wantJump -= STEP
        if (grounded) {
            if (!course.roofAt(s, EDGE)) {
                // Off the end of the roof: a jump asked for just now still counts.
                if (wantJump > 0f) return leap()
                if (shield || ghost > 0f) return saved(true)
                fell = true; fellAt = s
                vz = -1f
                return end(RunEvent.Fall)
            }
            if (wantJump > 0f) return leap()
            if (wantSlide) {
                wantSlide = false
                if (sliding <= 0f) { slides++; onEvent(RunEvent.Slide) }
                sliding = SLIDE_TIME
            }
            sliding = max(0f, sliding - STEP)
        } else {
            vz -= GRAVITY * STEP
            if (gliding) vz = max(vz, -GLIDE)
            z += vz * STEP
            if (z <= 0f) {
                gliding = false
                if (course.roofAt(s, EDGE)) {
                    z = 0f; vz = 0f; grounded = true
                    onEvent(RunEvent.Land)
                } else if (z < -0.35f) {
                    if (shield || ghost > 0f) return saved(true)
                    fell = true; fellAt = s
                    end(RunEvent.Fall)
                }
            }
        }
    }

    private fun leap() {
        wantJump = 0f
        sliding = 0f
        grounded = false
        vz = GRAVITY * AIR_TIME / 2f
        jumps++
        onEvent(RunEvent.Jump)
    }

    private fun hits() {
        val head = z + if (sliding > 0f) LOW else TALL
        for (i in course.obstacles.indices) {
            val o = course.obstacles[i]
            if (o.s - DEPTH > s) break
            if (o.end + DEPTH < s) continue
            if (!RunCourse.overlaps(x, o.lane, HALF, o.kind.half)) continue
            if (z >= o.kind.top - 0.12f || head <= o.kind.bottom) continue
            if (ghost > 0f) {
                // Never let go of in the middle of something solid.
                ghost = max(ghost, 0.15f)
                continue
            }
            val beside = s > o.s + 0.5f
            val clipped = abs(x - RunCourse.laneX(o.lane)) > HALF + RunCourse.OBSTACLE_HALF - 0.35f
            if (o.kind.wall && (beside || clipped) && o.lane != nearestClear(o)) return stumble(o)
            if (shield) return saved(false)
            return end(RunEvent.Crash)
        }
    }

    /** The lane to bounce back into from the side of [o]. */
    private fun nearestClear(o: Obstacle) = if (from != o.lane) from else (if (x < RunCourse.laneX(o.lane)) o.lane - 1 else o.lane + 1).coerceIn(0, RunCourse.LANES - 1)

    private fun stumble(o: Obstacle) {
        val back = nearestClear(o)
        lane = back
        from = back
        // Back out of its side at once, so that it is one knock and not many.
        val old = x
        x = RunCourse.laneX(o.lane) + (HALF + RunCourse.OBSTACLE_HALF + 0.02f) * (if (back < o.lane) -1 else 1)
        // It is drawn sliding there, not jumping.
        slip += old - x
        wasX = x
        vx = 0f
        if (stumbleAge < STUMBLE_SPAN) {
            if (shield) return saved(false)
            return end(RunEvent.Crash)
        }
        stumbleAge = 0f
        onEvent(RunEvent.Stumble)
    }

    /** The shield (or a second chance still fresh) takes the knock; over a gap it throws the runner back up. */
    private fun saved(overGap: Boolean) {
        if (ghost <= 0f) {
            shield = false
            onEvent(RunEvent.Saved)
        }
        ghost = max(ghost, 1.3f)
        if (overGap) {
            z = max(z, 0f)
            grounded = false
            vz = GRAVITY * AIR_TIME / 2f
        }
    }

    private fun end(why: RunEvent) {
        status = RunStatus.Over
        overAge = 0f
        onEvent(why)
    }

    private fun pickUp() {
        val middle = z + if (sliding > 0f) 0.4f else 0.8f
        for (i in course.coins.indices) {
            val c = course.coins[i]
            if (c.s > s + MAGNET_REACH) break
            if (c.taken) continue
            if (magnet > 0f && c.s > s - 1f) {
                // Drawn in, faster the nearer it is.
                val pull = (1f - (c.s - s) / MAGNET_REACH).coerceIn(0f, 1f) * 0.22f
                c.x += (x - c.x) * pull
                c.z += (middle - c.z) * pull
            }
            if (abs(c.s - s) < 0.75f && abs(c.x - x) < 0.95f && abs(c.z - middle) < 1.15f) {
                c.taken = true
                coins++
                points += COIN_POINTS * (if (double > 0f) 2 else 1)
                onEvent(RunEvent.Coin)
            }
        }
        for (i in course.powers.indices) {
            val p = course.powers[i]
            if (p.taken || abs(p.s - s) > 0.8f || abs(RunCourse.laneX(p.lane) - x) > 1f || z > 1.6f) continue
            p.taken = true
            powers++
            when (p.power) {
                Power.Magnet -> magnet = p.power.seconds
                Power.Double -> double = p.power.seconds
                Power.Shield -> shield = true
                Power.Wings -> {
                    wings = p.power.seconds
                    vz = 0f
                    val v = RunCourse.speedAt(s)
                    course.skyTrail(s + v * 0.9f, s + v * (p.power.seconds + 0.2f))
                }
            }
            onEvent(RunEvent.Power)
        }
    }

    companion object {
        const val STEP = 1f / 120f
        const val AHEAD = 170f
        const val BEHIND = 14f
        const val JUMP_HEIGHT = 1.6f
        const val AIR_TIME = 0.66f
        const val GRAVITY = 8f * JUMP_HEIGHT / (AIR_TIME * AIR_TIME)
        const val SLIDE_TIME = 0.62f
        /** How strongly it is pulled into its lane, a second; and the most sideways speed that gives. */
        const val PULL = 24f
        const val SIDE_SPEED = RunCourse.LANE * PULL / 2.718f
        private const val SLIP_RATE = 14f

        /** How far through its strides the runner is at [s] metres, in radians: a foot comes down at each half turn. Longer strides the faster it goes. */
        fun strideAt(s: Float) = s / (1.05f + RunCourse.speedAt(s) * 0.085f) * PI.toFloat()
        /** How high the wings carry you, and how fast you come down after. */
        const val FLY_HEIGHT = 4.6f
        private const val GLIDE = 7f
        private const val NEAR = 22f
        /** How often a run can be carried on. */
        const val CARRIES = 3
        const val STUMBLE_SPAN = 6f
        const val MILESTONE = 500
        const val COIN_POINTS = 5
        const val MAGNET_REACH = 11f
        private const val DROP = 15f
        private const val EARLY = 0.16f
        private const val EDGE = 0.4f
        private const val TALL = 1.6f
        private const val LOW = 0.8f
        private const val HALF = 0.3f
        private const val DEPTH = 0.25f
    }
}
