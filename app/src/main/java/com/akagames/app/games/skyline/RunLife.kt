package com.akagames.app.games.skyline

import kotlin.math.floor
import kotlin.math.max
import kotlin.math.sin

/**
 * What lives round the roofs and never gets in the way: flocks of birds by day and bats at night,
 * pigeons that fly up as you come, balloons and an airship. Like the buildings, all of it is worked
 * out from how far the run has come, so nothing is remembered and a frame makes no garbage. There
 * are never many at once: this is for the corner of the eye, and the run must stay smooth.
 */
internal class RunLife {
    private val pose = Pose()

    fun lay(sim: RunSim, to: Float, light: Boolean, out: Placer) {
        val s = sim.atS
        val t = sim.atClock
        flocks(s, t, light, out)
        pigeons(sim, t, light, out)
        balloons(s, t, to, out)
        airship(s, t, to, out)
    }

    /** An eagle or a bat on its way down to [o]'s place. */
    fun diver(o: Obstacle, at: Float, sim: RunSim, out: Placer) {
        val lift = o.liftAt(sim.atS)
        val bat = night(o.s)
        val flap = if (bat) 0.1f + sin(sim.atClock * 17f + o.s) * 0.6f else 0.15f + sin(sim.atClock * 10f + o.s) * 0.5f
        // Reared up with its wings spread, so that it can't be missed.
        flyer(if (bat) BAT else EAGLE, o.xAt(sim.atS), at + 0.4f, 1.78f + lift, HALF_TURN, flap, if (bat) 2f else 1.75f, out, 1.4f)
    }

    /** A bird at a point, its [kind] being body, left wing and right wing. */
    private fun flyer(kind: Array<Shape>, x: Float, y: Float, z: Float, heading: Float, flap: Float, size: Float, out: Placer, rear: Float = 0.3f) {
        for (k in 0..2) {
            pose.clear().move(x, y, z).spin(heading).nod(rear)
            if (k == 1) pose.move(-0.05f * size, 0f, 0.03f * size).tip(flap)
            if (k == 2) pose.move(0.05f * size, 0f, 0.03f * size).tip(-flap)
            out.put(kind[k], pose.grow(size))
        }
    }

    private fun flocks(s: Float, t: Float, light: Boolean, out: Placer) {
        for (k in max(1, floor((s - 10f) / FLOCK).toInt())..floor((s + SEEN) / FLOCK).toInt()) {
            val base = k * FLOCK
            val d = base - s
            if (d < -8f || d > SEEN) continue
            val h = RunScene.hash(k, 71)
            val side = if (h % 2 == 0) -1 else 1
            val bats = night(base)
            // Some cross overhead from one side to the other; some keep you company beside the roofs.
            val across = bats || h / 2 % 3 != 0
            val near = ((SEEN - d) / 25f).coerceIn(0.05f, 1f)
            val n = if (light) 3 else 4 + h / 7 % 3
            for (i in 0 until n) {
                val wing = (i + 1) / 2 * (if (i % 2 == 0) 1 else -1)
                val back = (i + 1) / 2 * 1.3f
                val wobble = sin(t * (if (bats) 3.1f else 1.3f) + i * 1.9f)
                val x: Float; val y: Float; val z: Float; val heading: Float
                if (across) {
                    x = side * (d * 0.36f - 5f + back) + wobble * (if (bats) 1.2f else 0.3f)
                    y = s + 7f + d * 0.72f + wing * 1.5f
                    z = 8.6f + h / 31 % 3 + wobble * (if (bats) 0.9f else 0.25f)
                    heading = side * 1.15f
                } else {
                    x = side * (6.8f + (wing + 3) * 0.95f) + wobble * 0.25f
                    y = s + 5f + d * 0.42f - back
                    z = 2.6f + h / 31 % 3 + wobble * 0.3f
                    heading = 0f
                }
                val flap = if (bats) sin(t * 17f + i * 2.3f) * 0.75f
                // A few beats and then a glide.
                else 0.1f + sin(t * 8.5f + i * 1.7f) * 0.55f * (0.55f + 0.45f * sin(t * 0.9f + i))
                flyer(if (bats) BAT else GULL, x, y, z, heading, flap, (if (bats) 1.7f else 1.9f) * near, out)
            }
        }
    }

    /** Pigeons sit along the rim, and fly up when the runner comes near. */
    private fun pigeons(sim: RunSim, t: Float, light: Boolean, out: Placer) {
        val s = sim.atS
        val roofs = sim.course.roofs
        for (r in roofs.indices) {
            val roof = roofs[r]
            if (roof.start > s + 75f) break
            if (roof.end < s - 5f || night(roof.start)) continue
            val h = RunScene.hash(roof.start.toInt(), 83)
            if (h % 5 > 2) continue
            val base = roof.start + 14f + h / 5 % 25
            if (base > roof.end - 6f || base - s > 75f || base - s < -5f) continue
            val side = if (h / 131 % 2 == 0) -1 else 1
            for (i in 0 until (if (light) 2 else 3)) {
                val y = base + i * 0.75f
                // One after the other, further off the faster you come.
                val up = ((s + 15f - i * 1.6f - y) / 16f).coerceAtLeast(0f)
                if (up <= 0f) out.put(Thing.Pigeon.shape, pose.clear().move(side * 3.7f, y, 0.32f).spin(side * 1.4f + sin(t * 1.7f + i * 2f) * 0.35f))
                else flyer(DOVE, side * (3.7f + up * 5.5f), y + up * 9f, 0.45f + up * 4.4f, -side * 0.55f, sin(t * 27f + i) * 0.85f, 1f, out)
            }
        }
    }

    private fun balloons(s: Float, t: Float, to: Float, out: Placer) {
        for (k in max(0, floor((s - 20f) / BALLOON).toInt())..floor((s + 250f) / BALLOON).toInt()) {
            val h = RunScene.hash(k, 97)
            val d = k * BALLOON + 90f + h % 60 - s
            val y = d * 0.5f
            if (d < -10f || y > to - 8f) continue
            val side = if (k % 2 == 0) -1 else 1
            out.put(
                (if (h / 61 % 2 == 0) Thing.BalloonRed else Thing.BalloonTeal).shape,
                pose.clear().move(side * (15f + h / 7 % 12) + sin(t * 0.23f + k) * 1.2f, s + 8f + y, 5.5f + h / 29 % 7 + sin(t * 0.5f + k) * 0.6f).spin(t * 0.08f),
            )
        }
    }

    private fun airship(s: Float, t: Float, to: Float, out: Placer) {
        val k = floor(s / AIRSHIP).toInt()
        val d = k * AIRSHIP + AIRSHIP * 0.72f - s
        if (d < -20f || d > 260f) return
        val side = if (k % 2 == 0) 1 else -1
        val y = 26f + d * 0.42f
        if (y > to) return
        out.put(Thing.Airship.shape, pose.clear().move(side * (d * 0.16f - 14f), s + y, 21f + sin(t * 0.4f) * 0.5f).spin(side * 1.35f))
    }

    private companion object {
        const val FLOCK = 105f
        /** How far off a flock is first seen. */
        const val SEEN = 150f
        const val BALLOON = 210f
        const val AIRSHIP = 900f
        const val HALF_TURN = 3.14159f

        val GULL = arrayOf(Thing.Gull.shape, Thing.GullLeft.shape, Thing.GullRight.shape)
        val DOVE = arrayOf(Thing.Dove.shape, Thing.DoveLeft.shape, Thing.DoveRight.shape)
        val EAGLE = arrayOf(Thing.Eagle.shape, Thing.EagleLeft.shape, Thing.EagleRight.shape)
        val BAT = arrayOf(Thing.Bat.shape, Thing.BatLeft.shape, Thing.BatRight.shape)

        fun night(s: Float) = RunSky.at(s) { a, b, t -> (if (t < 0.5f) a else b) == RunSky.Night }
    }
}
