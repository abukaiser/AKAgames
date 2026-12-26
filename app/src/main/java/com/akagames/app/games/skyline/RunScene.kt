package com.akagames.app.games.skyline

import com.akagames.app.games.hd.SceneLook
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin

/** The time of day over the roofs. Colours are sRGB. */
internal enum class RunSky(val look: SceneLook) {
    Morning(SceneLook(0x1F74E4, 0xC4E2FA, 0x8C8FA0, 38f, 215f, 0xFFF0D8, 95_000f, 36_000f, 15.2f, 0.0032f, 0.08f, false, "", 0f, 0f)),
    Sunset(SceneLook(0x5B5AB8, 0xFFB27E, 0x6E6478, 24f, 230f, 0xFFD0A2, 60_000f, 26_000f, 14.4f, 0.0038f, 0.14f, false, "", 0f, 0f)),
    Night(SceneLook(0x141A3E, 0x4C5488, 0x3A3C52, 48f, 205f, 0xDCE2FF, 2_300f, 1_700f, 9.6f, 0.0042f, 0.2f, true, "", 0f, 0f, stars = true)),
    ;

    companion object {
        private const val EACH = 650f
        private const val BLEND = 90f
        /** Steps from one sky to the next: too small to see, and the sky is not painted again for every frame. */
        private const val SHADES = 48f

        /** The sky at [s] metres, the one it is turning into, and how far (0 to 1) it has turned. */
        inline fun <T> at(s: Float, use: (RunSky, RunSky, Float) -> T): T {
            val k = floor(s.coerceAtLeast(0f) / EACH).toInt()
            val into = s.coerceAtLeast(0f) - k * EACH
            return use(entries[k % 3], entries[(k + 1) % 3], floor(((into - EACH + BLEND) / BLEND).coerceIn(0f, 1f) * SHADES) / SHADES)
        }
    }
}

/** Where the camera is and which way it looks: metres, and radians to the right and down. */
internal class RunCamera {
    var x = 0f; private set
    var y = 0f; private set
    var z = 0f; private set
    var down = 0f; private set
    private var lift = 0f

    fun follow(sim: RunSim, dt: Float) {
        val k = 1f - exp(-dt * 9f)
        x += (sim.atX * 0.72f - x) * k
        lift += ((if (sim.fell) -1.2f else min(sim.atZ, RunSim.JUMP_HEIGHT) * 0.35f + max(0f, sim.atZ - RunSim.JUMP_HEIGHT) * 1.2f) - lift) * k
        val shake = if (sim.stumbleAge < 0.35f || (sim.status == RunStatus.Over && sim.overAge < 0.35f)) sin(sim.atClock * 46f) * 0.045f * (1f - (if (sim.status == RunStatus.Over) sim.overAge else sim.stumbleAge) / 0.35f) else 0f
        y = sim.atS - BACK
        z = 3.35f + lift + shake
        down = 0.235f
    }

    fun reset() { x = 0f; lift = 0f }

    companion object {
        const val BACK = 4.9f
        /** How much is seen across a phone held upright, in degrees, and the most from top to bottom. */
        const val ACROSS = 52.0
        const val UPRIGHT = 74.0

        /** The view from top to bottom, in degrees, on a screen of [aspect] (width / height). */
        fun fov(aspect: Double): Double {
            val v = 2 * Math.toDegrees(kotlin.math.atan(kotlin.math.tan(Math.toRadians(ACROSS) / 2) / aspect))
            return v.coerceIn(40.0, UPRIGHT)
        }
    }
}

/**
 * Lays out everything to be seen in a run, piece by piece: the roofs and what stands on them, the
 * coins, the buildings on both sides, the runner and the sparks. Whatever is not in [RunSim] (the
 * buildings, the plants) is worked out from where it is, so nothing has to be remembered.
 */
internal class RunScene(look: RunnerLook) {
    val body = RunBody(look)
    /** True on a phone that struggles: nothing flies by but what you must dodge. */
    var calm = false
    private val life = RunLife()
    private val pose = Pose()

    private class Spark { var age = 9f; var x = 0f; var y = 0f; var z = 0f; var vx = 0f; var vy = 0f; var vz = 0f }
    private val sparks = Array(28) { Spark() }
    private var nextSpark = 0
    private val taken = HashSet<Any>()

    /** Everything from [from] to [to] metres. With [light], fewer far things and flat shadows, for the light drawing. */
    fun lay(sim: RunSim, dt: Float, to: Float, light: Boolean, out: Placer) {
        val from = sim.atS - 9f
        val end = sim.atS + to
        roofs(sim, from, end, out)
        towers(sim.atS, to, light, out)
        if (!calm) life.lay(sim, to, light, out)
        for (i in sim.course.obstacles.indices) {
            val o = sim.course.obstacles[i]
            if (o.s > end) break
            if (o.end < from) continue
            val hover = if (o.kind == Hurdle.Drone) sin(sim.atClock * 5f + o.s) * 0.06f else 0f
            val at = o.at(sim.atS)
            if (at < end && o.kind == Hurdle.Diver) life.diver(o, at, sim, out)
            else if (at < end && o.kind == Hurdle.Barrel) o.xAt(sim.atS).let { x -> out.put(Thing.Barrel.shape, pose.clear().move(x, at, 0.4f).tip(x / 0.4f)) }
            else if (at < end) out.put(THINGS[o.kind.ordinal].shape, pose.clear().move(RunCourse.laneX(o.lane), at, hover))
        }
        coins(sim, end, out)
        powers(sim, end, out)
        sparks(dt, out)
        runner(sim, dt, light, out)
    }

    private fun roofs(sim: RunSim, from: Float, end: Float, out: Placer) {
        for (i in sim.course.roofs.indices) {
            val r = sim.course.roofs[i]
            if (r.start > end) break
            if (r.end < from) continue
            val tile = Thing.roofs[r.style].shape
            var s = r.start
            var k = 0
            while (s < r.end - 1f) {
                if (s + 10f > from && s < end) {
                    out.put(tile, pose.clear().move(0f, s, 0f))
                    // Something along the rim here and there.
                    val h = hash(r.start.toInt() + k, 5)
                    if (h % 3 != 0) {
                        val side = if (h / 3 % 2 == 0) -1 else 1
                        out.put(Thing.decor[h / 7 % 3].shape, pose.clear().move(side * 3.72f, s + 2f + h % 6, 0.3f))
                    }
                }
                s += 10f
                k++
            }
            if (r.start > from) out.put(Thing.Edge.shape, pose.clear().move(0f, r.start, 0f))
            if (r.end < end) out.put(Thing.BackEdge.shape, pose.clear().move(0f, r.end, 0f))
        }
        out.put(Thing.Street.shape, pose.clear().move(0f, sim.atS, -34f))
    }

    /** Two rows of buildings on each side, some lower than the roofs and some higher. */
    private fun towers(s: Float, to: Float, light: Boolean, out: Placer) {
        for (row in 0..(if (light) 0 else 1)) {
            val step = if (row == 0) 19f else 24f
            for (side in intArrayOf(-1, 1)) {
                val first = floor((s - 12f) / step).toInt()
                val last = floor((s + to) / step).toInt()
                for (k in first..last) {
                    val h = hash(k * 4 + side + 1, 31 + row)
                    val shape = Thing.towers[h % 5].shape
                    val x = if (row == 0) 13f + h / 5 % 4 else 31f + h / 5 % 9
                    // Its top, over or under the roofs.
                    val top = if (row == 0) -9f + (h / 47 % 100) * 0.17f else -2f + (h / 47 % 100) * 0.22f
                    out.put(shape, pose.clear().move(side * x, k * step + h / 13 % 5, top - shape.high[2]))
                }
            }
        }
    }

    private fun coins(sim: RunSim, end: Float, out: Placer) {
        val coin = Thing.Coin.shape
        val far = Thing.CoinFar.shape
        val turn = sim.atClock * 3.4f
        for (i in sim.course.coins.indices) {
            val c = sim.course.coins[i]
            if (c.s > end - 30f) break
            if (c.taken) { if (abs(c.s - sim.atS) < 3f && taken.add(c)) burst(c.x, c.s, c.z, 3); continue }
            out.put(if (c.s - sim.atS < 38f) coin else far, pose.clear().move(c.x, c.s, c.z).spin(turn + c.s * 0.35f))
        }
        if (taken.size > 60) taken.clear()
    }

    private fun powers(sim: RunSim, end: Float, out: Placer) {
        for (i in sim.course.powers.indices) {
            val p = sim.course.powers[i]
            if (p.s > end) break
            if (p.taken) { if (abs(p.s - sim.atS) < 3f && taken.add(p)) burst(RunCourse.laneX(p.lane), p.s, 1f, 14); continue }
            val z = 1f + sin(sim.atClock * 3f) * 0.08f
            out.put(POWERS[p.power.ordinal].shape, pose.clear().move(RunCourse.laneX(p.lane), p.s, z).spin(sin(sim.atClock * 2f) * 0.6f))
            out.put(Thing.Halo.shape, pose.clear().move(RunCourse.laneX(p.lane), p.s, z).tip(sim.atClock))
        }
    }

    /** Throws [n] sparks out from a point. */
    private fun burst(x: Float, y: Float, z: Float, n: Int) {
        repeat(n) {
            val k = sparks[nextSpark]
            nextSpark = (nextSpark + 1) % sparks.size
            val a = nextSpark * 2.4f
            k.age = 0f; k.x = x; k.y = y; k.z = z
            k.vx = cos(a) * 2.4f; k.vz = 2f + sin(a) * 2.4f; k.vy = 9f + nextSpark % 5
        }
    }

    private fun sparks(dt: Float, out: Placer) {
        for (k in sparks) {
            if (k.age > 0.45f) continue
            k.age += dt; k.vz -= 9f * dt
            k.x += k.vx * dt; k.y += k.vy * dt; k.z += k.vz * dt
            out.put(Thing.Spark.shape, pose.clear().move(k.x, k.y, k.z).grow((1f - k.age / 0.46f).coerceAtLeast(0.05f)))
        }
    }

    private fun runner(sim: RunSim, dt: Float, light: Boolean, out: Placer) {
        if (light && !sim.fell && sim.course.roofAt(sim.atS)) out.put(Thing.Shade.shape, pose.clear().move(sim.atX, sim.atS, 0f))
        // Blinks while nothing can hurt it.
        val hidden = sim.ghost > 0f && sim.status == RunStatus.Running && (sim.atClock * 12f).toInt() % 2 == 1
        if (!hidden) body.run(sim, dt, out)
        if (sim.wings > 0f) {
            // Folded away in the last moment.
            val open = (sim.wings / 0.5f).coerceAtMost(1f)
            val flap = sin(sim.atClock * 9f) * 0.42f + 0.12f
            for (side in 0..1) out.put(
                (if (side == 0) Thing.WingLeft else Thing.WingRight).shape,
                pose.clear().move(sim.atX, sim.atS - 0.2f, sim.atZ + 1.18f).tip(if (side == 0) flap else -flap).grow(open.coerceAtLeast(0.05f)),
            )
        }
        if (sim.shield) for (k in 0 until 6) {
            val a = sim.atClock * 3f + k * 1.0472f
            out.put(Thing.ShieldOrb.shape, pose.clear().move(sim.atX + cos(a) * 0.72f, sim.atS + sin(a) * 0.72f, sim.atZ + 0.9f + sin(a * 2f) * 0.25f))
        }
    }

    companion object {
        private val THINGS = listOf(Thing.Vent, Thing.Pipes, Thing.Washing, Thing.Drone, Thing.Tank, Thing.Stairs, Thing.Barrel, Thing.Eagle)
        private val POWERS = listOf(Thing.Magnet, Thing.Star, Thing.Shield, Thing.Wings)

        internal fun hash(a: Int, b: Int): Int {
            var h = a * 374761393 + b * 668265263
            h = (h xor (h ushr 13)) * 1274126177
            return (h xor (h ushr 16)) and 0x7fffffff
        }
    }
}
