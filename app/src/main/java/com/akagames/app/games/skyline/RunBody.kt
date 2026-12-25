package com.akagames.app.games.skyline

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin

/** A place and a turn: three rows of a 3×4 matrix in the game's frame (x right, y ahead, z up). Made once and reused. */
internal class Pose {
    val m = FloatArray(12)

    init { clear() }

    fun clear(): Pose { m.fill(0f); m[0] = 1f; m[5] = 1f; m[10] = 1f; return this }
    fun set(o: Pose): Pose { o.m.copyInto(m); return this }

    fun move(x: Float, y: Float, z: Float): Pose {
        for (r in 0..2) m[r * 4 + 3] += m[r * 4] * x + m[r * 4 + 1] * y + m[r * 4 + 2] * z
        return this
    }

    private fun turn(i: Int, j: Int, a: Float): Pose {
        val c = cos(a); val s = sin(a)
        for (r in 0..2) {
            val p = m[r * 4 + i]; val q = m[r * 4 + j]
            m[r * 4 + i] = p * c + q * s; m[r * 4 + j] = q * c - p * s
        }
        return this
    }

    /** Nods the top back by [a] radians: a hanging leg swings forward. */
    fun nod(a: Float) = turn(1, 2, a)
    /** Tips to the right by [a]. */
    fun tip(a: Float) = turn(2, 0, a)
    /** Turns to the left by [a]. */
    fun spin(a: Float) = turn(0, 1, a)

    fun grow(k: Float): Pose { for (r in 0..2) for (c in 0..2) m[r * 4 + c] *= k; return this }
}

/** Takes each piece of the scene as it is laid out. */
internal fun interface Placer {
    fun put(shape: Shape, pose: Pose)
}

/** One character: the shapes of its limbs, and how they move. */
internal class RunBody(look: RunnerLook) {
    private class Colours(
        val skin: Int, val top: Int, val sleeve: Int, val legs: Int, val shin: Int, val shoe: Int, val sole: Int,
        val stuff: Stuff = Stuff.Matte,
    )

    private val c = when (look) {
        RunnerLook.Rafi -> Colours(0xB97A50, 0xFF6B35, 0xFF6B35, 0x2B3A67, 0x2B3A67, 0xF4F6F8, 0xFF6B35)
        RunnerLook.Tara -> Colours(0xC98B62, 0x16B8A6, 0xF7F3E9, 0x6B3FA0, 0xC98B62, 0xFFD23F, 0xFFFFFF)
        RunnerLook.Bolt -> Colours(0xC9D3DD, 0xDFE6EC, 0x55A7E8, 0x7D8B99, 0xDFE6EC, 0x2F86D8, 0x23303D, Stuff.Gloss)
        RunnerLook.Nova -> Colours(0xF5F7FA, 0xF5F7FA, 0xF5F7FA, 0xF5F7FA, 0xE3E8EE, 0xF28C28, 0x5D6875)
        RunnerLook.Shade -> Colours(0xD6A078, 0x262B3F, 0x262B3F, 0x1C2032, 0xC2263B, 0x1C2032, 0xC2263B)
        RunnerLook.Bao -> Colours(0x23262E, 0xFAFAF7, 0x23262E, 0x23262E, 0x23262E, 0xE8453C, 0xFFFFFF)
    }
    private val wide = when (look) { RunnerLook.Bao -> 1.25f; RunnerLook.Nova -> 1.15f; RunnerLook.Tara -> 0.92f; else -> 1f }
    private val limb = when (look) { RunnerLook.Bao, RunnerLook.Nova -> 1.2f; RunnerLook.Bolt -> 0.85f; else -> 1f }

    private val thigh = sculpt { paint(c.legs, c.stuff); limb(THIGH, 0.115f * limb, 0.09f * limb) }
    private val shin = sculpt {
        paint(c.shin, c.stuff); limb(SHIN - 0.06f, 0.088f * limb, 0.066f * limb)
        paint(c.shoe); loft(listOf(floatArrayOf(-0.13f, 0.05f, 0.05f, -SHIN), floatArrayOf(-0.09f, 0.08f, 0.085f, -SHIN), floatArrayOf(0.06f, 0.08f, 0.095f, -SHIN + 0.02f), floatArrayOf(0.17f, 0.09f, 0.085f, -SHIN), floatArrayOf(0.23f, 0.04f, 0.05f, -SHIN - 0.01f)).map { floatArrayOf(it[0], it[1], it[2], it[3], 0f) }, 10, 2.6f, axis = 1)
        paint(c.sole); ball(0f, 0.045f, -SHIN - 0.075f, 0.078f, 0.135f, 0.025f, 12, 5, 2.6f)
    }
    private val arm = sculpt { paint(c.sleeve, c.stuff); limb(ARM, 0.085f * limb, 0.07f * limb) }
    private val hand = sculpt {
        paint(if (look == RunnerLook.Rafi || look == RunnerLook.Shade || look == RunnerLook.Nova) c.sleeve else c.skin, c.stuff); limb(FOREARM, 0.068f * limb, 0.055f * limb)
        paint(if (look == RunnerLook.Shade) c.legs else c.skin, c.stuff); ball(0f, 0f, -FOREARM - 0.07f, 0.07f * limb, 0.075f * limb, 0.085f * limb, 9, 6)
    }

    private val torso = sculpt {
        paint(c.legs, c.stuff)
        loft(listOf(floatArrayOf(-0.14f, 0.06f, 0.05f), floatArrayOf(-0.1f, 0.15f * wide, 0.12f * wide), floatArrayOf(0.02f, 0.18f * wide, 0.135f * wide), floatArrayOf(0.1f, 0.175f * wide, 0.13f * wide)), 12, 2.5f)
        paint(c.top, c.stuff)
        loft(listOf(floatArrayOf(0.05f, 0.17f * wide, 0.13f * wide), floatArrayOf(0.08f, 0.195f * wide, 0.15f * wide), floatArrayOf(0.3f, 0.21f * wide, 0.155f * wide), floatArrayOf(0.44f, 0.24f * wide, 0.14f * wide), floatArrayOf(0.51f, 0.215f * wide, 0.12f * wide), floatArrayOf(0.565f, 0.12f, 0.09f), floatArrayOf(0.585f, 0.06f, 0.06f)), 14, 2.4f)
        paint(c.skin, c.stuff); loft(listOf(floatArrayOf(0.54f, 0.06f, 0.06f), floatArrayOf(0.66f, 0.055f, 0.055f)), 8)
        val back = -0.15f * wide
        when (look) {
            RunnerLook.Rafi -> {
                // A backpack and a hood lying on it.
                paint(0x2B3A67); ball(0f, back - 0.06f, 0.3f, 0.16f, 0.1f, 0.2f, 12, 7, 3.4f)
                paint(0xFFD23F); box(-0.09f, back - 0.175f, 0.2f, 0.09f, back - 0.13f, 0.27f, bottom = true)
                paint(0xE85A26); ball(0f, -0.08f, 0.54f, 0.14f, 0.11f, 0.07f, 12, 6)
            }
            RunnerLook.Tara -> { paint(0xF7F3E9); box(-0.197f, -0.02f, 0.26f, 0.197f, 0.02f, 0.32f); paint(0xFFD23F); ball(0f, back + 0.0f, 0.34f, 0.07f, 0.02f, 0.07f, 10, 6) }
            RunnerLook.Bolt -> {
                paint(0x2F86D8, Stuff.Gloss); ball(0f, back - 0.02f, 0.32f, 0.13f, 0.09f, 0.15f, 10, 6, 4f)
                paint(0x7DF0FF, Stuff.Glow); ball(0f, back - 0.1f, 0.32f, 0.055f, 0.03f, 0.055f, 9, 5); ball(0f, 0.15f, 0.34f, 0.06f, 0.03f, 0.06f, 9, 5)
            }
            RunnerLook.Nova -> {
                paint(0xD9DFE6, Stuff.Gloss); ball(0f, back - 0.09f, 0.3f, 0.19f, 0.13f, 0.25f, 12, 7, 4f)
                paint(0xF28C28, Stuff.Gloss); for (x in listOf(-0.09f, 0.09f)) loft(listOf(floatArrayOf(-0.02f, 0.05f, 0.05f, x, back - 0.1f), floatArrayOf(0.08f, 0.04f, 0.04f, x, back - 0.1f)), 8)
                paint(0x2F86D8); box(-0.1f, 0.165f, 0.26f, 0.1f, 0.19f, 0.38f)
            }
            RunnerLook.Shade -> { paint(0xC2263B); loft(listOf(floatArrayOf(0.06f, 0.2f, 0.155f), floatArrayOf(0.12f, 0.205f, 0.158f)), 14, 2.5f); paint(0x8B95A5, Stuff.Metal); loft(listOf(floatArrayOf(0f, 0.025f, 0.02f, 0.13f, back - 0.05f), floatArrayOf(0.72f, 0.025f, 0.02f, -0.17f, back - 0.05f)), 6) }
            RunnerLook.Bao -> { paint(0x23262E); loft(listOf(floatArrayOf(0.36f, 0.305f, 0.205f), floatArrayOf(0.45f, 0.312f, 0.192f), floatArrayOf(0.52f, 0.285f, 0.17f), floatArrayOf(0.58f, 0.15f, 0.12f)), 14, 2.5f); ball(0f, back - 0.03f, 0.02f, 0.06f, segs = 8, rings = 5) }
        }
    }

    private val head = sculpt {
        fun eyes(z: Float, colour: Int = 0x22252E, white: Boolean = true) {
            for (x in listOf(-0.07f, 0.07f)) {
                if (white) { paint(0xFFFFFF, Stuff.Gloss); ball(x, 0.155f, z, 0.043f, 0.03f, 0.052f, 9, 6) }
                paint(colour, Stuff.Gloss); ball(x, 0.178f, z, 0.025f, 0.018f, 0.032f, 8, 5)
            }
        }
        val z = 0.17f
        when (look) {
            RunnerLook.Rafi, RunnerLook.Tara -> {
                paint(c.skin); ball(0f, 0f, z, 0.17f, 0.175f, 0.2f, 14, 9, 2.3f)
                for (x in listOf(-0.172f, 0.172f)) ball(x, 0f, z - 0.01f, 0.028f, 0.04f, 0.05f, 7, 5)
                eyes(z + 0.01f)
                paint(0x8A3B2E); ball(0f, 0.17f, z - 0.095f, 0.045f, 0.012f, 0.014f, 8, 5)
                if (look == RunnerLook.Rafi) {
                    // A cap worn backwards.
                    paint(0x2A1B14); ball(0f, -0.02f, z + 0.0f, 0.18f, 0.175f, 0.19f, 12, 6, 2.3f, -0.25f, 0.6f)
                    paint(0x2B3A67); ball(0f, -0.005f, z + 0.035f, 0.19f, 0.195f, 0.2f, 14, 6, 2.3f, 0.12f, 1f)
                    loft(listOf(floatArrayOf(z + 0.05f, 0.12f, 0.09f, 0f, -0.21f), floatArrayOf(z + 0.075f, 0.12f, 0.09f, 0f, -0.2f), floatArrayOf(z + 0.08f, 0.02f, 0.02f, 0f, -0.2f)), 10)
                    paint(0xFFD23F); ball(0f, 0f, z + 0.235f, 0.025f, segs = 6, rings = 4)
                } else {
                    paint(0x2A1712); ball(0f, -0.025f, z + 0.03f, 0.19f, 0.185f, 0.2f, 14, 8, 2.2f, -0.35f, 1f)
                    paint(c.skin); ball(0f, 0.045f, z - 0.02f, 0.155f, 0.14f, 0.165f, 12, 8, 2.3f)
                    eyes(z + 0.01f)
                    paint(0x2A1712); ball(0f, 0.09f, z + 0.15f, 0.14f, 0.09f, 0.06f, 10, 5)
                    // Long hair on both sides of the face, held by a band.
                    for (x in listOf(-0.165f, 0.165f)) ball(x, 0.02f, z - 0.08f, 0.045f, 0.075f, 0.18f, 8, 7)
                    ball(0f, -0.09f, z - 0.07f, 0.16f, 0.1f, 0.19f, 10, 7)
                    paint(0xFF6FA5); ball(0f, -0.015f, z + 0.075f, 0.198f, 0.05f, 0.17f, 14, 6, 2.2f, 0f, 1f)
                    paint(0xFFD23F); ball(0f, -0.19f, z + 0.1f, 0.05f, segs = 8, rings = 5)
                }
            }
            RunnerLook.Bolt -> {
                paint(c.top, Stuff.Gloss); ball(0f, 0f, z, 0.19f, 0.175f, 0.18f, 14, 8, 4.5f)
                paint(0x1B2735, Stuff.Gloss); ball(0f, 0.06f, z + 0.01f, 0.155f, 0.135f, 0.12f, 12, 7, 4f)
                paint(0x7DF0FF, Stuff.Glow); for (x in listOf(-0.065f, 0.065f)) ball(x, 0.185f, z + 0.02f, 0.03f, 0.02f, 0.04f, 8, 5)
                paint(0x7D8B99, Stuff.Metal); loft(listOf(floatArrayOf(z + 0.17f, 0.014f, 0.014f), floatArrayOf(z + 0.3f, 0.012f, 0.012f)), 6)
                paint(0xFF4D5A, Stuff.Glow); ball(0f, 0f, z + 0.33f, 0.035f, segs = 8, rings = 5)
                paint(0x2F86D8, Stuff.Gloss); for (x in listOf(-0.2f, 0.2f)) ball(x, 0f, z, 0.03f, 0.06f, 0.06f, 9, 5)
            }
            RunnerLook.Nova -> {
                paint(c.top, Stuff.Gloss); ball(0f, -0.01f, z + 0.01f, 0.23f, 0.225f, 0.235f, 16, 10)
                paint(0xF2B632, Stuff.Metal); ball(0f, 0.065f, z + 0.02f, 0.18f, 0.18f, 0.15f, 14, 8, 2.6f)
                paint(0x2F86D8); loft(listOf(floatArrayOf(z - 0.2f, 0.16f, 0.16f), floatArrayOf(z - 0.16f, 0.17f, 0.17f)), 14)
            }
            RunnerLook.Shade -> {
                paint(c.skin); ball(0f, 0.01f, z, 0.165f, 0.17f, 0.19f, 14, 8, 2.3f)
                eyes(z + 0.02f)
                paint(c.top); ball(0f, -0.02f, z - 0.01f, 0.182f, 0.18f, 0.21f, 14, 9, 2.3f)
                loft(listOf(floatArrayOf(z - 0.16f, 0.12f, 0.13f), floatArrayOf(z - 0.1f, 0.165f, 0.178f), floatArrayOf(z - 0.035f, 0.176f, 0.186f)), 14, 2.3f)
                ball(0f, 0.01f, z + 0.02f, 0.177f, 0.186f, 0.2f, 14, 6, 2.3f, 0.35f, 1f)
                paint(0xC2263B); loft(listOf(floatArrayOf(z + 0.085f, 0.181f, 0.19f), floatArrayOf(z + 0.13f, 0.172f, 0.18f)), 14, 2.3f)
                ball(0f, -0.2f, z + 0.1f, 0.04f, segs = 7, rings = 5)
            }
            RunnerLook.Bao -> {
                paint(0xFAFAF7); ball(0f, 0f, z + 0.03f, 0.25f, 0.22f, 0.22f, 16, 9)
                paint(0x23262E); for (x in listOf(-0.18f, 0.18f)) ball(x, -0.02f, z + 0.21f, 0.075f, 0.05f, 0.075f, 9, 6)
                for (x in listOf(-0.095f, 0.095f)) ball(x, 0.165f, z + 0.04f, 0.062f, 0.045f, 0.075f, 9, 6)
                paint(0xFFFFFF, Stuff.Gloss); for (x in listOf(-0.085f, 0.085f)) ball(x, 0.207f, z + 0.055f, 0.022f, 0.014f, 0.026f, 7, 5)
                paint(0x23262E, Stuff.Gloss); ball(0f, 0.22f, z - 0.03f, 0.032f, 0.022f, 0.022f, 8, 5)
                paint(0xE8453C); loft(listOf(floatArrayOf(z - 0.19f, 0.15f, 0.14f), floatArrayOf(z - 0.13f, 0.19f, 0.175f)), 14)
            }
        }
    }

    /** What streams out behind: a ponytail or a scarf, in links. Null for those without one. */
    private val tail = when (look) {
        RunnerLook.Tara -> sculpt { paint(0x2A1712); limb(0.12f, 0.055f, 0.045f, 8) }
        RunnerLook.Shade -> sculpt { paint(0xC2263B); box(-0.05f, -0.012f, -0.17f, 0.05f, 0.012f, 0f, bottom = true) }
        else -> null
    }
    private val tailAt = if (look == RunnerLook.Tara) floatArrayOf(-0.2f, 0.27f) else floatArrayOf(-0.21f, 0.27f)

    val shapes: List<Shape> = listOfNotNull(thigh, shin, arm, hand, torso, head, tail)

    private val root = Pose()
    private val hips = Pose()
    private val p = Pose()

    // How far into each pose it is, eased from frame to frame.
    private var air = 0f
    private var low = 0f
    private var lean = 0f
    private var hurt = 0f

    /** Goes back to standing still. */
    fun rest() { air = 0f; low = 0f; lean = 0f; hurt = 0f }

    /** Lays out the body as it is in [sim], [dt] seconds after the last time. */
    fun run(sim: RunSim, dt: Float, out: Placer) {
        fun ease(now: Float, to: Float, rate: Float) = now + (to - now) * (1f - kotlin.math.exp(-dt * rate))
        val over = sim.status == RunStatus.Over
        air = ease(air, if (sim.grounded || over) 0f else 1f, 18f)
        low = ease(low, if (sim.sliding > 0f && sim.grounded) 1f else 0f, 22f)
        lean = ease(lean, (RunCourse.laneX(sim.lane) - sim.x) / RunCourse.LANE, 20f)
        hurt = ease(hurt, if (sim.stumbleAge < 0.5f) 1f else 0f, 14f)
        root.clear().move(sim.x, sim.s, sim.z)
        if (sim.status == RunStatus.Ready) return stand(sim.clock, out)

        val back = if (over && !sim.fell) (sim.overAge / 0.45f).coerceIn(0f, 1f) else 0f
        val tumble = if (sim.fell) sim.overAge * 2.2f else 0f
        // A stride is longer the faster it goes.
        val stride = sim.s / (1.05f + RunCourse.speedAt(sim.s) * 0.085f) * PI.toFloat()
        val run = (1f - air) * (1f - low) * (1f - back)
        root.spin(-lean * 0.35f).tip(lean * 0.22f + sin(sim.clock * 34f) * hurt * 0.16f)
        val bob = abs(cos(stride)) * 0.07f * run
        hips.set(root).move(0f, -back * 1.2f, (HIP + bob) * (1f - low * 0.68f) * (1f - back * 0.8f)).nod(-0.2f * run + low * 1.0f + back * 1.35f - tumble + air * -0.12f)
        out.put(torso, hips)
        val headUp = low * -0.75f - back * 0.5f
        out.put(head, p.set(hips).move(0f, 0f, NECK).nod(headUp + 0.16f * run).tip(-lean * 0.1f).grow(HEAD))
        trail(p, sim.clock, 0.9f + 0.5f * air, out)
        for (side in intArrayOf(-1, 1)) {
            val a = stride + if (side > 0) PI.toFloat() else 0f
            val swing = sin(a)
            // The knee folds as the leg comes forward.
            val hipA = run * (0.25f + swing * 0.95f) + air * (if (side > 0) 1.25f else -0.35f) + low * (if (side > 0) 0.45f else 0.15f) + back * 0.5f + (if (sim.fell) sin(sim.clock * 14f + side) * 0.7f else 0f)
            val knee = run * (0.25f + max(0f, cos(a)) * 1.5f) + air * (if (side > 0) 1.5f else 1.0f) + low * (if (side > 0) 0.1f else 0.7f) + back * 0.5f
            leg(side, hipA, knee, out)
            val shoulder = run * -swing * 0.95f + air * (if (side > 0) -0.7f else 1.6f) + low * -0.7f + back * 1.5f + hurt * sin(sim.clock * 25f + side) + (if (sim.fell) 2.4f + sin(sim.clock * 16f + side * 2) * 0.5f else 0f)
            arm(side, shoulder, run * 1.5f + air * 0.8f + low * 0.3f + 0.15f, 0.12f + air * 0.45f + low * 0.5f + back * 0.6f + hurt * 0.6f, out)
        }
    }

    /** Standing and breathing at [t] seconds, with a wave now and then; turned by [turn] and at [pose] if shown in the menu. */
    fun stand(t: Float, out: Placer, turn: Float? = null) {
        if (turn != null) root.clear().spin(turn)
        val breath = sin(t * 2.2f)
        val wave = min(1f, max(0f, sin(t * 0.8f) * 3f - 1.6f))
        hips.set(root).move(0f, 0f, HIP - 0.015f + breath * 0.006f).tip(sin(t * 1.1f) * 0.03f)
        out.put(torso, hips)
        out.put(head, p.set(hips).move(0f, 0f, NECK).spin(sin(t * 0.7f) * 0.25f).nod(breath * 0.03f).grow(HEAD))
        trail(p, t, 0.15f, out)
        for (side in intArrayOf(-1, 1)) {
            leg(side, 0.05f, 0.1f, out)
            if (side > 0) arm(side, 0.15f + wave * 0.2f, 0.35f + wave * 0.5f, 0.14f + wave * 2.2f + wave * sin(t * 11f) * 0.25f, out)
            else arm(side, 0.1f + breath * 0.04f, 0.35f, 0.14f, out)
        }
    }

    private fun trail(from: Pose, t: Float, flow: Float, out: Placer) {
        val shape = tail ?: return
        from.move(0f, tailAt[0], tailAt[1]).nod(-flow)
        for (k in 0..2) {
            out.put(shape, from)
            from.move(0f, 0f, -0.15f).nod(sin(t * 13f - k) * 0.22f * min(1f, flow) + 0.1f).tip(sin(t * 9f - k) * 0.12f * flow)
        }
    }

    private fun leg(side: Int, hip: Float, knee: Float, out: Placer) {
        q.set(hips).move(side * 0.1f * wide, 0f, -0.05f).nod(hip)
        out.put(thigh, q)
        out.put(shin, q.move(0f, 0f, -THIGH).nod(-knee))
    }

    private fun arm(side: Int, shoulder: Float, elbow: Float, away: Float, out: Placer) {
        q.set(hips).move(side * (0.205f * wide), 0f, 0.43f).tip(-side * away).nod(shoulder)
        out.put(arm, q)
        out.put(hand, q.move(0f, 0f, -ARM).nod(elbow))
    }

    private val q = Pose()

    companion object {
        const val THIGH = 0.4f
        const val SHIN = 0.42f
        const val ARM = 0.27f
        const val FOREARM = 0.22f
        const val NECK = 0.6f
        /** Heads are drawn larger than life, so that faces read on a small screen. */
        const val HEAD = 1.32f
        const val HIP = 0.05f + THIGH + SHIN + 0.1f
    }
}
