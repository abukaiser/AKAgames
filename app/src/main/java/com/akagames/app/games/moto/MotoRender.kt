package com.akagames.app.games.moto

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.nativeCanvas
import com.akagames.app.games.racer.city.CityPalette
import com.akagames.app.games.racer.city.Lights
import com.akagames.app.games.racer.city.Scene3D
import com.akagames.app.games.racer.city.TRAFFIC_PAINT
import com.akagames.app.games.racer.city.darker
import com.akagames.app.games.racer.city.lighter
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin
import kotlin.math.sqrt

/** From the saddle, over the bars; or from behind the bike. */
enum class MotoView(val label: String) { Rider("RIDER"), Chase("CHASE") }

/** The sky, light and ground for each scene. */
internal fun scenePalette(scene: MotoScene) = when (scene) {
    MotoScene.Countryside -> CityPalette(
        Color(0xFF3D84CF), Color(0xFFD3E6F3), Color(0xFFC8DBE8),
        Color(0xFF4A4E55), Color(0xFF61666D), Color(0xFF6A9A44), Color(0xFF557F36), Color(0xFFF2F2EE), 1f, false,
    )
    MotoScene.Snow -> CityPalette(
        Color(0xFF8DA4BE), Color(0xFFE6ECF2), Color(0xFFDDE4EB),
        Color(0xFF555A61), Color(0xFF6E737A), Color(0xFFEEF2F6), Color(0xFFDCE3EA), Color(0xFFE9E9E4), 0.93f, false,
    )
    MotoScene.City -> CityPalette(
        Color(0xFF060A17), Color(0xFF1F2B4C), Color(0xFF151D35),
        Color(0xFF2A2D33), Color(0xFF3A3E46), Color(0xFF2E323A), Color(0xFF262A31), Color(0xFFC9CDD2), 0.46f, true,
    )
    MotoScene.Desert -> CityPalette(
        Color(0xFF4C7DBF), Color(0xFFF3C994), Color(0xFFEAC59D),
        Color(0xFF4D4845), Color(0xFF7D6753), Color(0xFFD7A566), Color(0xFFC99556), Color(0xFFF1E9DA), 0.9f, false,
    )
}

private fun hash(a: Int, b: Int): Int {
    var h = a * 374761393 + b * 668265263
    h = (h xor (h ushr 13)) * 1274126177
    return (h xor (h ushr 16)) and 0x7FFFFFFF
}

/**
 * Draws Moto Rush with the shared 3D engine. The road is laid out from the bike forwards and
 * backwards by following its bends, so the world turns round you as you ride. One renderer lives
 * as long as the screen.
 */
internal class MotoRenderer : Scene3D(null) {
    // The road's centre line for this frame: along-road position, world position and heading.
    private val rs = FloatArray(MAX_SAMPLES)
    private val rxs = FloatArray(MAX_SAMPLES)
    private val rys = FloatArray(MAX_SAMPLES)
    private val rhs = FloatArray(MAX_SAMPLES)
    private var rn = 0
    private var px = 0f
    private var py = 0f

    /** The road's heading from the start, for the far hills, built up as you ride. */
    private var absHeading = 0f
    private var lastS = Float.NaN
    private var lastNanos = 0L
    private var clock = 0f
    private lateinit var scene: MotoScene
    private var inTunnel = false

    // Things to draw, sorted far to near.
    private var itemKind = IntArray(512)
    private var itemS = FloatArray(512)
    private var itemD = FloatArray(512)
    private var itemSeed = IntArray(512)
    private var itemCar = arrayOfNulls<MotoCar>(512)
    private var itemCount = 0
    private var itemKeys = LongArray(512)

    private val textPaint = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply {
        textAlign = android.graphics.Paint.Align.CENTER
        typeface = android.graphics.Typeface.create(android.graphics.Typeface.DEFAULT, android.graphics.Typeface.BOLD)
    }

    fun reset() {
        lastS = Float.NaN
        absHeading = 0f
        lastNanos = 0L
    }

    // ---------------------------------------------------------------- the road's shape

    /** Lays out the road from just behind [sp] to the far distance, with you at the origin facing +y. */
    private fun layRoad(sp: Float) {
        var s = sp - BEHIND
        var x = 0f
        var y = 0f
        var h = 0f
        rn = 0
        while (rn < MAX_SAMPLES) {
            rs[rn] = s; rxs[rn] = x; rys[rn] = y; rhs[rn] = h
            rn++
            if (s > sp + far) break
            val ahead = s - sp
            val step = when {
                ahead < 40f -> 3f
                ahead < 120f -> 5f
                else -> 8f
            }
            h += MotoSim.curvature(s + step / 2) * step
            x += sin(h) * step
            y += cos(h) * step
            s += step
        }
        // Move it so you are at the origin, heading straight up the y axis.
        val i = index(sp)
        val t = (sp - rs[i]) / (rs[i + 1] - rs[i])
        val ox = rxs[i] + (rxs[i + 1] - rxs[i]) * t
        val oy = rys[i] + (rys[i + 1] - rys[i]) * t
        val oh = rhs[i] + (rhs[i + 1] - rhs[i]) * t
        val c = cos(oh)
        val sn = sin(oh)
        for (k in 0 until rn) {
            val dx = rxs[k] - ox
            val dy = rys[k] - oy
            rxs[k] = dx * c - dy * sn
            rys[k] = dx * sn + dy * c
            rhs[k] -= oh
        }
    }

    private fun index(s: Float): Int {
        var lo = 0
        var hi = rn - 2
        if (s <= rs[0]) return 0
        if (s >= rs[rn - 1]) return rn - 2
        while (lo < hi) {
            val mid = (lo + hi + 1) / 2
            if (rs[mid] <= s) lo = mid else hi = mid - 1
        }
        return lo
    }

    /** Sets [px], [py] to the world point [s] metres along the road and [d] across it. Returns the heading there. */
    private fun at(s: Float, d: Float): Float {
        val i = index(s)
        val t = ((s - rs[i]) / (rs[i + 1] - rs[i])).coerceIn(-2f, 2f)
        val h = rhs[i] + (rhs[i + 1] - rhs[i]) * t
        px = rxs[i] + (rxs[i + 1] - rxs[i]) * t + cos(h) * d
        py = rys[i] + (rys[i + 1] - rys[i]) * t - sin(h) * d
        return h
    }

    /** A flat strip on the road from [d0] to [d1] across, between road samples [i] and [i] + 1. */
    private fun DrawScope.strip(i: Int, d0: Float, d1: Float, z: Float, color: Color) {
        val c0 = cos(rhs[i]); val s0 = sin(rhs[i])
        val c1 = cos(rhs[i + 1]); val s1 = sin(rhs[i + 1])
        quad(
            rxs[i] + c0 * d0, rys[i] - s0 * d0, z,
            rxs[i] + c0 * d1, rys[i] - s0 * d1, z,
            rxs[i + 1] + c1 * d1, rys[i + 1] - s1 * d1, z,
            rxs[i + 1] + c1 * d0, rys[i + 1] - s1 * d0, z,
        )
        fill(4, color)
    }

    /** A strip along the road from [sa] to [sb], [d0] to [d1] across, at height [z]. */
    private fun DrawScope.patch(sa: Float, sb: Float, d0: Float, d1: Float, z: Float, color: Color) {
        val h0 = at(sa, 0f)
        val ax = px; val ay = py
        val h1 = at(sb, 0f)
        val bx = px; val by = py
        quad(
            ax + cos(h0) * d0, ay - sin(h0) * d0, z,
            ax + cos(h0) * d1, ay - sin(h0) * d1, z,
            bx + cos(h1) * d1, by - sin(h1) * d1, z,
            bx + cos(h1) * d0, by - sin(h1) * d0, z,
        )
        fill(4, color)
    }

    /** An upright wall along the road at [d], from [sa] to [sb], [z0] to [z1] high. */
    private fun DrawScope.wallAlong(sa: Float, sb: Float, d: Float, z0: Float, z1: Float, color: Color) {
        at(sa, d)
        val ax = px; val ay = py
        at(sb, d)
        quad(ax, ay, z0, px, py, z0, px, py, z1, ax, ay, z1)
        fill(4, color)
    }

    // ---------------------------------------------------------------- the frame

    fun DrawScope.render(sim: MotoSim, view: MotoView, nowNanos: Long) {
        scene = sim.scene
        pal = scenePalette(scene)
        far = 280f
        fogStart = 70f
        prepareMeshes()
        val w = size.width
        val h = size.height
        val dt = if (lastNanos == 0L) 0f else ((nowNanos - lastNanos) / 1e9f).coerceIn(0f, 0.1f)
        lastNanos = nowNanos
        clock += dt
        val sp = sim.s
        if (lastS.isNaN() || sp < lastS) { absHeading = 0f; lastS = 0f }
        var k = lastS
        while (k < sp) {
            val step = min(6f, sp - k)
            absHeading += MotoSim.curvature(k + step / 2) * step
            k += step
        }
        lastS = sp
        wheelSpin = (wheelSpin + sim.speed * dt / 0.3f) % (2 * Math.PI.toFloat())
        layRoad(sp)
        inTunnel = tunnelAt(sp) != null
        if (inTunnel) pal = CityPalette(pal.skyTop, pal.skyLow, Color(0xFF2A2420), pal.asphalt.darker(0.7f), pal.pavement.darker(0.7f), pal.grass, pal.carPark, pal.marking, 0.55f, false)

        val crashed = sim.status == MotoStatus.Crashed
        val bikeYaw = atan2(sim.sideSpeed, max(sim.speed, 3f))
        val rider = view == MotoView.Rider && !crashed
        val roll: Float
        if (rider) {
            // The rider's eye, leaning with the bike.
            val eye = 1.34f
            at(sp + 0.15f, sim.d + sin(sim.lean) * eye * 0.75f)
            val kick = ((sim.kmh - 80f) / 220f).coerceIn(0f, 1f)
            setCamera(px, py, cos(sim.lean) * eye, bikeYaw, 0.075f, w, h, 1.18f + 0.2f * kick, 0.47f)
            roll = sim.lean * 0.7f
        } else {
            val back = if (crashed) 6.5f + min(sim.crashAge, 2f) * 1.5f else 5.0f + min(sim.kmh, 200f) * 0.004f
            val up = if (crashed) 2.6f + min(sim.crashAge, 2f) * 0.6f else 2.0f
            at(sp - back, sim.d * 0.85f)
            setCamera(px, py, up, bikeYaw * 0.4f, if (crashed) 0.22f else 0.16f, w, h, 1.12f, 0.42f)
            roll = if (crashed) 0f else sim.lean * 0.15f
        }

        rotate(-roll * 57.2958f, Offset(w / 2, h / 2)) {
            drawBackdrop(w, h, bikeYaw + (if (rider) 0f else bikeYaw * -0.6f))
            drawRoad(sim)
            drawThings(sim, view)
            if (scene == MotoScene.Snow) drawSnowfall(w, h, sim)
        }
        if (rider) drawBars(sim, w, h)
        drawSpeedLines(sim, w, h)
        if (crashed) {
            val a = (0.45f - sim.crashAge * 0.3f).coerceIn(0f, 0.45f)
            if (a > 0f) drawRect(Color(0xFFB91C1C).copy(alpha = a))
        }
    }

    /** One bike on a turntable, for the garage; or just the bike, as an icon. */
    fun DrawScope.renderPreview(bike: Bike, angle: Float, stand: Boolean = true) {
        pal = scenePalette(MotoScene.Countryside)
        far = 210f
        fogStart = 55f
        prepareMeshes()
        val d = if (stand) 4.6f else 4.0f
        // Wide, short spaces get a wider lens, so the bike always fits the height.
        val aspect = size.width / size.height
        val lens = 0.9f * max(1f, aspect * (if (stand) 0.48f else 0.6f))
        val centre = if (stand) 0.42f else 0.6f
        setCamera(-sin(angle) * d, -cos(angle) * d, if (stand) 1.9f else 1.5f, angle, 0.2f, size.width, size.height, lens, centre)
        if (stand) {
            drawRect(Brush.verticalGradient(listOf(Color(0xFF2A3140), Color(0xFF0F131A))))
            val n = 36
            val rr = 2.4f
            for (k in 0 until n) {
                val a0 = k * 2 * Math.PI.toFloat() / n
                val a1 = (k + 1) * 2 * Math.PI.toFloat() / n
                wx[0] = 0f; wy[0] = 0f; wz[0] = 0f
                wx[1] = sin(a0) * rr; wy[1] = cos(a0) * rr; wz[1] = 0f
                wx[2] = sin(a1) * rr; wy[2] = cos(a1) * rr; wz[2] = 0f
                fill(3, if (k % 2 == 0) Color(0xFF3A4252) else Color(0xFF353C4A))
            }
        }
        drawBike(bike, 0f, 0f, 0f, 0f, 3f, Lights.Normal, 0f, rider = stand)
    }

    // ---------------------------------------------------------------- sky and far away

    private fun DrawScope.drawBackdrop(w: Float, h: Float, yaw: Float) {
        val horizon = cy - focal * (-fz) / sqrt(1f - fz * fz)
        val x0 = -w * 0.6f
        val wide = w * 2.2f
        drawRect(
            Brush.verticalGradient(0f to pal.skyTop, 1f to pal.skyLow, startY = horizon - h * 0.75f, endY = horizon),
            topLeft = Offset(x0, -h), size = Size(wide, horizon + h + 2f),
        )
        val turn = (absHeading + yaw) * focal
        val span = w * 3f
        fun wrapX(x: Float) = ((x - turn) % span + span) % span - w * 0.8f
        when (scene) {
            MotoScene.City -> {
                for (i in 0 until 50) {
                    val sx = wrapX(hash(i, 7) % 1000 / 1000f * span)
                    val sy = horizon - 20f - (hash(i, 9) % 1000) / 1000f * h * 0.5f
                    drawCircle(Color.White.copy(alpha = 0.3f + (i % 4) * 0.12f), 1.1f + (i % 3) * 0.5f, Offset(sx, sy))
                }
                val moon = Offset(wrapX(span * 0.35f), horizon - h * 0.42f)
                drawCircle(Brush.radialGradient(listOf(Color(0x55DDE6FF), Color.Transparent), moon, h * 0.16f), h * 0.16f, moon)
                drawCircle(Color(0xFFF1F3E8), h * 0.045f, moon)
            }
            MotoScene.Desert -> {
                val sun = Offset(wrapX(span * 0.6f), horizon - h * 0.14f)
                drawCircle(Brush.radialGradient(listOf(Color(0x88FFD9A0), Color.Transparent), sun, h * 0.4f), h * 0.4f, sun)
                drawCircle(Color(0xFFFFF0D0), h * 0.06f, sun)
            }
            MotoScene.Snow -> Unit
            MotoScene.Countryside -> {
                val sun = Offset(wrapX(span * 0.62f), horizon - h * 0.5f)
                drawCircle(Brush.radialGradient(listOf(Color(0x99FFFFFF), Color.Transparent), sun, h * 0.3f), h * 0.3f, sun)
                drawCircle(Color(0xFFFFFBEA), h * 0.05f, sun)
            }
        }
        // Clouds drifting by.
        if (scene != MotoScene.City) {
            val cloud = when (scene) {
                MotoScene.Snow -> Color(0xAAF4F6F8)
                MotoScene.Desert -> Color(0x88FFE7CF)
                else -> Color(0xCCFFFFFF)
            }
            for (i in 0 until 7) {
                val cxp = wrapX((i * 0.143f + 0.05f) * span - clock * 6f)
                val cyp = horizon - h * (0.18f + (i % 3) * 0.13f)
                val r = h * (0.03f + (i % 2) * 0.02f)
                drawOval(cloud, Offset(cxp - r * 2.6f, cyp - r * 0.5f), Size(r * 5.2f, r * 1.1f))
                drawOval(cloud, Offset(cxp - r * 1.3f, cyp - r * 1.1f), Size(r * 2.4f, r * 1.5f))
                drawOval(cloud, Offset(cxp - r * 0.1f, cyp - r * 0.85f), Size(r * 1.9f, r * 1.1f))
            }
        }
        // The far skyline: hills, peaks, towers or mesas.
        val step = w / 40f
        fun ridge(color: Color, height: Float, seed: Int, kind: Int, parallax: Float) {
            val p = Path()
            p.moveTo(x0, horizon + 2f)
            var x = x0
            while (x <= x0 + wide + step) {
                val a = (x + turn * parallax) / w * 6.283f
                val v = when (kind) {
                    1 -> { // jagged peaks
                        val t = (a * 0.9f + seed) % 3.1416f
                        val tri = 1f - abs(t - 1.57f) / 1.57f
                        0.35f + 0.55f * tri * (0.7f + 0.3f * sin(a * 2.3f + seed)) + 0.06f * sin(a * 9f)
                    }
                    2 -> if (sin(a * 1.4f + seed) > 0.25f) 0.72f + 0.04f * sin(a * 11f) else 0.22f + 0.08f * sin(a * 3f)
                    else -> 0.5f + 0.28f * sin(a + seed) + 0.16f * sin(a * 2.6f + seed * 2f) + 0.08f * sin(a * 6.1f + seed)
                }
                p.lineTo(x, horizon - v.coerceAtLeast(0.04f) * h * height)
                x += step
            }
            p.lineTo(x0 + wide, horizon + 2f)
            p.close()
            drawPath(p, color)
            if (kind == 1) {
                drawPath(p, Brush.verticalGradient(listOf(Color(0xEEFFFFFF), Color(0x00FFFFFF)), startY = horizon - h * height * 0.9f, endY = horizon - h * height * 0.45f))
            }
        }
        when (scene) {
            MotoScene.Countryside -> {
                ridge(Color(0xFF8FA9C2), 0.12f, 1, 0, 0.7f)
                ridge(lerp(Color(0xFF5E8A4A), pal.haze, 0.45f), 0.07f, 2, 0, 1f)
            }
            MotoScene.Snow -> {
                ridge(Color(0xFF8C9DB2), 0.3f, 1, 1, 0.6f)
                ridge(lerp(Color(0xFF6F8296), pal.haze, 0.3f), 0.16f, 3, 1, 0.85f)
            }
            MotoScene.Desert -> {
                ridge(Color(0xFFC98E6A), 0.14f, 1, 2, 0.7f)
                ridge(lerp(Color(0xFFB0704E), pal.haze, 0.3f), 0.08f, 4, 2, 1f)
            }
            MotoScene.City -> {
                val bw = w / 22f
                val first = floor((x0 + turn * 0.8f) / bw).toInt()
                for (i in first..first + 50) {
                    val x = i * bw - turn * 0.8f
                    if (x > x0 + wide) break
                    val hh = (0.08f + (hash(i, 3) % 100) / 100f * 0.22f) * h
                    val bww = bw * (0.75f + (hash(i, 5) % 30) / 100f)
                    drawRect(Color(0xFF0E1426), Offset(x, horizon - hh), Size(bww, hh + 2f))
                    val rows = (hh / (h * 0.02f)).toInt()
                    for (r in 1 until rows) for (c in 0 until 3) {
                        if (hash(i * 31 + r, c) % 5 < 2) drawRect(Color(0xAAFFCF7A), Offset(x + bww * (0.16f + c * 0.27f), horizon - hh + r * h * 0.02f), Size(bww * 0.12f, h * 0.008f))
                    }
                }
            }
        }
        // Haze where the land meets the sky, then the ground.
        drawRect(Brush.verticalGradient(0f to pal.haze.copy(alpha = 0f), 1f to pal.haze, startY = horizon - h * 0.06f, endY = horizon + 1f), topLeft = Offset(x0, horizon - h * 0.06f), size = Size(wide, h * 0.06f + 2f))
        drawRect(
            Brush.verticalGradient(0f to pal.haze, 0.25f to lerp(pal.grass, pal.haze, 0.5f), 1f to pal.grass, startY = horizon, endY = horizon + h * 0.7f),
            topLeft = Offset(x0, horizon), size = Size(wide, h * 2f),
        )
    }

    // ---------------------------------------------------------------- the road

    private fun DrawScope.drawRoad(sim: MotoSim) {
        val half = MotoSim.ROAD_HALF
        val edge = half + MotoSim.SHOULDER
        val rail = edge + 0.4f
        val two = sim.mode == MotoMode.TwoWay
        // Far to near.
        for (i in rn - 2 downTo 0) {
            val s0 = rs[i]
            val s1 = rs[i + 1]
            val dist = (rys[i] + rys[i + 1]) / 2 - camY
            if (dist < -12f) continue
            val dd = abs(dist)
            val band = floor(s0 / 8f).toInt() % 2 == 0
            // The land beside the road, in bands that rush past.
            if (dd < 160f && scene != MotoScene.City) {
                val g = if (band) pal.grass else pal.carPark
                strip(i, -60f, -rail - 0.6f, 0f, hazed(g, dd))
                strip(i, rail + 0.6f, 60f, 0f, hazed(g, dd))
            }
            if (scene == MotoScene.City && dd < 200f) {
                val g = if (band) pal.grass else pal.carPark
                strip(i, -24f, -rail - 0.2f, 0.02f, hazed(g, dd))
                strip(i, rail + 0.2f, 24f, 0.02f, hazed(g, dd))
            }
            strip(i, -rail - 0.6f, rail + 0.6f, 0f, hazed(pal.pavement, dd))
            strip(i, -half, half, 0.005f, hazed(pal.asphalt, dd))
            if (dd > 200f) continue
            val mark = hazed(pal.marking, dd)
            strip(i, -half + 0.12f, -half + 0.27f, 0.01f, mark)
            strip(i, half - 0.27f, half - 0.12f, 0.01f, mark)
            // Dashed lane lines, three metres in every twelve.
            val phase = s0 - floor(s0 / 12f) * 12f
            val dashed = phase < 4f || (s1 - s0 > 4f && floor(s1 / 12f) != floor(s0 / 12f))
            for (lane in 1 until MotoSim.LANES) {
                val d = -half + lane * MotoSim.LANE
                if (two && lane == 2) {
                    val y = hazed(Color(0xFFF2C230), dd)
                    strip(i, d - 0.2f, d - 0.08f, 0.01f, y)
                    strip(i, d + 0.08f, d + 0.2f, 0.01f, y)
                } else if (dashed && dd < 150f) {
                    strip(i, d - 0.07f, d + 0.07f, 0.01f, mark)
                }
            }
        }
        // Headlight on the road at night and in tunnels.
        if (pal.night || inTunnel) {
            val sp = sim.s
            val hd = sim.d
            at(sp + 2f, hd - 0.6f); val ax = px; val ay = py
            at(sp + 2f, hd + 0.6f); val bx = px; val by = py
            at(sp + 34f, hd + 5f); val cx2 = px; val cy2 = py
            at(sp + 34f, hd - 5f)
            quad(ax, ay, 0.03f, bx, by, 0.03f, cx2, cy2, 0.03f, px, py, 0.03f)
            if (build(4)) {
                val a = project(ax, ay, 0f)
                val b = project(px, py, 0f)
                if (a != null && b != null) drawPath(path, Brush.linearGradient(listOf(Color(0x66FFF2C4), Color(0x00FFF2C4)), a, b))
            }
        }
        // Checkpoint stripe across the road.
        if (sim.mode == MotoMode.TimeTrial) {
            val cs = sim.nextCheckpoint.toFloat()
            if (cs - sim.s < far) {
                for (k in 0 until 8) {
                    val d0 = -half + k * MotoSim.ROAD_HALF / 4
                    patch(cs - 0.6f, cs, d0, d0 + half / 4, 0.012f, if (k % 2 == 0) Color.White else Color(0xFF111827))
                    patch(cs - 1.2f, cs - 0.6f, d0, d0 + half / 4, 0.012f, if (k % 2 == 1) Color.White else Color(0xFF111827))
                }
            }
        }
    }

    // ---------------------------------------------------------------- tunnels, bridges and the roadside

    /** The tunnel at [s], as its start, or null. Desert only, after the first kilometre. */
    private fun tunnelAt(s: Float): Float? {
        if (scene != MotoScene.Desert) return null
        val k = floor(s / TUNNEL_EVERY).toInt()
        for (j in k - 1..k) {
            if (j < 1 || hash(j, 41) % 3 == 0) continue
            val start = j * TUNNEL_EVERY + 300f
            if (s >= start && s <= start + TUNNEL_LENGTH) return start
        }
        return null
    }

    private fun tunnelsIn(s0: Float, s1: Float, out: (Float) -> Unit) {
        if (scene != MotoScene.Desert) return
        val k0 = floor(s0 / TUNNEL_EVERY).toInt() - 1
        val k1 = floor(s1 / TUNNEL_EVERY).toInt()
        for (j in k0..k1) {
            if (j < 1 || hash(j, 41) % 3 == 0) continue
            val start = j * TUNNEL_EVERY + 300f
            if (start + TUNNEL_LENGTH >= s0 && start <= s1) out(start)
        }
    }

    private fun addItem(kind: Int, s: Float, d: Float, seed: Int, car: MotoCar? = null, bias: Float = 0f) {
        if (itemCount == itemKind.size) {
            val n = itemCount * 2
            itemKind = itemKind.copyOf(n); itemS = itemS.copyOf(n); itemD = itemD.copyOf(n)
            itemSeed = itemSeed.copyOf(n); itemCar = itemCar.copyOf(n); itemKeys = itemKeys.copyOf(n)
        }
        at(s, d)
        val dist = depth(px, py, 1f) + bias
        if (dist < -8f || dist > far + 30f) return
        itemKind[itemCount] = kind; itemS[itemCount] = s; itemD[itemCount] = d; itemSeed[itemCount] = seed; itemCar[itemCount] = car
        itemKeys[itemCount] = (java.lang.Float.floatToRawIntBits(dist.coerceAtLeast(0f) + 10f).toLong() shl 32) or itemCount.toLong()
        itemCount++
    }

    private fun DrawScope.drawThings(sim: MotoSim, view: MotoView) {
        itemCount = 0
        val sp = sim.s
        val s0 = sp - BEHIND + 5f
        val s1 = sp + far
        val rail = MotoSim.ROAD_HALF + MotoSim.SHOULDER + 0.4f
        for (c in sim.cars) if (c.s > s0 && c.s < s1) addItem(K_CAR, c.s, c.d, c.id, c)
        if (view == MotoView.Chase || sim.status == MotoStatus.Crashed) addItem(K_PLAYER, sp, sim.d, 0)

        // Rails or kerbs, a piece per stretch of road.
        var tunnelFrom = Float.NaN
        tunnelsIn(s0, s1) { tunnelFrom = it }
        val railStep = 8f
        var rk = floor(s0 / railStep).toInt()
        while (rk * railStep < min(s1, sp + 160f)) {
            val a = rk * railStep
            val inT = tunnelFrom.isFinite() && a >= tunnelFrom && a < tunnelFrom + TUNNEL_LENGTH
            if (inT) {
                addItem(K_TUNNEL, a, -rail - 1.5f, rk, bias = 6f)
                addItem(K_TUNNEL, a, rail + 1.5f, rk, bias = 6f)
            } else {
                addItem(K_RAIL, a, -rail, rk, bias = 1.5f)
                addItem(K_RAIL, a, rail, rk, bias = 1.5f)
            }
            rk++
        }
        tunnelsIn(s0, s1) { start ->
            addItem(K_PORTAL, start, 0f, 0, bias = 4f)
            addItem(K_PORTAL, start + TUNNEL_LENGTH, 0f, 1, bias = 4f)
        }
        // Bridges over the road in the countryside and the snow.
        if (scene == MotoScene.Countryside || scene == MotoScene.Snow) {
            val k0 = floor(s0 / BRIDGE_EVERY).toInt()
            for (k in k0..floor(s1 / BRIDGE_EVERY).toInt()) {
                if (k < 1 || hash(k, 51) % 2 == 0) continue
                val bs = k * BRIDGE_EVERY + 200f
                if (bs in s0..s1) addItem(K_BRIDGE, bs, 0f, k, bias = 3f)
            }
        }
        if (sim.mode == MotoMode.TimeTrial) {
            val cs = sim.nextCheckpoint.toFloat()
            if (cs in s0..s1) addItem(K_GANTRY, cs, 0f, 0, bias = 2f)
        }

        // The roadside: a slot every ten metres on each side.
        val slot = 10f
        var k = floor(s0 / slot).toInt()
        while (k * slot < s1) {
            val a = k * slot
            if (!(tunnelFrom.isFinite() && a > tunnelFrom - 30f && a < tunnelFrom + TUNNEL_LENGTH + 5f)) {
                for (side in intArrayOf(-1, 1)) {
                    val hsh = hash(k, side + 5 + scene.ordinal * 7)
                    val off = rail + 3f + (hsh shr 8) % 1600 / 100f
                    val kind = roadsideKind(hsh % 100, side, a)
                    if (kind != 0) addItem(kind, a + (hsh shr 4) % 6, side * (if (kind == K_LAMP) rail + 1.2f else if (kind == K_TOWER) rail + 8f + (hsh shr 8) % 800 / 100f else off), hsh)
                }
            }
            k++
        }

        java.util.Arrays.sort(itemKeys, 0, itemCount)
        for (n in itemCount - 1 downTo 0) {
            val i = (itemKeys[n] and 0xFFFFFFFFL).toInt()
            val dist = java.lang.Float.intBitsToFloat((itemKeys[n] ushr 32).toInt()) - 10f
            when (itemKind[i]) {
                K_CAR -> drawTraffic(itemCar[i]!!, dist)
                K_PLAYER -> drawPlayer(sim, dist)
                K_RAIL -> drawRail(itemS[i], itemD[i], railStep, dist)
                K_TUNNEL -> drawTunnelPiece(itemS[i], itemD[i], railStep, dist)
                K_PORTAL -> drawPortal(itemS[i], itemSeed[i] == 0, dist)
                K_BRIDGE -> drawBridge(itemS[i], dist)
                K_GANTRY -> drawGantry(itemS[i], dist)
                else -> drawRoadside(itemKind[i], itemS[i], itemD[i], itemSeed[i], dist)
            }
        }
    }

    /** What stands at a roadside slot, from a number 0..99. 0 for nothing. */
    private fun roadsideKind(r: Int, side: Int, s: Float): Int = when (scene) {
        MotoScene.Countryside -> when {
            r < 22 -> K_PINE
            r < 44 -> K_TREE
            r < 50 -> K_HOUSE
            r < 56 && side > 0 -> K_POLE
            else -> 0
        }
        MotoScene.Snow -> when {
            r < 40 -> K_SNOWPINE
            r < 50 -> K_ROCK
            r < 55 -> K_CABIN
            else -> 0
        }
        MotoScene.City -> when {
            r < 55 -> K_TOWER
            r < 85 && ((s / 10f).toInt() % 3 == 0) -> K_LAMP
            else -> 0
        }
        MotoScene.Desert -> when {
            r < 14 -> K_CACTUS
            r < 30 -> K_ROCK
            r < 34 -> K_PALM
            else -> 0
        }
    }

    private fun DrawScope.drawRail(s: Float, d: Float, len: Float, dist: Float) {
        val side = if (d > 0) 1f else -1f
        if (scene == MotoScene.City) {
            // A low concrete barrier.
            val c = shaded(Color(0xFF8A8F98), 0.9f, dist)
            wallAlong(s, s + len, d, 0f, 0.8f, c)
            patch(s, s + len, d, d + side * 0.3f, 0.8f, shaded(Color(0xFFA7ACB4), 1f, dist))
            return
        }
        if (scene == MotoScene.Snow && dist < 120f) {
            // Banks of snow piled against the rail.
            wallAlong(s, s + len, d + side * 0.3f, 0f, 0.35f + 0.1f * sin(s * 0.7f), hazed(Color(0xFFF4F7FA), dist))
        }
        if (dist > 150f) {
            wallAlong(s, s + len, d, 0.45f, 0.75f, hazed(Color(0xFF9EA6AF), dist))
            return
        }
        // Posts every four metres and a steel band.
        for (p in 0 until 2) {
            val a = s + p * len / 2
            at(a, d + side * 0.12f)
            val bx = px; val by = py
            at(a + 0.12f, d + side * 0.12f)
            quad(bx, by, 0f, px, py, 0f, px, py, 0.72f, bx, by, 0.72f)
            fill(4, shaded(Color(0xFF6B7178), 0.85f, dist))
        }
        wallAlong(s, s + len, d, 0.42f, 0.76f, shaded(Color(0xFFB7BEC6), 1f, dist))
        wallAlong(s, s + len, d - side * 0.01f, 0.57f, 0.61f, shaded(Color(0xFF8B939C), 1f, dist))
    }

    private fun DrawScope.drawTunnelPiece(s: Float, d: Float, len: Float, dist: Float) {
        val rock = Color(0xFF6E5646)
        val k = if ((s / len).toInt() % 2 == 0) 1f else 0.93f
        wallAlong(s, s + len, d, 0f, 6.4f, shaded(rock.darker(k * 0.75f), 0.8f, dist))
        if (d > 0) {
            val half = abs(d)
            patch(s, s + len, -half, half, 6.4f, shaded(rock.darker(0.55f * k), 0.75f, dist))
            // Lamps along the ceiling.
            if ((s / len).toInt() % 2 == 0) {
                patch(s + 1f, s + 3.5f, -0.5f, 0.5f, 6.35f, Color(0xFFFFE2A8))
                patch(s + 1f, s + 3.5f, -half + 0.3f, -half + 0.8f, 6.0f, Color(0xFFFFD38A))
                patch(s + 1f, s + 3.5f, half - 0.8f, half - 0.3f, 6.0f, Color(0xFFFFD38A))
            }
        }
    }

    /** The rock face round a tunnel mouth. */
    private fun DrawScope.drawPortal(s: Float, entry: Boolean, dist: Float) {
        val half = MotoSim.ROAD_HALF + MotoSim.SHOULDER + 1.9f
        val h = at(s, 0f)
        val c = cos(h); val sn = sin(h)
        val ox = px; val oy = py
        fun face(d0: Float, d1: Float, z0: Float, z1: Float, color: Color) {
            quad(ox + c * d0, oy - sn * d0, z0, ox + c * d1, oy - sn * d1, z0, ox + c * d1, oy - sn * d1, z1, ox + c * d0, oy - sn * d0, z1)
            fill(4, color)
        }
        val rock = shaded(Color(0xFFB07A55), if (entry) 0.95f else 0.7f, dist)
        face(-60f, -half, 0f, 22f, rock)
        face(half, 60f, 0f, 22f, rock)
        face(-half, half, 6.4f, 22f, rock)
        // A concrete frame round the opening.
        val frame = shaded(Color(0xFFCFC6B8), 0.95f, dist)
        face(-half - 0.6f, -half, 0f, 7f, frame)
        face(half, half + 0.6f, 0f, 7f, frame)
        face(-half - 0.6f, half + 0.6f, 6.4f, 7f, frame)
    }

    private fun DrawScope.drawBridge(s: Float, dist: Float) {
        val h = at(s, 0f)
        val c = cos(h); val sn = sin(h)
        val ox = px; val oy = py
        val concrete = Color(0xFFB9B4AA)
        // Pillars outside the rails, then the deck.
        for (side in floatArrayOf(-1f, 1f)) {
            val d = side * (MotoSim.ROAD_HALF + MotoSim.SHOULDER + 2.2f)
            box(ox + c * d, oy - sn * d, h, -0.6f, 0.6f, -0.6f, 0.6f, 0f, 5.6f, concrete.darker(0.9f), dist)
        }
        box(ox, oy, h, -3.5f, 3.5f, -24f, 24f, 5.6f, 6.7f, concrete, dist)
        box(ox, oy, h, -3.5f, -3.3f, -24f, 24f, 6.7f, 7.6f, Color(0xFF8E959E), dist)
        box(ox, oy, h, 3.3f, 3.5f, -24f, 24f, 6.7f, 7.6f, Color(0xFF8E959E), dist)
    }

    private fun DrawScope.drawGantry(s: Float, dist: Float) {
        val h = at(s, 0f)
        val c = cos(h); val sn = sin(h)
        val ox = px; val oy = py
        val half = MotoSim.ROAD_HALF + MotoSim.SHOULDER
        for (side in floatArrayOf(-1f, 1f)) {
            val d = side * (half + 0.5f)
            box(ox + c * d, oy - sn * d, h, -0.25f, 0.25f, -0.25f, 0.25f, 0f, 6.2f, Color(0xFFE5E7EB), dist)
        }
        // A chequered banner.
        val n = 12
        for (k in 0 until n) {
            val d0 = -half - 0.5f + k * (half * 2 + 1f) / n
            val d1 = d0 + (half * 2 + 1f) / n
            for (row in 0 until 2) {
                val z0 = 5.0f + row * 0.6f
                quad(ox + c * d0, oy - sn * d0, z0, ox + c * d1, oy - sn * d1, z0, ox + c * d1, oy - sn * d1, z0 + 0.6f, ox + c * d0, oy - sn * d0, z0 + 0.6f)
                fill(4, hazed(if ((k + row) % 2 == 0) Color.White else Color(0xFF111827), dist))
            }
        }
    }

    private fun DrawScope.drawRoadside(kind: Int, s: Float, d: Float, seed: Int, dist: Float) {
        val h = at(s, d)
        val x = px
        val y = py
        val base = project(x, y, 0f) ?: return
        val scale = focal / max(depth(x, y, 0f), 0.5f)
        val var1 = (seed shr 10) % 100 / 100f
        when (kind) {
            K_PINE, K_SNOWPINE -> {
                val tall = 7f + var1 * 6f
                val wide = tall * 0.36f
                drawLine(hazed(Color(0xFF4A3426), dist), base, Offset(base.x, base.y - tall * 0.25f * scale), strokeWidth = max(1f, 0.35f * scale))
                val green = if (kind == K_SNOWPINE) Color(0xFF2F5547) else Color(0xFF2E6B3A)
                for (tier in 0 until 3) {
                    val z0 = tall * (0.18f + tier * 0.25f)
                    val z1 = z0 + tall * 0.42f
                    val r = wide * (1f - tier * 0.25f) * scale
                    val p = Path()
                    p.moveTo(base.x, base.y - z1 * scale)
                    p.lineTo(base.x + r, base.y - z0 * scale)
                    p.lineTo(base.x - r, base.y - z0 * scale)
                    p.close()
                    drawPath(p, hazed(green.darker(0.85f + tier * 0.07f), dist))
                    if (kind == K_SNOWPINE) {
                        val q = Path()
                        q.moveTo(base.x, base.y - z1 * scale)
                        q.lineTo(base.x + r * 0.55f, base.y - (z0 + (z1 - z0) * 0.45f) * scale)
                        q.lineTo(base.x - r * 0.35f, base.y - (z0 + (z1 - z0) * 0.5f) * scale)
                        q.close()
                        drawPath(q, hazed(Color(0xFFF4F7FA), dist))
                    } else {
                        val q = Path()
                        q.moveTo(base.x, base.y - z1 * scale)
                        q.lineTo(base.x + r, base.y - z0 * scale)
                        q.lineTo(base.x + r * 0.2f, base.y - z0 * scale)
                        q.close()
                        drawPath(q, hazed(green.lighter(0.12f), dist))
                    }
                }
            }
            K_TREE -> {
                val tall = 5f + var1 * 4f
                drawLine(hazed(Color(0xFF5A3F2B), dist), base, Offset(base.x, base.y - tall * 0.55f * scale), strokeWidth = max(1f, 0.4f * scale))
                val leaf = if (var1 > 0.5f) Color(0xFF3F7A2E) else Color(0xFF4E8A34)
                val top = Offset(base.x, base.y - tall * 0.75f * scale)
                drawCircle(hazed(leaf.darker(0.8f), dist), tall * 0.34f * scale, top + Offset(0.6f * scale, 0.5f * scale))
                drawCircle(hazed(leaf, dist), tall * 0.3f * scale, top + Offset(-0.5f * scale, -0.3f * scale))
                drawCircle(hazed(leaf.lighter(0.15f), dist), tall * 0.14f * scale, top + Offset(-1.0f * scale, -0.9f * scale))
            }
            K_HOUSE, K_CABIN -> {
                val wall = if (kind == K_CABIN) Color(0xFF7A4E32) else listOf(Color(0xFFE8DCC4), Color(0xFFC9B48F), Color(0xFFD7D2C6))[seed % 3]
                val roof = if (kind == K_CABIN) Color(0xFFF1F4F8) else listOf(Color(0xFF9A3B2E), Color(0xFF5B4A42), Color(0xFF7A3328))[(seed shr 3) % 3]
                val hl = 4f + var1 * 2f
                val hw = 3.5f
                box(x, y, h, -hl, hl, -hw, hw, 0f, 3.2f, wall, dist)
                // A pitched roof: two slopes and the gable ends.
                val f1 = sin(h); val f2 = cos(h); val r1 = cos(h); val r2 = -sin(h)
                fun pxw(a: Float, b: Float) = x + f1 * a + r1 * b
                fun pyw(a: Float, b: Float) = y + f2 * a + r2 * b
                val ridge = 5.2f
                val toCam = (camX - x) * r1 + (camY - y) * r2
                for (sd in floatArrayOf(-1f, 1f)) {
                    if (toCam * sd < 0) continue
                    quad(pxw(-hl - 0.3f, sd * (hw + 0.4f)), pyw(-hl - 0.3f, sd * (hw + 0.4f)), 3.0f, pxw(hl + 0.3f, sd * (hw + 0.4f)), pyw(hl + 0.3f, sd * (hw + 0.4f)), 3.0f, pxw(hl + 0.3f, 0f), pyw(hl + 0.3f, 0f), ridge, pxw(-hl - 0.3f, 0f), pyw(-hl - 0.3f, 0f), ridge)
                    fill(4, shaded(roof, if (sd > 0) 0.95f else 0.75f, dist))
                }
                val alongCam = (camX - x) * f1 + (camY - y) * f2
                val ea = if (alongCam > 0) hl else -hl
                wx[0] = pxw(ea, -hw); wy[0] = pyw(ea, -hw); wz[0] = 3.2f
                wx[1] = pxw(ea, hw); wy[1] = pyw(ea, hw); wz[1] = 3.2f
                wx[2] = pxw(ea, 0f); wy[2] = pyw(ea, 0f); wz[2] = ridge - 0.1f
                fill(3, shaded(wall, 0.85f, dist))
                // Windows on the side facing the road.
                if (dist < 120f) {
                    val sb = if (toCam > 0) hw + 0.02f else -hw - 0.02f
                    for (wi in 0 until 2) {
                        val a0 = -hl * 0.6f + wi * hl * 0.8f
                        quad(pxw(a0, sb), pyw(a0, sb), 1.2f, pxw(a0 + 1.2f, sb), pyw(a0 + 1.2f, sb), 1.2f, pxw(a0 + 1.2f, sb), pyw(a0 + 1.2f, sb), 2.3f, pxw(a0, sb), pyw(a0, sb), 2.3f)
                        fill(4, hazed(Color(0xFF3B5570), dist))
                    }
                }
            }
            K_POLE -> {
                val top = Offset(base.x, base.y - 8.5f * scale)
                drawLine(hazed(Color(0xFF6B513B), dist), base, top, strokeWidth = max(1f, 0.25f * scale))
                drawLine(hazed(Color(0xFF6B513B), dist), top + Offset(-1.2f * scale, 0.4f * scale), top + Offset(1.2f * scale, 0.4f * scale), strokeWidth = max(1f, 0.18f * scale))
            }
            K_ROCK -> {
                // A boulder: an uneven lump, lit from above.
                val col = if (scene == MotoScene.Desert) Color(0xFFA7633F) else Color(0xFF7D8590)
                val sz = (1.0f + var1 * 2.2f) * scale
                val p = Path()
                val n = 8
                for (j in 0..n) {
                    val t = Math.PI.toFloat() * j / n
                    val rr = sz * (0.8f + ((seed shr (j % 16)) and 3) * 0.08f)
                    val qx = base.x - cos(t) * rr * 1.3f
                    val qy = base.y - sin(t) * rr
                    if (j == 0) p.moveTo(qx, base.y) else p.lineTo(qx, qy)
                }
                p.close()
                drawPath(p, Brush.verticalGradient(listOf(hazed(col.lighter(0.12f), dist), hazed(col.darker(0.6f), dist)), startY = base.y - sz, endY = base.y))
                if (scene == MotoScene.Snow) drawOval(hazed(Color(0xFFF4F7FA), dist), Offset(base.x - sz * 0.9f, base.y - sz * 1.02f), Size(sz * 1.7f, sz * 0.45f))
            }
            K_CACTUS -> {
                val tall = 3.5f + var1 * 3f
                val green = hazed(Color(0xFF4E7A3A), dist)
                val wd = max(1.5f, 0.5f * scale)
                drawLine(green, base, Offset(base.x, base.y - tall * scale), strokeWidth = wd, cap = androidx.compose.ui.graphics.StrokeCap.Round)
                val armY = base.y - tall * 0.5f * scale
                drawLine(green, Offset(base.x, armY), Offset(base.x + 0.9f * scale, armY), strokeWidth = wd * 0.8f, cap = androidx.compose.ui.graphics.StrokeCap.Round)
                drawLine(green, Offset(base.x + 0.9f * scale, armY), Offset(base.x + 0.9f * scale, armY - 1.2f * scale), strokeWidth = wd * 0.8f, cap = androidx.compose.ui.graphics.StrokeCap.Round)
                val arm2 = base.y - tall * 0.65f * scale
                drawLine(green, Offset(base.x, arm2), Offset(base.x - 0.8f * scale, arm2), strokeWidth = wd * 0.75f, cap = androidx.compose.ui.graphics.StrokeCap.Round)
                drawLine(green, Offset(base.x - 0.8f * scale, arm2), Offset(base.x - 0.8f * scale, arm2 - 0.9f * scale), strokeWidth = wd * 0.75f, cap = androidx.compose.ui.graphics.StrokeCap.Round)
            }
            K_PALM -> {
                val tall = 8f + var1 * 3f
                val top = Offset(base.x + 0.8f * scale, base.y - tall * scale)
                drawLine(hazed(Color(0xFF8A6A48), dist), base, top, strokeWidth = max(1f, 0.35f * scale))
                val leaf = hazed(Color(0xFF3E7A3A), dist)
                for (j in 0 until 6) {
                    val a = j * 1.047f + var1
                    val tip = top + Offset(cos(a) * 3.2f * scale, (sin(a) * 0.5f + 1.2f) * scale)
                    val mid = top + Offset(cos(a) * 1.6f * scale, (sin(a) * 0.3f - 0.4f) * scale)
                    val p = Path()
                    p.moveTo(top.x, top.y)
                    p.quadraticBezierTo(mid.x, mid.y - 0.5f * scale, tip.x, tip.y)
                    p.quadraticBezierTo(mid.x, mid.y + 0.3f * scale, top.x, top.y)
                    drawPath(p, leaf)
                }
            }
            K_LAMP -> {
                val side = if (d > 0) -1f else 1f
                val top = Offset(base.x, base.y - 8f * scale)
                drawLine(hazed(Color(0xFF4B5563), dist), base, top, strokeWidth = max(1f, 0.2f * scale))
                // The arm reaches out over the road.
                at(s, d + side * 2.2f)
                val tip = project(px, py, 8f) ?: return
                drawLine(hazed(Color(0xFF4B5563), dist), top, tip, strokeWidth = max(1f, 0.15f * scale))
                val r = max(2f, 0.5f * scale)
                drawCircle(Color(0xFFFFF1C9), r, tip)
                if (pal.night) drawCircle(Brush.radialGradient(listOf(Color(0x77FFD98A), Color.Transparent), tip, r * 7f), r * 7f, tip)
                if (pal.night && dist < 90f) {
                    at(s, d + side * 2.2f)
                    val g = project(px, py, 0f)
                    if (g != null) drawOval(Brush.radialGradient(listOf(Color(0x40FFD98A), Color.Transparent), g, r * 9f), Offset(g.x - r * 9f, g.y - r * 3f), Size(r * 18f, r * 6f))
                }
            }
            K_TOWER -> drawTower(x, y, h, seed, dist)
        }
    }

    /** A city block: a tall box with lit floors facing the road. */
    private fun DrawScope.drawTower(x: Float, y: Float, h: Float, seed: Int, dist: Float) {
        val tall = 14f + (seed shr 6) % 36
        val hl = 4.5f + (seed shr 3) % 4
        val hw = 4f + (seed shr 9) % 3
        val colors = listOf(Color(0xFF3B4252), Color(0xFF4A3F3A), Color(0xFF2F3E4E), Color(0xFF51504A), Color(0xFF3A4A44))
        val wall = colors[seed % colors.size]
        box(x, y, h, -hl, hl, -hw, hw, 0f, tall, wall, dist)
        if (dist > 230f) return
        // Lit floors on whichever sides face you.
        val f1 = sin(h); val f2 = cos(h); val r1 = cos(h); val r2 = -sin(h)
        val toCamB = (camX - x) * r1 + (camY - y) * r2
        val toCamA = (camX - x) * f1 + (camY - y) * f2
        val warm = listOf(Color(0xFFFFD27A), Color(0xFFBFE3FF), Color(0xFFFFE9B8))[(seed shr 4) % 3]
        val floors = (tall / 3.4f).toInt()
        for (fl in 1 until floors) {
            val z0 = fl * 3.4f - 1.6f
            val lit = hash(seed, fl) % 10
            if (lit < 3) continue
            val col = hazed(warm.copy(alpha = 0.55f + lit * 0.04f), dist)
            if (abs(toCamB) > hw) {
                val b = if (toCamB > 0) hw + 0.03f else -hw - 0.03f
                quad(x + f1 * -hl * 0.85f + r1 * b, y + f2 * -hl * 0.85f + r2 * b, z0, x + f1 * hl * 0.85f + r1 * b, y + f2 * hl * 0.85f + r2 * b, z0, x + f1 * hl * 0.85f + r1 * b, y + f2 * hl * 0.85f + r2 * b, z0 + 1.3f, x + f1 * -hl * 0.85f + r1 * b, y + f2 * -hl * 0.85f + r2 * b, z0 + 1.3f)
                fill(4, col)
            }
            if (abs(toCamA) > hl) {
                val a = if (toCamA > 0) hl + 0.03f else -hl - 0.03f
                quad(x + f1 * a + r1 * -hw * 0.8f, y + f2 * a + r2 * -hw * 0.8f, z0, x + f1 * a + r1 * hw * 0.8f, y + f2 * a + r2 * hw * 0.8f, z0, x + f1 * a + r1 * hw * 0.8f, y + f2 * a + r2 * hw * 0.8f, z0 + 1.3f, x + f1 * a + r1 * -hw * 0.8f, y + f2 * a + r2 * -hw * 0.8f, z0 + 1.3f)
                fill(4, col.copy(alpha = col.alpha * 0.8f))
            }
        }
    }

    // ---------------------------------------------------------------- vehicles

    private fun DrawScope.drawTraffic(c: MotoCar, dist: Float) {
        val hd = at(c.s, c.d) + if (c.oncoming) Math.PI.toFloat() else 0f
        val x = px
        val y = py
        val paint = TRAFFIC_PAINT[c.color % TRAFFIC_PAINT.size]
        val lights = if (c.braking) Lights.Brake else Lights.Normal
        meshRoll = 0f
        val spin = (c.s / 0.33f) % (2 * Math.PI.toFloat())
        when (c.kind) {
            MotoVehicle.Hatch -> drawCar(x, y, hd, c.kind.length, c.kind.width, paint, dist, 0, lights, spin = spin)
            MotoVehicle.Saloon -> drawCar(x, y, hd, c.kind.length, c.kind.width, paint, dist, 1, lights, spin = spin)
            MotoVehicle.Coupe -> drawCar(x, y, hd, c.kind.length, c.kind.width, paint, dist, 4, lights, spin = spin)
            MotoVehicle.Pickup -> drawCar(x, y, hd, c.kind.length, c.kind.width, paint, dist, 2, lights, spin = spin)
            MotoVehicle.Van -> drawCar(x, y, hd, c.kind.length, c.kind.width, paint.lighter(0.5f), dist, 5, lights, spin = spin)
            MotoVehicle.Lorry -> drawLorry(x, y, hd, c, paint, dist, lights)
            MotoVehicle.Bus -> drawBusBody(x, y, hd, c, paint, dist, lights)
        }
        if (c.targetLane >= 0 && ((clock * 2.8f).toInt() % 2 == 0) && dist < 120f) {
            val side = if (c.targetLane > c.lane) 1f else -1f
            val sideWorld = if (c.oncoming) -side else side
            val hl = c.kind.length / 2
            val hw = c.kind.width / 2
            for (end in floatArrayOf(1f, -1f)) {
                val bx = x + sin(hd) * hl * end * 0.98f + cos(hd) * hw * sideWorld * 0.9f
                val by = y + cos(hd) * hl * end * 0.98f - sin(hd) * hw * sideWorld * 0.9f
                val p = project(bx, by, 0.8f) ?: continue
                val sc = focal / max(depth(bx, by, 0.8f), 0.3f)
                drawCircle(Color(0xFFFFA726), max(1.5f, 0.17f * sc), p)
                drawCircle(Color(0x55FFA726), max(3f, 0.5f * sc), p)
            }
        }
    }

    private fun DrawScope.drawLorry(x: Float, y: Float, h: Float, c: MotoCar, paint: Color, dist: Float, lights: Lights) {
        val hl = c.kind.length / 2
        val hw = c.kind.width / 2
        shadow(x, y, h, hl, hw, dist)
        // Wheels, the cargo box and the cab.
        val dark = Color(0xFF1C1E22)
        box(x, y, h, -hl + 0.3f, hl - 0.4f, -hw + 0.15f, hw - 0.15f, 0.25f, 1.0f, dark, dist)
        box(x, y, h, -hl, hl - 2.3f, -hw, hw, 1.0f, 3.6f, Color(0xFFE5E7EB).darker(if (c.color % 3 == 0) 0.85f else 1f), dist)
        box(x, y, h, hl - 2.2f, hl, -hw + 0.05f, hw - 0.05f, 0.6f, 2.9f, paint, dist, front = 0.35f)
        sideBand(x, y, h, hl - 1.2f, hl - 0.4f, hw - 0.05f, 2.0f, 2.7f, Color(0xFF1F2A36), dist)
        endLights(x, y, h, hl, hw, 0.9f, lights, dist)
        glows(x, y, h, hl, -hl, hw - 0.3f, 0.9f, lights, dist)
    }

    private fun DrawScope.drawBusBody(x: Float, y: Float, h: Float, c: MotoCar, paint: Color, dist: Float, lights: Lights) {
        val hl = c.kind.length / 2
        val hw = c.kind.width / 2
        shadow(x, y, h, hl, hw, dist)
        box(x, y, h, -hl, hl, -hw, hw, 0.35f, 3.2f, paint, dist)
        val glass = if (pal.night) Color(0xFFE9D9A8) else Color(0xFF1F2A36)
        sideBand(x, y, h, -hl + 0.5f, hl - 1.2f, hw, 1.6f, 2.7f, glass, dist)
        box(x, y, h, hl - 0.04f, hl + 0.02f, -hw + 0.2f, hw - 0.2f, 1.3f, 2.9f, Color(0xFF1F2A36), dist)
        endLights(x, y, h, hl, hw, 0.6f, lights, dist)
        glows(x, y, h, hl, -hl, hw - 0.3f, 0.6f, lights, dist)
    }

    private fun DrawScope.drawPlayer(sim: MotoSim, dist: Float) {
        val hd = at(sim.s, sim.d) + atan2(sim.sideSpeed, max(sim.speed, 3f))
        val crashed = sim.status == MotoStatus.Crashed
        val lights = if (sim.brake) Lights.Brake else Lights.Normal
        if (crashed) {
            // The bike on its side, sliding.
            val roll = (min(sim.crashAge * 5f, 1f) * 1.4f) * (if (sim.lean >= 0f) 1f else -1f)
            drawBike(sim.spec.bike, px, py, hd + sim.crashAge * 0.8f, roll, dist, Lights.Off, 0f, rider = false)
            // The rider tumbling along behind.
            at(sim.s - 2.5f - sim.crashAge * 2f, sim.d + 1.2f)
            val p = project(px, py, 0.35f)
            if (p != null) {
                val sc = focal / max(depth(px, py, 0.35f), 0.5f)
                drawOval(Color(sim.spec.bike.accent), Offset(p.x - 0.55f * sc, p.y - 0.25f * sc), Size(1.1f * sc, 0.5f * sc))
                drawCircle(Color(sim.spec.bike.paint), 0.17f * sc, Offset(p.x + 0.6f * sc, p.y - 0.12f * sc))
            }
            return
        }
        drawBike(sim.spec.bike, px, py, hd, sim.lean, dist, lights, wheelSpin, rider = true)
    }

    /** A bike and its rider at a world point, leaning [roll] radians to the right. */
    /** A flat oval on the ground, [hl] long and [hw] wide, along heading [h]: soft shadows. */
    private fun DrawScope.groundOval(x: Float, y: Float, h: Float, hl: Float, hw: Float, color: Color, z: Float) {
        if (!visible(x, y, z, hl)) return
        val n = 16
        val f1 = sin(h); val f2 = cos(h)
        for (k in 0 until n) {
            val a = k * 2f * Math.PI.toFloat() / n
            val along = cos(a) * hl
            val across = sin(a) * hw
            wx[k] = x + f1 * along + f2 * across
            wy[k] = y + f2 * along - f1 * across
            wz[k] = z
        }
        fill(n, color)
    }

    private fun DrawScope.drawBike(bike: Bike, x: Float, y: Float, h: Float, roll: Float, dist: Float, lights: Lights, spin: Float, rider: Boolean) {
        val m = BikeMeshes.of(bike.style, rider)
        val paint = Color(bike.paint)
        val accent = Color(bike.accent)
        paintR = paint.red; paintG = paint.green; paintB = paint.blue
        roofR = accent.red; roofG = accent.green; roofB = accent.blue
        carLights = lights
        carDist = dist
        // A soft shadow, shifted to the side the bike leans.
        val off = sin(roll) * 0.5f
        val sx = x + cos(h) * off
        val sy = y - sin(h) * off
        val spread = abs(sin(roll)) * 0.3f
        groundOval(sx, sy, h, 1.25f, 0.55f + spread, Color.Black.copy(alpha = 0.07f), 0.03f)
        groundOval(sx, sy, h, 1.05f, 0.36f + spread, Color.Black.copy(alpha = 0.1f), 0.032f)
        groundOval(sx, sy, h, 0.85f, 0.2f + spread * 0.7f, Color.Black.copy(alpha = 0.14f), 0.034f)
        meshRoll = roll
        drawMesh(m, x, y, h, 0f, spin, null)
        meshRoll = 0f
        if (lights == Lights.Brake || pal.night || inTunnel) {
            val back = Offset(0f, 0f)
            val tb = x - sin(h) * 0.85f
            val tyy = y - cos(h) * 0.85f
            val p = project(tb + cos(h) * sin(roll), tyy - sin(h) * sin(roll), 1.0f * cos(roll)) ?: back
            if (p != back) {
                val sc = focal / max(depth(tb, tyy, 1f), 0.5f)
                val col = if (lights == Lights.Brake) Color(0xFFFF2A2A) else Color(0xFFB71C1C)
                drawCircle(Brush.radialGradient(listOf(col.copy(alpha = 0.55f), col.copy(alpha = 0f)), p, max(3f, 0.35f * sc)), max(3f, 0.35f * sc), p)
            }
        }
    }

    // ---------------------------------------------------------------- weather and speed

    private fun DrawScope.drawSnowfall(w: Float, h: Float, sim: MotoSim) {
        val fall = clock
        val rush = sim.speed * 0.02f
        for (i in 0 until 70) {
            val seedX = (hash(i, 13) % 1000) / 1000f
            val seedY = (hash(i, 17) % 1000) / 1000f
            val sp = 0.08f + (i % 5) * 0.03f
            val t = (seedY + fall * (sp + rush * 0.05f)) % 1f
            // Flakes stream outwards from the middle as you ride.
            val cxp = w / 2 + (seedX - 0.5f) * w * (1f + t * rush * 2f)
            val cyp = -h * 0.1f + t * h * 1.2f
            drawCircle(Color.White.copy(alpha = 0.75f), 1.2f + (i % 3) * 0.8f + t * 1.5f, Offset(cxp, cyp))
        }
    }

    private fun DrawScope.drawSpeedLines(sim: MotoSim, w: Float, h: Float) {
        val strength = ((sim.kmh - 150f) / 120f).coerceIn(0f, 1f)
        if (strength <= 0f || sim.status != MotoStatus.Running) return
        val c = Offset(w / 2, h * 0.45f)
        val reach = w * 0.75f
        for (i in 0 until 20) {
            val hs = hash(i, 11)
            val ang = (hs % 360) * 0.01745f
            val dx = cos(ang)
            val dy = sin(ang)
            if (abs(dx) < 0.55f) continue
            val t = (clock * (1.7f + (hs shr 9) % 10 * 0.12f) + (hs shr 4) % 100 / 100f) % 1f
            val r0 = reach * (0.3f + t * 0.8f)
            val r1 = r0 + reach * (0.08f + t * 0.2f)
            drawLine(Color.White.copy(alpha = 0.3f * strength * t), Offset(c.x + dx * r0, c.y + dy * r0 * 0.6f), Offset(c.x + dx * r1, c.y + dy * r1 * 0.6f), strokeWidth = 1.5f + t * 3f)
        }
    }

    // ---------------------------------------------------------------- over the bars

    private fun DrawScope.drawBars(sim: MotoSim, w: Float, h: Float) {
        val bike = sim.spec.bike
        // The bars turn a little with the steering and buzz at speed.
        val buzz = (sim.kmh / 300f) * 1.4f
        val jx = sin(clock * 61f) * buzz
        val jy = cos(clock * 47f) * buzz
        val turn = (sim.sideSpeed / 7f).coerceIn(-1f, 1f) * 3f
        rotate(turn, Offset(w / 2, h * 1.3f)) {
            translateBy(jx, jy) {
                when (bike.style) {
                    BikeStyle.Sport -> sportBars(sim, w, h)
                    BikeStyle.Naked -> nakedBars(sim, w, h)
                    BikeStyle.Cruiser -> cruiserBars(sim, w, h)
                    BikeStyle.Scooter -> scooterBars(sim, w, h)
                    BikeStyle.Trail -> trailBars(sim, w, h)
                    BikeStyle.Cafe -> cafeBars(sim, w, h)
                    BikeStyle.Adventure -> adventureBars(sim, w, h)
                    BikeStyle.Touring -> touringBars(sim, w, h)
                }
            }
        }
    }

    private inline fun DrawScope.translateBy(x: Float, y: Float, block: DrawScope.() -> Unit) {
        drawContext.transform.translate(x, y)
        block()
        drawContext.transform.translate(-x, -y)
    }

    private fun light(c: Color, k: Float) = if (pal.night || inTunnel) c.darker(0.55f + 0.2f * k) else c.darker(0.75f + 0.25f * k)

    /** A gloved hand round a grip at [g], the forearm reaching up from the bottom of the view. */
    private fun DrawScope.hand(g: Offset, w: Float, h: Float, right: Boolean, suit: Color, stripe: Color) {
        val sd = if (right) 1f else -1f
        val gw = w * 0.1f
        val gh = h * 0.12f
        // The grip's rubber end showing past the glove.
        drawRoundRect(light(Color(0xFF111214), 1f), Offset(if (right) g.x + gw * 0.3f else g.x - gw * 0.3f - w * 0.035f, g.y - h * 0.022f), Size(w * 0.035f, h * 0.044f), androidx.compose.ui.geometry.CornerRadius(h * 0.012f))
        // Forearm, in the suit, with a stripe down its outer edge.
        val arm = Path()
        val bo = Offset(g.x + sd * w * 0.13f, h * 1.04f)
        val bi = Offset(g.x - sd * w * 0.07f, h * 1.04f)
        val wi = Offset(g.x - sd * gw * 0.36f, g.y + gh * 0.32f)
        val wo = Offset(g.x + sd * gw * 0.42f, g.y + gh * 0.25f)
        arm.moveTo(bo.x, bo.y)
        arm.lineTo(bi.x, bi.y)
        arm.quadraticBezierTo(wi.x - sd * w * 0.01f, (wi.y + bi.y) / 2, wi.x, wi.y)
        arm.lineTo(wo.x, wo.y)
        arm.quadraticBezierTo(wo.x + sd * w * 0.04f, (wo.y + bo.y) / 2, bo.x, bo.y)
        arm.close()
        drawPath(arm, Brush.horizontalGradient(listOf(light(suit.lighter(0.18f), 1f), light(suit.darker(0.55f), 1f)).let { if (right) it else it.reversed() }, startX = min(bi.x, bo.x), endX = max(bi.x, bo.x)))
        val st = Path()
        st.moveTo(wo.x - sd * gw * 0.12f, wo.y + gh * 0.05f)
        st.quadraticBezierTo(wo.x + sd * w * 0.025f, (wo.y + bo.y) / 2, bo.x - sd * w * 0.035f, bo.y)
        st.lineTo(bo.x - sd * w * 0.06f, bo.y)
        st.quadraticBezierTo(wo.x - sd * w * 0.005f, (wo.y + bo.y) / 2, wo.x - sd * gw * 0.24f, wo.y + gh * 0.08f)
        st.close()
        drawPath(st, light(stripe, 0.9f))
        // Glove cuff over the sleeve.
        drawRoundRect(light(Color(0xFF1E2024), 1f), Offset(g.x - gw * 0.42f, g.y + gh * 0.12f), Size(gw * 0.84f, gh * 0.3f), androidx.compose.ui.geometry.CornerRadius(gh * 0.1f))
        // Back of the hand, rounded over the grip.
        val back = Path()
        back.moveTo(g.x - gw * 0.46f, g.y + gh * 0.2f)
        back.cubicTo(g.x - gw * 0.56f, g.y - gh * 0.3f, g.x - gw * 0.3f, g.y - gh * 0.62f, g.x, g.y - gh * 0.62f)
        back.cubicTo(g.x + gw * 0.3f, g.y - gh * 0.62f, g.x + gw * 0.56f, g.y - gh * 0.3f, g.x + gw * 0.46f, g.y + gh * 0.2f)
        back.close()
        drawPath(back, Brush.verticalGradient(listOf(light(Color(0xFF4A4E57), 1f), light(Color(0xFF1A1C20), 1f)), startY = g.y - gh * 0.62f, endY = g.y + gh * 0.2f))
        // Curled fingers along the front of the grip.
        for (f in 0 until 4) {
            val fx = g.x - gw * 0.33f + f * gw * 0.22f
            drawOval(light(Color(0xFF2C2F35), 1f), Offset(fx - gw * 0.11f, g.y - gh * 0.66f), Size(gw * 0.22f, gh * 0.22f))
            drawOval(Color.White.copy(alpha = 0.1f), Offset(fx - gw * 0.07f, g.y - gh * 0.64f), Size(gw * 0.12f, gh * 0.07f))
        }
        // The thumb, on the inner side.
        drawOval(light(Color(0xFF26292E), 1f), Offset(g.x - sd * gw * 0.5f - gw * 0.13f, g.y - gh * 0.38f), Size(gw * 0.26f, gh * 0.36f))
        // Hard knuckle guard in the stripe colour.
        drawRoundRect(light(stripe.darker(0.85f), 1f), Offset(g.x - gw * 0.3f, g.y - gh * 0.48f), Size(gw * 0.6f, gh * 0.2f), androidx.compose.ui.geometry.CornerRadius(gh * 0.08f))
        drawRoundRect(Color.White.copy(alpha = 0.18f), Offset(g.x - gw * 0.24f, g.y - gh * 0.46f), Size(gw * 0.3f, gh * 0.06f), androidx.compose.ui.geometry.CornerRadius(gh * 0.03f))
    }

    /** A tube between two points with a light edge, for bars and stalks. */
    private fun DrawScope.tubeLine(a: Offset, b: Offset, width: Float, color: Color, chrome: Boolean = false) {
        drawLine(light(color.darker(0.6f), 1f), a, b, strokeWidth = width, cap = androidx.compose.ui.graphics.StrokeCap.Round)
        drawLine(light(color, 1f), a + Offset(0f, -width * 0.12f), b + Offset(0f, -width * 0.12f), strokeWidth = width * 0.6f, cap = androidx.compose.ui.graphics.StrokeCap.Round)
        if (chrome) drawLine(Color.White.copy(alpha = 0.55f), a + Offset(0f, -width * 0.25f), b + Offset(0f, -width * 0.25f), strokeWidth = width * 0.18f, cap = androidx.compose.ui.graphics.StrokeCap.Round)
    }

    /** A mirror on a stalk from [from], its glass at [at]; it shows the road behind and anything close in that lane. */
    private fun DrawScope.mirror(sim: MotoSim, from: Offset, at: Offset, mw: Float, mh: Float, round: Boolean, housing: Color, right: Boolean) {
        tubeLine(from, at, mh * 0.12f, Color(0xFF2A2D33))
        val r = androidx.compose.ui.geometry.RoundRect(at.x - mw / 2, at.y - mh / 2, at.x + mw / 2, at.y + mh / 2, if (round) mw / 2 else mh * 0.35f, if (round) mh / 2 else mh * 0.35f)
        val outer = Path().apply { addRoundRect(r) }
        drawPath(outer, Brush.verticalGradient(listOf(light(housing.lighter(0.15f), 1f), light(housing.darker(0.7f), 1f)), startY = r.top, endY = r.bottom))
        val inset = mh * 0.1f
        val g = androidx.compose.ui.geometry.RoundRect(r.left + inset, r.top + inset, r.right - inset, r.bottom - inset, if (round) (mw / 2 - inset) else mh * 0.28f, if (round) (mh / 2 - inset) else mh * 0.28f)
        val glass = Path().apply { addRoundRect(g) }
        drawPath(glass, Brush.verticalGradient(0f to pal.skyLow, 0.5f to pal.haze, 0.52f to pal.asphalt, 1f to pal.asphalt.darker(0.8f), startY = g.top, endY = g.bottom))
        // Road lines in the glass.
        val mid = (g.top + g.bottom) / 2
        drawLine(pal.marking.copy(alpha = 0.6f), Offset((g.left + g.right) / 2, mid), Offset(if (right) g.left else g.right, g.bottom), strokeWidth = 1.5f)
        // Something behind you on that side?
        val behind = sim.cars.firstOrNull { c ->
            !c.oncoming && c.s < sim.s && sim.s - c.s < 40f && (if (right) c.d > sim.d - 0.5f else c.d < sim.d + 0.5f) && abs(c.d - sim.d) < 5f
        }
        if (behind != null) {
            val k = 1f - (sim.s - behind.s) / 40f
            val cw = (g.right - g.left) * (0.25f + 0.5f * k)
            val chh = (g.bottom - g.top) * (0.2f + 0.35f * k)
            val ccx = (g.left + g.right) / 2 + (behind.d - sim.d) / 5f * (g.right - g.left) * 0.4f
            drawRoundRect(TRAFFIC_PAINT[behind.color % TRAFFIC_PAINT.size].darker(0.8f), Offset(ccx - cw / 2, mid - chh * 0.4f), Size(cw, chh), androidx.compose.ui.geometry.CornerRadius(chh * 0.25f))
            drawRect(Color(0xFF1F2A36), Offset(ccx - cw * 0.35f, mid - chh * 0.3f), Size(cw * 0.7f, chh * 0.3f))
        }
        drawPath(glass, Brush.linearGradient(listOf(Color.White.copy(alpha = 0.22f), Color.Transparent), Offset(g.left, g.top), Offset(g.right, g.bottom)))
    }

    private fun DrawScope.text(s: String, x: Float, y: Float, size: Float, color: Int) {
        textPaint.textSize = size
        textPaint.color = color
        drawContext.canvas.nativeCanvas.drawText(s, x, y, textPaint)
    }

    private fun DrawScope.dial(c: Offset, r: Float, value: Float, face: Color, ring: Color, label: String) {
        drawCircle(Brush.radialGradient(listOf(ring.lighter(0.4f), ring.darker(0.5f)), c, r * 1.15f), r * 1.12f, c)
        drawCircle(face, r, c)
        for (t in 0..10) {
            val a = (135f + t * 27f) * 0.01745f
            drawLine(Color.White.copy(alpha = if (t >= 8) 0.9f else 0.7f), c + Offset(cos(a) * r * 0.78f, sin(a) * r * 0.78f), c + Offset(cos(a) * r * 0.92f, sin(a) * r * 0.92f), strokeWidth = if (t % 2 == 0) 2.5f else 1.2f)
        }
        val a = (135f + value.coerceIn(0f, 1f) * 270f) * 0.01745f
        drawLine(Color(0xFFFF5A36), c, c + Offset(cos(a) * r * 0.82f, sin(a) * r * 0.82f), strokeWidth = r * 0.07f, cap = androidx.compose.ui.graphics.StrokeCap.Round)
        drawCircle(Color(0xFF111111), r * 0.1f, c)
        text(label, c.x, c.y + r * 0.55f, r * 0.26f, android.graphics.Color.argb(200, 255, 255, 255))
    }

    private fun revs(sim: MotoSim): Float {
        val gear = sim.spec.topSpeed / 6f
        val v = sim.speed
        val inGear = (v % gear) / gear
        return (0.25f + inGear * 0.65f + (if (sim.throttle) 0.08f else 0f)).coerceIn(0f, 1f)
    }

    private fun DrawScope.sportBars(sim: MotoSim, w: Float, h: Float) {
        val paint = Color(sim.spec.bike.paint)
        val accent = Color(sim.spec.bike.accent)
        // The fairing and its smoked screen.
        val fair = Path()
        fair.moveTo(w * 0.16f, h * 1.02f)
        fair.cubicTo(w * 0.22f, h * 0.84f, w * 0.34f, h * 0.76f, w * 0.5f, h * 0.745f)
        fair.cubicTo(w * 0.66f, h * 0.76f, w * 0.78f, h * 0.84f, w * 0.84f, h * 1.02f)
        fair.close()
        drawPath(fair, Brush.verticalGradient(listOf(light(paint.lighter(0.2f), 1f), light(paint.darker(0.55f), 1f)), startY = h * 0.74f, endY = h))
        val screen = Path()
        screen.moveTo(w * 0.27f, h * 0.84f)
        screen.cubicTo(w * 0.33f, h * 0.7f, w * 0.42f, h * 0.665f, w * 0.5f, h * 0.66f)
        screen.cubicTo(w * 0.58f, h * 0.665f, w * 0.67f, h * 0.7f, w * 0.73f, h * 0.84f)
        screen.cubicTo(w * 0.65f, h * 0.79f, w * 0.35f, h * 0.79f, w * 0.27f, h * 0.84f)
        screen.close()
        drawPath(screen, Brush.verticalGradient(listOf(Color(0x55101418), Color(0xCC0B0D10)), startY = h * 0.66f, endY = h * 0.84f))
        drawPath(screen, Color.White.copy(alpha = 0.08f), style = androidx.compose.ui.graphics.drawscope.Stroke(2f))
        // Inner fairing and the clocks.
        val inner = Path()
        inner.moveTo(w * 0.24f, h * 1.02f)
        inner.cubicTo(w * 0.3f, h * 0.86f, w * 0.4f, h * 0.81f, w * 0.5f, h * 0.805f)
        inner.cubicTo(w * 0.6f, h * 0.81f, w * 0.7f, h * 0.86f, w * 0.76f, h * 1.02f)
        inner.close()
        drawPath(inner, Brush.verticalGradient(listOf(light(Color(0xFF2B2F36), 1f), light(Color(0xFF0E1013), 1f)), startY = h * 0.8f, endY = h))
        val panel = androidx.compose.ui.geometry.RoundRect(w * 0.415f, h * 0.83f, w * 0.585f, h * 0.95f, h * 0.02f, h * 0.02f)
        drawPath(Path().apply { addRoundRect(panel) }, Color(0xFF050607))
        dial(Offset(w * 0.455f, h * 0.89f), h * 0.05f, revs(sim), Color(0xFF0B0D10), Color(0xFF6B7280), "x1000")
        drawRoundRect(Color(0xFF0D2A33), Offset(w * 0.49f, h * 0.85f), Size(w * 0.085f, h * 0.075f), androidx.compose.ui.geometry.CornerRadius(h * 0.01f))
        text(sim.kmh.toInt().toString(), w * 0.532f, h * 0.905f, h * 0.05f, android.graphics.Color.rgb(140, 240, 255))
        text("km/h", w * 0.532f, h * 0.92f, h * 0.016f, android.graphics.Color.rgb(140, 200, 220))
        // Clip-on bars, grips and the mirrors on the fairing.
        tubeLine(Offset(w * 0.37f, h * 0.9f), Offset(w * 0.2f, h * 0.93f), h * 0.035f, Color(0xFF3A3D44))
        tubeLine(Offset(w * 0.63f, h * 0.9f), Offset(w * 0.8f, h * 0.93f), h * 0.035f, Color(0xFF3A3D44))
        drawCircle(light(Color(0xFFB8BEC6), 1f), h * 0.02f, Offset(w * 0.37f, h * 0.9f))
        drawCircle(light(Color(0xFFB8BEC6), 1f), h * 0.02f, Offset(w * 0.63f, h * 0.9f))
        mirror(sim, Offset(w * 0.24f, h * 0.8f), Offset(w * 0.12f, h * 0.66f), w * 0.11f, h * 0.1f, false, paint, false)
        mirror(sim, Offset(w * 0.76f, h * 0.8f), Offset(w * 0.88f, h * 0.66f), w * 0.11f, h * 0.1f, false, paint, true)
        hand(Offset(w * 0.18f, h * 0.93f), w, h, false, accent, paint)
        hand(Offset(w * 0.82f, h * 0.93f), w, h, true, accent, paint)
    }

    private fun DrawScope.nakedBars(sim: MotoSim, w: Float, h: Float) {
        val paint = Color(sim.spec.bike.paint)
        val accent = Color(sim.spec.bike.accent)
        // The tank below you and the headlight beyond the clocks.
        val tank = Path()
        tank.moveTo(w * 0.33f, h * 1.02f)
        tank.cubicTo(w * 0.37f, h * 0.9f, w * 0.45f, h * 0.875f, w * 0.5f, h * 0.875f)
        tank.cubicTo(w * 0.55f, h * 0.875f, w * 0.63f, h * 0.9f, w * 0.67f, h * 1.02f)
        tank.close()
        drawPath(tank, Brush.radialGradient(listOf(light(paint.lighter(0.35f), 1f), light(paint.darker(0.5f), 1f)), Offset(w * 0.47f, h * 0.9f), w * 0.2f))
        drawCircle(light(Color(0xFF8A9099), 1f), h * 0.03f, Offset(w * 0.5f, h * 0.93f))
        drawOval(light(Color(0xFF15171B), 1f), Offset(w * 0.43f, h * 0.7f), Size(w * 0.14f, h * 0.1f))
        // Round clocks on the yoke.
        val c = Offset(w * 0.5f, h * 0.79f)
        drawCircle(light(Color(0xFF22252B), 1f), h * 0.075f, c)
        drawCircle(Color(0xFF0B1A1E), h * 0.062f, c)
        drawArc(Color(0xFF2DD4BF), 150f, 240f * revs(sim), false, Offset(c.x - h * 0.05f, c.y - h * 0.05f), Size(h * 0.1f, h * 0.1f), style = androidx.compose.ui.graphics.drawscope.Stroke(h * 0.008f))
        text(sim.kmh.toInt().toString(), c.x, c.y + h * 0.015f, h * 0.04f, android.graphics.Color.rgb(200, 255, 245))
        // Tubular bars rising to the grips, mirrors on stalks.
        tubeLine(Offset(w * 0.5f, h * 0.86f), Offset(w * 0.34f, h * 0.85f), h * 0.03f, Color(0xFF2A2D33))
        tubeLine(Offset(w * 0.34f, h * 0.85f), Offset(w * 0.17f, h * 0.81f), h * 0.03f, Color(0xFF2A2D33))
        tubeLine(Offset(w * 0.5f, h * 0.86f), Offset(w * 0.66f, h * 0.85f), h * 0.03f, Color(0xFF2A2D33))
        tubeLine(Offset(w * 0.66f, h * 0.85f), Offset(w * 0.83f, h * 0.81f), h * 0.03f, Color(0xFF2A2D33))
        drawRoundRect(light(Color(0xFF3A3D44), 1f), Offset(w * 0.46f, h * 0.84f), Size(w * 0.08f, h * 0.04f), androidx.compose.ui.geometry.CornerRadius(h * 0.01f))
        mirror(sim, Offset(w * 0.27f, h * 0.83f), Offset(w * 0.2f, h * 0.6f), h * 0.13f, h * 0.11f, true, Color(0xFF22252B), false)
        mirror(sim, Offset(w * 0.73f, h * 0.83f), Offset(w * 0.8f, h * 0.6f), h * 0.13f, h * 0.11f, true, Color(0xFF22252B), true)
        hand(Offset(w * 0.16f, h * 0.81f), w, h, false, accent, paint)
        hand(Offset(w * 0.84f, h * 0.81f), w, h, true, accent, paint)
    }

    private fun DrawScope.cruiserBars(sim: MotoSim, w: Float, h: Float) {
        val paint = Color(sim.spec.bike.paint)
        val accent = Color(sim.spec.bike.accent)
        // A big tank with a chrome dial on top.
        val tank = Path()
        tank.moveTo(w * 0.3f, h * 1.02f)
        tank.cubicTo(w * 0.34f, h * 0.88f, w * 0.44f, h * 0.85f, w * 0.5f, h * 0.85f)
        tank.cubicTo(w * 0.56f, h * 0.85f, w * 0.66f, h * 0.88f, w * 0.7f, h * 1.02f)
        tank.close()
        drawPath(tank, Brush.radialGradient(listOf(light(paint.lighter(0.4f), 1f), light(paint.darker(0.4f), 1f)), Offset(w * 0.46f, h * 0.88f), w * 0.22f))
        dial(Offset(w * 0.5f, h * 0.935f), h * 0.055f, sim.kmh / (sim.spec.topSpeed * 3.6f * 1.1f), Color(0xFFF4EFE3).darker(0.95f), Color(0xFFD7DCE2), "")
        text(sim.kmh.toInt().toString(), w * 0.5f, h * 0.925f, h * 0.026f, android.graphics.Color.rgb(40, 40, 40))
        // The chrome lamp ahead and wide, high bars.
        drawOval(Brush.verticalGradient(listOf(Color(0xFFE5E7EB), Color(0xFF6B7280)), startY = h * 0.72f, endY = h * 0.8f), Offset(w * 0.44f, h * 0.72f), Size(w * 0.12f, h * 0.09f))
        val chrome = Color(0xFFC9CED6)
        tubeLine(Offset(w * 0.5f, h * 0.82f), Offset(w * 0.4f, h * 0.8f), h * 0.03f, chrome, chrome = true)
        tubeLine(Offset(w * 0.4f, h * 0.8f), Offset(w * 0.33f, h * 0.66f), h * 0.03f, chrome, chrome = true)
        tubeLine(Offset(w * 0.33f, h * 0.66f), Offset(w * 0.13f, h * 0.71f), h * 0.03f, chrome, chrome = true)
        tubeLine(Offset(w * 0.5f, h * 0.82f), Offset(w * 0.6f, h * 0.8f), h * 0.03f, chrome, chrome = true)
        tubeLine(Offset(w * 0.6f, h * 0.8f), Offset(w * 0.67f, h * 0.66f), h * 0.03f, chrome, chrome = true)
        tubeLine(Offset(w * 0.67f, h * 0.66f), Offset(w * 0.87f, h * 0.71f), h * 0.03f, chrome, chrome = true)
        mirror(sim, Offset(w * 0.3f, h * 0.67f), Offset(w * 0.24f, h * 0.44f), h * 0.12f, h * 0.12f, true, chrome, false)
        mirror(sim, Offset(w * 0.7f, h * 0.67f), Offset(w * 0.76f, h * 0.44f), h * 0.12f, h * 0.12f, true, chrome, true)
        hand(Offset(w * 0.12f, h * 0.71f), w, h, false, accent, paint)
        hand(Offset(w * 0.88f, h * 0.71f), w, h, true, accent, paint)
    }

    private fun DrawScope.scooterBars(sim: MotoSim, w: Float, h: Float) {
        val paint = Color(sim.spec.bike.paint)
        val accent = Color(0xFF4B5563)
        // The handlebar cover and the leg shield, all in the bike's paint.
        val cover = Path()
        cover.moveTo(w * 0.24f, h * 0.86f)
        cover.cubicTo(w * 0.3f, h * 0.78f, w * 0.42f, h * 0.75f, w * 0.5f, h * 0.75f)
        cover.cubicTo(w * 0.58f, h * 0.75f, w * 0.7f, h * 0.78f, w * 0.76f, h * 0.86f)
        cover.cubicTo(w * 0.7f, h * 0.9f, w * 0.3f, h * 0.9f, w * 0.24f, h * 0.86f)
        cover.close()
        val shield = Path()
        shield.moveTo(w * 0.3f, h * 1.02f)
        shield.cubicTo(w * 0.34f, h * 0.9f, w * 0.44f, h * 0.88f, w * 0.5f, h * 0.88f)
        shield.cubicTo(w * 0.56f, h * 0.88f, w * 0.66f, h * 0.9f, w * 0.7f, h * 1.02f)
        shield.close()
        drawPath(shield, Brush.verticalGradient(listOf(light(paint.darker(0.85f), 1f), light(paint.darker(0.45f), 1f)), startY = h * 0.88f, endY = h))
        drawPath(cover, Brush.verticalGradient(listOf(light(paint.lighter(0.3f), 1f), light(paint.darker(0.7f), 1f)), startY = h * 0.75f, endY = h * 0.9f))
        // An oval dash in the middle.
        drawOval(Color(0xFF1B1E22), Offset(w * 0.44f, h * 0.775f), Size(w * 0.12f, h * 0.085f))
        drawOval(Color(0xFFE8E4D8), Offset(w * 0.45f, h * 0.785f), Size(w * 0.1f, h * 0.065f))
        text(sim.kmh.toInt().toString(), w * 0.5f, h * 0.83f, h * 0.04f, android.graphics.Color.rgb(30, 30, 30))
        mirror(sim, Offset(w * 0.3f, h * 0.8f), Offset(w * 0.27f, h * 0.62f), h * 0.12f, h * 0.09f, false, Color(0xFF2A2D33), false)
        mirror(sim, Offset(w * 0.7f, h * 0.8f), Offset(w * 0.73f, h * 0.62f), h * 0.12f, h * 0.09f, false, Color(0xFF2A2D33), true)
        hand(Offset(w * 0.22f, h * 0.85f), w, h, false, accent, paint)
        hand(Offset(w * 0.78f, h * 0.85f), w, h, true, accent, paint)
    }

    /** A plastic hand guard ahead of the grip at [g]. */
    private fun DrawScope.handGuard(g: Offset, w: Float, h: Float, right: Boolean, paint: Color) {
        val sd = if (right) 1f else -1f
        val guard = Path()
        guard.moveTo(g.x - sd * w * 0.04f, g.y - h * 0.01f)
        guard.cubicTo(g.x - sd * w * 0.03f, g.y - h * 0.12f, g.x + sd * w * 0.06f, g.y - h * 0.15f, g.x + sd * w * 0.09f, g.y - h * 0.08f)
        guard.cubicTo(g.x + sd * w * 0.1f, g.y - h * 0.04f, g.x + sd * w * 0.08f, g.y, g.x + sd * w * 0.06f, g.y + h * 0.01f)
        guard.close()
        drawPath(guard, Brush.verticalGradient(listOf(light(paint.lighter(0.25f), 1f), light(paint.darker(0.6f), 1f)), startY = g.y - h * 0.15f, endY = g.y))
        drawPath(guard, Color.Black.copy(alpha = 0.25f), style = androidx.compose.ui.graphics.drawscope.Stroke(1.5f))
    }

    private fun DrawScope.trailBars(sim: MotoSim, w: Float, h: Float) {
        val paint = Color(sim.spec.bike.paint)
        val accent = Color(sim.spec.bike.accent)
        // A narrow tank between radiator shrouds.
        val shroud = Path()
        shroud.moveTo(w * 0.28f, h * 1.02f)
        shroud.cubicTo(w * 0.3f, h * 0.93f, w * 0.38f, h * 0.88f, w * 0.44f, h * 0.88f)
        shroud.lineTo(w * 0.56f, h * 0.88f)
        shroud.cubicTo(w * 0.62f, h * 0.88f, w * 0.7f, h * 0.93f, w * 0.72f, h * 1.02f)
        shroud.close()
        drawPath(shroud, Brush.verticalGradient(listOf(light(paint.lighter(0.2f), 1f), light(paint.darker(0.55f), 1f)), startY = h * 0.88f, endY = h))
        val tank = Path()
        tank.moveTo(w * 0.4f, h * 1.02f)
        tank.cubicTo(w * 0.42f, h * 0.93f, w * 0.46f, h * 0.9f, w * 0.5f, h * 0.9f)
        tank.cubicTo(w * 0.54f, h * 0.9f, w * 0.58f, h * 0.93f, w * 0.6f, h * 1.02f)
        tank.close()
        drawPath(tank, Brush.radialGradient(listOf(light(Color.White.copy(alpha = 0.9f), 1f), light(Color(0xFFCBD5E1), 1f)), Offset(w * 0.48f, h * 0.93f), w * 0.12f))
        // The back of the number board, and a small LCD on the clamp.
        drawRoundRect(light(Color(0xFF15171B), 1f), Offset(w * 0.44f, h * 0.66f), Size(w * 0.12f, h * 0.13f), androidx.compose.ui.geometry.CornerRadius(h * 0.03f))
        drawRoundRect(light(Color(0xFF2A2D33), 1f), Offset(w * 0.455f, h * 0.775f), Size(w * 0.09f, h * 0.055f), androidx.compose.ui.geometry.CornerRadius(h * 0.01f))
        drawRoundRect(Color(0xFF9DB38A), Offset(w * 0.462f, h * 0.782f), Size(w * 0.076f, h * 0.041f), androidx.compose.ui.geometry.CornerRadius(h * 0.006f))
        text(sim.kmh.toInt().toString(), w * 0.5f, h * 0.817f, h * 0.034f, android.graphics.Color.rgb(25, 35, 20))
        // A wide, flat bar with a padded crossbar, hand guards and small round mirrors.
        val bar = Color(0xFF3A3D44)
        tubeLine(Offset(w * 0.5f, h * 0.85f), Offset(w * 0.32f, h * 0.84f), h * 0.03f, bar)
        tubeLine(Offset(w * 0.32f, h * 0.84f), Offset(w * 0.13f, h * 0.79f), h * 0.03f, bar)
        tubeLine(Offset(w * 0.5f, h * 0.85f), Offset(w * 0.68f, h * 0.84f), h * 0.03f, bar)
        tubeLine(Offset(w * 0.68f, h * 0.84f), Offset(w * 0.87f, h * 0.79f), h * 0.03f, bar)
        drawRoundRect(light(accent, 1f), Offset(w * 0.43f, h * 0.835f), Size(w * 0.14f, h * 0.035f), androidx.compose.ui.geometry.CornerRadius(h * 0.017f))
        mirror(sim, Offset(w * 0.3f, h * 0.83f), Offset(w * 0.26f, h * 0.63f), h * 0.1f, h * 0.08f, true, Color(0xFF22252B), false)
        mirror(sim, Offset(w * 0.7f, h * 0.83f), Offset(w * 0.74f, h * 0.63f), h * 0.1f, h * 0.08f, true, Color(0xFF22252B), true)
        handGuard(Offset(w * 0.14f, h * 0.79f), w, h, false, paint)
        handGuard(Offset(w * 0.86f, h * 0.79f), w, h, true, paint)
        hand(Offset(w * 0.14f, h * 0.79f), w, h, false, accent, paint)
        hand(Offset(w * 0.86f, h * 0.79f), w, h, true, accent, paint)
    }

    private fun DrawScope.cafeBars(sim: MotoSim, w: Float, h: Float) {
        val paint = Color(sim.spec.bike.paint)
        val accent = Color(sim.spec.bike.accent)
        val chrome = Color(0xFFC9CED6)
        // A long tank with a racing stripe and a chrome filler cap.
        val tank = Path()
        tank.moveTo(w * 0.3f, h * 1.02f)
        tank.cubicTo(w * 0.35f, h * 0.9f, w * 0.44f, h * 0.87f, w * 0.5f, h * 0.87f)
        tank.cubicTo(w * 0.56f, h * 0.87f, w * 0.65f, h * 0.9f, w * 0.7f, h * 1.02f)
        tank.close()
        drawPath(tank, Brush.radialGradient(listOf(light(paint.lighter(0.4f), 1f), light(paint.darker(0.45f), 1f)), Offset(w * 0.46f, h * 0.9f), w * 0.22f))
        val stripe = Path()
        stripe.moveTo(w * 0.485f, h * 1.02f)
        stripe.lineTo(w * 0.49f, h * 0.875f)
        stripe.lineTo(w * 0.51f, h * 0.875f)
        stripe.lineTo(w * 0.515f, h * 1.02f)
        stripe.close()
        drawPath(stripe, light(accent, 1f))
        drawCircle(Brush.radialGradient(listOf(Color.White, chrome.darker(0.6f)), Offset(w * 0.495f, h * 0.935f), h * 0.03f), h * 0.026f, Offset(w * 0.5f, h * 0.94f))
        // The round chrome headlight shell beyond twin round clocks.
        drawOval(Brush.verticalGradient(listOf(Color(0xFFE5E7EB), Color(0xFF6B7280)), startY = h * 0.66f, endY = h * 0.76f), Offset(w * 0.435f, h * 0.66f), Size(w * 0.13f, h * 0.1f))
        val face = Color(0xFFF4EFE3)
        dial(Offset(w * 0.455f, h * 0.8f), h * 0.045f, sim.kmh / (sim.spec.topSpeed * 3.6f * 1.1f), face.darker(0.95f), chrome, sim.kmh.toInt().toString())
        dial(Offset(w * 0.545f, h * 0.8f), h * 0.045f, revs(sim), face.darker(0.95f), chrome, "RPM")
        // Low clip-ons off the fork tops, with mirrors on the bar ends.
        val bar = Color(0xFF2A2D33)
        tubeLine(Offset(w * 0.4f, h * 0.87f), Offset(w * 0.19f, h * 0.91f), h * 0.033f, bar)
        tubeLine(Offset(w * 0.6f, h * 0.87f), Offset(w * 0.81f, h * 0.91f), h * 0.033f, bar)
        drawCircle(light(chrome, 1f), h * 0.022f, Offset(w * 0.4f, h * 0.87f))
        drawCircle(light(chrome, 1f), h * 0.022f, Offset(w * 0.6f, h * 0.87f))
        mirror(sim, Offset(w * 0.13f, h * 0.9f), Offset(w * 0.07f, h * 0.75f), h * 0.11f, h * 0.11f, true, chrome, false)
        mirror(sim, Offset(w * 0.87f, h * 0.9f), Offset(w * 0.93f, h * 0.75f), h * 0.11f, h * 0.11f, true, chrome, true)
        hand(Offset(w * 0.19f, h * 0.91f), w, h, false, accent, paint)
        hand(Offset(w * 0.81f, h * 0.91f), w, h, true, accent, paint)
    }

    private fun DrawScope.adventureBars(sim: MotoSim, w: Float, h: Float) {
        val paint = Color(sim.spec.bike.paint)
        val accent = Color(sim.spec.bike.accent)
        // A wide tank below and the nose of the fairing ahead.
        val tank = Path()
        tank.moveTo(w * 0.26f, h * 1.02f)
        tank.cubicTo(w * 0.31f, h * 0.9f, w * 0.43f, h * 0.88f, w * 0.5f, h * 0.88f)
        tank.cubicTo(w * 0.57f, h * 0.88f, w * 0.69f, h * 0.9f, w * 0.74f, h * 1.02f)
        tank.close()
        drawPath(tank, Brush.radialGradient(listOf(light(paint.lighter(0.3f), 1f), light(paint.darker(0.5f), 1f)), Offset(w * 0.46f, h * 0.9f), w * 0.24f))
        val nose = Path()
        nose.moveTo(w * 0.32f, h * 0.84f)
        nose.cubicTo(w * 0.36f, h * 0.74f, w * 0.44f, h * 0.7f, w * 0.5f, h * 0.7f)
        nose.cubicTo(w * 0.56f, h * 0.7f, w * 0.64f, h * 0.74f, w * 0.68f, h * 0.84f)
        nose.close()
        drawPath(nose, Brush.verticalGradient(listOf(light(accent.lighter(0.2f), 1f), light(accent.darker(0.5f), 1f)), startY = h * 0.7f, endY = h * 0.84f))
        // The tall screen.
        val screen = Path()
        screen.moveTo(w * 0.37f, h * 0.73f)
        screen.cubicTo(w * 0.38f, h * 0.55f, w * 0.4f, h * 0.44f, w * 0.42f, h * 0.4f)
        screen.lineTo(w * 0.58f, h * 0.4f)
        screen.cubicTo(w * 0.6f, h * 0.44f, w * 0.62f, h * 0.55f, w * 0.63f, h * 0.73f)
        screen.close()
        drawPath(screen, Brush.verticalGradient(listOf(Color(0x22D9E4EE), Color(0x55303A44)), startY = h * 0.4f, endY = h * 0.73f))
        drawPath(screen, Color.White.copy(alpha = 0.3f), style = androidx.compose.ui.graphics.drawscope.Stroke(2f))
        // A colour screen for a dash.
        drawRoundRect(Color(0xFF050607), Offset(w * 0.42f, h * 0.73f), Size(w * 0.16f, h * 0.1f), androidx.compose.ui.geometry.CornerRadius(h * 0.015f))
        drawRoundRect(Brush.verticalGradient(listOf(Color(0xFF14233A), Color(0xFF0A1220)), startY = h * 0.74f, endY = h * 0.82f), Offset(w * 0.428f, h * 0.738f), Size(w * 0.144f, h * 0.084f), androidx.compose.ui.geometry.CornerRadius(h * 0.01f))
        drawRect(Color(0xFF1E3A5F), Offset(w * 0.44f, h * 0.81f), Size(w * 0.12f, h * 0.006f))
        drawRect(Color(0xFFF59E0B), Offset(w * 0.44f, h * 0.81f), Size(w * 0.12f * revs(sim), h * 0.006f))
        text(sim.kmh.toInt().toString(), w * 0.5f, h * 0.795f, h * 0.045f, android.graphics.Color.rgb(230, 240, 255))
        // A wide bar with hand guards, and big square mirrors.
        val bar = Color(0xFF2A2D33)
        tubeLine(Offset(w * 0.5f, h * 0.88f), Offset(w * 0.33f, h * 0.87f), h * 0.032f, bar)
        tubeLine(Offset(w * 0.33f, h * 0.87f), Offset(w * 0.15f, h * 0.83f), h * 0.032f, bar)
        tubeLine(Offset(w * 0.5f, h * 0.88f), Offset(w * 0.67f, h * 0.87f), h * 0.032f, bar)
        tubeLine(Offset(w * 0.67f, h * 0.87f), Offset(w * 0.85f, h * 0.83f), h * 0.032f, bar)
        mirror(sim, Offset(w * 0.3f, h * 0.86f), Offset(w * 0.2f, h * 0.6f), h * 0.15f, h * 0.1f, false, Color(0xFF22252B), false)
        mirror(sim, Offset(w * 0.7f, h * 0.86f), Offset(w * 0.8f, h * 0.6f), h * 0.15f, h * 0.1f, false, Color(0xFF22252B), true)
        handGuard(Offset(w * 0.15f, h * 0.83f), w, h, false, paint)
        handGuard(Offset(w * 0.85f, h * 0.83f), w, h, true, paint)
        hand(Offset(w * 0.15f, h * 0.83f), w, h, false, accent, paint)
        hand(Offset(w * 0.85f, h * 0.83f), w, h, true, accent, paint)
    }

    private fun DrawScope.touringBars(sim: MotoSim, w: Float, h: Float) {
        val paint = Color(sim.spec.bike.paint)
        val accent = Color(sim.spec.bike.accent)
        // A wide fairing with a tall, clear screen.
        val fair = Path()
        fair.moveTo(w * 0.05f, h * 1.02f)
        fair.cubicTo(w * 0.12f, h * 0.82f, w * 0.3f, h * 0.72f, w * 0.5f, h * 0.7f)
        fair.cubicTo(w * 0.7f, h * 0.72f, w * 0.88f, h * 0.82f, w * 0.95f, h * 1.02f)
        fair.close()
        drawPath(fair, Brush.verticalGradient(listOf(light(paint.lighter(0.25f), 1f), light(paint.darker(0.5f), 1f)), startY = h * 0.7f, endY = h))
        val screen = Path()
        screen.moveTo(w * 0.25f, h * 0.76f)
        screen.cubicTo(w * 0.27f, h * 0.56f, w * 0.3f, h * 0.42f, w * 0.34f, h * 0.36f)
        screen.cubicTo(w * 0.44f, h * 0.33f, w * 0.56f, h * 0.33f, w * 0.66f, h * 0.36f)
        screen.cubicTo(w * 0.7f, h * 0.42f, w * 0.73f, h * 0.56f, w * 0.75f, h * 0.76f)
        screen.cubicTo(w * 0.6f, h * 0.72f, w * 0.4f, h * 0.72f, w * 0.25f, h * 0.76f)
        screen.close()
        drawPath(screen, Brush.verticalGradient(listOf(Color(0x14E6F0FA), Color(0x40303A44)), startY = h * 0.34f, endY = h * 0.76f))
        drawPath(screen, Color.White.copy(alpha = 0.28f), style = androidx.compose.ui.graphics.drawscope.Stroke(2f))
        // The dash: two dials and a screen between them.
        val inner = Path()
        inner.moveTo(w * 0.2f, h * 1.02f)
        inner.cubicTo(w * 0.27f, h * 0.84f, w * 0.4f, h * 0.78f, w * 0.5f, h * 0.775f)
        inner.cubicTo(w * 0.6f, h * 0.78f, w * 0.73f, h * 0.84f, w * 0.8f, h * 1.02f)
        inner.close()
        drawPath(inner, Brush.verticalGradient(listOf(light(Color(0xFF2B2F36), 1f), light(Color(0xFF0E1013), 1f)), startY = h * 0.78f, endY = h))
        dial(Offset(w * 0.41f, h * 0.86f), h * 0.05f, sim.kmh / (sim.spec.topSpeed * 3.6f * 1.1f), Color(0xFF0B0D10), Color(0xFF9CA3AF), "km/h")
        dial(Offset(w * 0.59f, h * 0.86f), h * 0.05f, revs(sim), Color(0xFF0B0D10), Color(0xFF9CA3AF), "x1000")
        drawRoundRect(Color(0xFF0D2A33), Offset(w * 0.465f, h * 0.83f), Size(w * 0.07f, h * 0.06f), androidx.compose.ui.geometry.CornerRadius(h * 0.01f))
        text(sim.kmh.toInt().toString(), w * 0.5f, h * 0.875f, h * 0.04f, android.graphics.Color.rgb(140, 240, 255))
        // Mirrors built into the fairing, and bars swept back towards you.
        mirror(sim, Offset(w * 0.17f, h * 0.84f), Offset(w * 0.13f, h * 0.77f), w * 0.1f, h * 0.08f, false, paint, false)
        mirror(sim, Offset(w * 0.83f, h * 0.84f), Offset(w * 0.87f, h * 0.77f), w * 0.1f, h * 0.08f, false, paint, true)
        val bar = Color(0xFF2A2D33)
        tubeLine(Offset(w * 0.38f, h * 0.95f), Offset(w * 0.2f, h * 0.92f), h * 0.033f, bar)
        tubeLine(Offset(w * 0.62f, h * 0.95f), Offset(w * 0.8f, h * 0.92f), h * 0.033f, bar)
        hand(Offset(w * 0.2f, h * 0.92f), w, h, false, accent, paint)
        hand(Offset(w * 0.8f, h * 0.92f), w, h, true, accent, paint)
    }

    companion object {
        private const val MAX_SAMPLES = 200
        private const val BEHIND = 30f
        private const val TUNNEL_EVERY = 1400f
        private const val TUNNEL_LENGTH = 170f
        private const val BRIDGE_EVERY = 900f

        private const val K_CAR = 1
        private const val K_PLAYER = 2
        private const val K_RAIL = 3
        private const val K_TUNNEL = 4
        private const val K_PORTAL = 5
        private const val K_BRIDGE = 6
        private const val K_GANTRY = 7
        private const val K_PINE = 10
        private const val K_TREE = 11
        private const val K_HOUSE = 12
        private const val K_POLE = 13
        private const val K_SNOWPINE = 14
        private const val K_ROCK = 15
        private const val K_CABIN = 16
        private const val K_TOWER = 17
        private const val K_LAMP = 18
        private const val K_CACTUS = 19
        private const val K_PALM = 20
    }
}
