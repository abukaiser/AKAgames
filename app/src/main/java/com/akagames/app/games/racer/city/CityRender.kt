package com.akagames.app.games.racer.city

import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.lerp
import com.akagames.app.games.racer.city.CityMap.BLOCK
import com.akagames.app.games.racer.city.CityMap.LANE
import com.akagames.app.games.racer.city.CityMap.ROAD_HALF
import com.akagames.app.games.racer.city.CityMap.STOP_LINE
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin
import kotlin.math.sqrt

/** How you see the drive: from behind the car, or from the driver's seat. */
enum class CityView(val label: String) { Chase("CHASE"), Cockpit("COCKPIT") }

/** Colours for one time of day. */
internal class CityPalette(
    val skyTop: Color,
    val skyLow: Color,
    val haze: Color,
    val asphalt: Color,
    val pavement: Color,
    val grass: Color,
    val carPark: Color,
    val marking: Color,
    val light: Float,
    val night: Boolean,
) {
    companion object {
        fun of(t: TimeOfDay) = when (t) {
            TimeOfDay.Day -> CityPalette(
                Color(0xFF4F9BDB), Color(0xFFCFE6F5), Color(0xFFC6D9E6),
                Color(0xFF41454B), Color(0xFFA7ADB5), Color(0xFF5E8C3A), Color(0xFF4C5158), Color(0xFFF2F2EE), 1f, false,
            )
            TimeOfDay.Dusk -> CityPalette(
                Color(0xFF2E3466), Color(0xFFF4A06A), Color(0xFFD99A83),
                Color(0xFF3A3A44), Color(0xFF8E8A91), Color(0xFF4A6A35), Color(0xFF45464F), Color(0xFFE8DDD2), 0.74f, false,
            )
            TimeOfDay.Night -> CityPalette(
                Color(0xFF050914), Color(0xFF1A2342), Color(0xFF121A30),
                Color(0xFF24272E), Color(0xFF4B5058), Color(0xFF243A1E), Color(0xFF2B2F36), Color(0xFFBFC3C8), 0.42f, true,
            )
        }
    }
}

private val BUILDING_PAINT = listOf(
    Color(0xFFB9AE9C), Color(0xFF8E9AA6), Color(0xFFA2614B), Color(0xFF6F8796),
    Color(0xFF5F8F87), Color(0xFFD7CCB2), Color(0xFFB57C5B), Color(0xFF8A8D91),
)

internal val TRAFFIC_PAINT = listOf(
    Color(0xFFDC2626), Color(0xFF2563EB), Color(0xFFF5F5F4), Color(0xFF27272A), Color(0xFF9CA3AF),
    Color(0xFF0D9488), Color(0xFFF59E0B), Color(0xFF7C3AED), Color(0xFF65A30D), Color(0xFF9F1239),
)

private val TRAFFIC_SHAPES = intArrayOf(1, 0, 1, 4, 0, 2, 1, 0)
private val PARKED_SHAPES = intArrayOf(1, 0, 4, 1, 2, 0)

/** Where the sun shines from: the south-east, fairly high. */
private const val SUN_X = 0.424f
private const val SUN_Y = -0.566f
private const val SUN_Z = 0.707f

private val PARKED_PAINT = listOf(Color(0xFF64748B), Color(0xFFB45309), Color(0xFFE2E8F0), Color(0xFF1E3A8A), Color(0xFF7F1D1D), Color(0xFF3F6212))

/** Light from the sun on each kind of face. */
private const val SHADE_ROOF = 1f
private const val SHADE_SOUTH = 0.86f
private const val SHADE_EAST = 0.94f
private const val SHADE_WEST = 0.7f
private const val SHADE_NORTH = 0.62f

private const val NEAR = 0.25f
private const val FAR = 210f
private const val FOG_START = 55f

/**
 * Draws City Missions in 3D with flat shapes: a camera that can face any way, polygons clipped to
 * the near plane and painted far to near. One of these lives as long as the drive screen, so its
 * buffers are reused every frame.
 */
internal class CityRenderer(private val skins: CarSkins? = null) {
    // ---- Camera ----
    private var camX = 0f
    private var camY = 0f
    private var camZ = 0f
    private var fx = 0f
    private var fy = 1f
    private var fz = 0f
    private var rx = 1f
    private var ry = 0f
    private var ux = 0f
    private var uy = 0f
    private var uz = 1f
    private var focal = 1f
    private var cx = 0f
    private var cy = 0f
    private var tanHalf = 1f

    /** The chase camera trails behind and swings round smoothly. */
    private var chaseYaw = Float.NaN
    private var chaseX = 0f
    private var chaseY = 0f
    private var lastNanos = 0L

    private lateinit var pal: CityPalette

    // ---- Buffers ----
    private val path = Path()
    private val wx = FloatArray(16)
    private val wy = FloatArray(16)
    private val wz = FloatArray(16)
    private val vx = FloatArray(24)
    private val vy = FloatArray(24)
    private val vz = FloatArray(24)
    private val ox = FloatArray(24)
    private val oy = FloatArray(24)
    private val oz = FloatArray(24)

    private class Item(var kind: Int = 0, var index: Int = 0, var dist: Float = 0f)
    private val items = ArrayList<Item>()
    private var itemCount = 0
    private val order = ArrayList<Item>()

    fun reset() {
        chaseYaw = Float.NaN
        lastNanos = 0L
    }

    // ---- Camera setup ----

    private fun setCamera(x: Float, y: Float, z: Float, yaw: Float, pitch: Float, w: Float, h: Float, fov: Float, centerY: Float) {
        camX = x; camY = y; camZ = z
        val cp = cos(pitch)
        val sp = sin(pitch)
        fx = sin(yaw) * cp; fy = cos(yaw) * cp; fz = -sp
        rx = cos(yaw); ry = -sin(yaw)
        ux = sin(yaw) * sp; uy = cos(yaw) * sp; uz = cp
        tanHalf = kotlin.math.tan(fov / 2)
        focal = (w / 2) / tanHalf
        cx = w / 2
        cy = h * centerY
    }

    private fun depth(x: Float, y: Float, z: Float) = (x - camX) * fx + (y - camY) * fy + (z - camZ) * fz

    /** True if a sphere at (x, y, z) of radius [r] could be on screen. */
    private fun visible(x: Float, y: Float, z: Float, r: Float): Boolean {
        val dx = x - camX
        val dy = y - camY
        val dz = z - camZ
        val d = dx * fx + dy * fy + dz * fz
        if (d < -r || d - r > FAR) return false
        val lat = abs(dx * rx + dy * ry)
        return lat <= (max(d, 0f) * tanHalf) * 1.15f + r * 1.5f
    }

    /** Builds [path] from the first [n] points of wx/wy/wz, clipped at the near plane. False if nothing is left. */
    private fun build(n: Int): Boolean {
        for (k in 0 until n) {
            val dx = wx[k] - camX
            val dy = wy[k] - camY
            val dz = wz[k] - camZ
            vx[k] = dx * rx + dy * ry
            vy[k] = dx * ux + dy * uy + dz * uz
            vz[k] = dx * fx + dy * fy + dz * fz
        }
        var m = 0
        var allIn = true
        for (k in 0 until n) if (vz[k] < NEAR) { allIn = false; break }
        if (allIn) {
            for (k in 0 until n) { ox[k] = vx[k]; oy[k] = vy[k]; oz[k] = vz[k] }
            m = n
        } else {
            for (k in 0 until n) {
                val j = (k + 1) % n
                val inK = vz[k] >= NEAR
                val inJ = vz[j] >= NEAR
                if (inK) { ox[m] = vx[k]; oy[m] = vy[k]; oz[m] = vz[k]; m++ }
                if (inK != inJ) {
                    val t = (NEAR - vz[k]) / (vz[j] - vz[k])
                    ox[m] = vx[k] + (vx[j] - vx[k]) * t
                    oy[m] = vy[k] + (vy[j] - vy[k]) * t
                    oz[m] = NEAR
                    m++
                }
            }
            if (m < 3) return false
        }
        path.reset()
        for (k in 0 until m) {
            val s = focal / oz[k]
            val px = cx + ox[k] * s
            val py = cy - oy[k] * s
            if (k == 0) path.moveTo(px, py) else path.lineTo(px, py)
        }
        path.close()
        return true
    }

    private fun DrawScope.fill(n: Int, color: Color) {
        if (build(n)) drawPath(path, color)
    }

    private fun quad(x0: Float, y0: Float, z0: Float, x1: Float, y1: Float, z1: Float, x2: Float, y2: Float, z2: Float, x3: Float, y3: Float, z3: Float) {
        wx[0] = x0; wy[0] = y0; wz[0] = z0
        wx[1] = x1; wy[1] = y1; wz[1] = z1
        wx[2] = x2; wy[2] = y2; wz[2] = z2
        wx[3] = x3; wy[3] = y3; wz[3] = z3
    }

    /** A flat rectangle on the ground, axis-aligned. */
    private fun DrawScope.groundRect(x0: Float, y0: Float, x1: Float, y1: Float, color: Color, z: Float = 0f) {
        val mx = (x0 + x1) / 2
        val my = (y0 + y1) / 2
        if (!visible(mx, my, z, hypot(x1 - x0, y1 - y0) / 2)) return
        quad(x0, y0, z, x1, y0, z, x1, y1, z, x0, y1, z)
        // Haze by the nearest edge, so a big area isn't fogged as if it were all far away.
        fill(4, hazed(color, hypot(camX.coerceIn(x0, x1) - camX, camY.coerceIn(y0, y1) - camY)))
    }

    /** A rotated rectangle on the ground: centre, heading, half length and half width. */
    private fun DrawScope.groundBox(x: Float, y: Float, h: Float, hl: Float, hw: Float, color: Color, z: Float = 0.02f) {
        if (!visible(x, y, z, hl + hw)) return
        val f1 = sin(h); val f2 = cos(h)
        val r1 = cos(h); val r2 = -sin(h)
        quad(
            x - f1 * hl - r1 * hw, y - f2 * hl - r2 * hw, z,
            x - f1 * hl + r1 * hw, y - f2 * hl + r2 * hw, z,
            x + f1 * hl + r1 * hw, y + f2 * hl + r2 * hw, z,
            x + f1 * hl - r1 * hw, y + f2 * hl - r2 * hw, z,
        )
        fill(4, color)
    }

    private fun fogAt(d: Float): Float {
        val t = ((d - FOG_START) / (FAR - FOG_START)).coerceIn(0f, 1f)
        return t * (2f - t) * 0.95f
    }

    private fun hazed(c: Color, d: Float) = if (d <= FOG_START) c else lerp(c, pal.haze.copy(alpha = c.alpha), fogAt(d))

    private fun shaded(c: Color, k: Float, d: Float): Color {
        val l = k * pal.light
        return hazed(Color(c.red * l, c.green * l, c.blue * l, c.alpha), d)
    }

    // ---- The frame ----

    fun DrawScope.render(sim: CitySim, view: CityView, time: TimeOfDay, nowNanos: Long) {
        pal = CityPalette.of(time)
        prepareMeshes()
        val w = size.width
        val h = size.height
        val dt = if (lastNanos == 0L) 0f else ((nowNanos - lastNanos) / 1e9f).coerceIn(0f, 0.1f)
        lastNanos = nowNanos
        wheelSpin = (wheelSpin + sim.speed * dt / 0.35f) % (2 * PI_F)

        // A knock shakes the camera for a moment.
        val sinceHit = sim.elapsed - sim.lastHitAt
        val shake = if (sinceHit in 0f..0.35f) (0.35f - sinceHit) * min(sim.lastImpact, 12f) * 0.02f else 0f
        val sx = shake * sin(nowNanos / 1.7e7f)
        val sy = shake * cos(nowNanos / 2.3e7f)

        when (view) {
            CityView.Chase -> {
                val target = sim.heading + if (sim.speed < -0.5f) 0f else 0f
                if (chaseYaw.isNaN()) {
                    chaseYaw = target; chaseX = sim.x; chaseY = sim.y
                } else {
                    val k = 1f - exp(-dt * 3.2f)
                    chaseYaw = CitySim.wrap(chaseYaw + CitySim.wrap(target - chaseYaw) * k)
                    chaseX = sim.x; chaseY = sim.y
                }
                val back = 8.6f + min(abs(sim.speed), 30f) * 0.06f
                val px = chaseX - sin(chaseYaw) * back
                val py = chaseY - cos(chaseYaw) * back
                // Don't let the camera sink into a building: pull it in towards the car.
                var bx = px
                var by = py
                var tries = 0
                while (CityMap.solidAt(bx, by) && tries < 6) {
                    bx = (bx + chaseX) / 2 + 0f; by = (by + chaseY) / 2; tries++
                }
                setCamera(bx + sx, by + sy, 4.1f, chaseYaw, 0.27f, w, h, 1.15f, 0.42f)
            }
            CityView.Cockpit -> {
                chaseYaw = Float.NaN
                val side = -0.35f
                val px = sim.x + sin(sim.heading) * 0.1f + cos(sim.heading) * side
                val py = sim.y + cos(sim.heading) * 0.1f - sin(sim.heading) * side
                setCamera(px + sx * 0.4f, py + sy * 0.4f, eyeHeight(sim.spec.car), sim.heading, 0.05f, w, h, 1.2f, 0.4f)
            }
        }

        drawSky(w, h)
        drawGround()
        drawMarkings()
        drawTargetOnGround(sim)
        drawObjects(sim, view, nowNanos, showcase = false)
        if (view == CityView.Cockpit) drawCockpit(sim, w, h)
    }

    /** The menu's backdrop: the town from above, the camera slowly circling it. */
    fun DrawScope.renderShowcase(sim: CitySim, angle: Float, nowNanos: Long) {
        pal = CityPalette.of(TimeOfDay.Dusk)
        prepareMeshes()
        val mx = CityMap.width / 2
        val my = CityMap.height / 2
        val r = 118f
        val yaw = angle + PI_F
        setCamera(mx + sin(angle) * r, my + cos(angle) * r, 62f, yaw, 0.42f, size.width, size.height, 1.05f, 0.4f)
        drawSky(size.width, size.height)
        drawGround()
        drawMarkings()
        drawObjects(sim, CityView.Chase, nowNanos, showcase = true)
    }

    /** One car on a turntable, for the garage. */
    fun DrawScope.renderCarPreview(car: CityCar, angle: Float, stand: Boolean = true) {
        pal = CityPalette.of(TimeOfDay.Day)
        prepareMeshes()
        // Tall cars stand a little further back.
        val tall = when (car.body) { 5 -> 0.7f; 2 -> 0.4f; else -> 0f }
        if (!stand) {
            // Just the car, filling a small icon.
            val d = 7.6f + tall * 2.4f
            setCamera(-sin(angle) * d, -cos(angle) * d, 2.4f + tall, angle, 0.26f, size.width, size.height, 0.95f, 0.5f)
            drawPlayerCar(car, 0f, 0f, 0f, 6f, Lights.Normal, 0f, 0f, 0f)
            return
        }
        val d = 7.4f + tall * 2.4f
        setCamera(-sin(angle) * d, -cos(angle) * d, 2.6f + tall, angle, 0.26f, size.width, size.height, 0.95f, 0.27f)
        drawRect(Brush.verticalGradient(listOf(Color(0xFF2A3140), Color(0xFF0F131A))))
        val n = 36
        val rr = 3.6f
        for (k in 0 until n) {
            val a0 = k * 2 * PI_F / n
            val a1 = (k + 1) * 2 * PI_F / n
            wx[0] = 0f; wy[0] = 0f; wz[0] = 0f
            wx[1] = sin(a0) * rr; wy[1] = cos(a0) * rr; wz[1] = 0f
            wx[2] = sin(a1) * rr; wy[2] = cos(a1) * rr; wz[2] = 0f
            fill(3, if (k % 2 == 0) Color(0xFF3A4252) else Color(0xFF353C4A))
        }
        drawPlayerCar(car, 0f, 0f, 0f, 6f, Lights.Normal, 0f, 0f, 0f)
    }

    /** For tests: one town car on the turntable. */
    internal fun DrawScope.renderTownCarPreview(shape: Int, paint: Color, angle: Float, time: TimeOfDay = TimeOfDay.Day) {
        pal = CityPalette.of(time)
        prepareMeshes()
        val d = 7.4f
        setCamera(-sin(angle) * d, -cos(angle) * d, 2.6f, angle, 0.26f, size.width, size.height, 0.95f, 0.27f)
        drawRect(Brush.verticalGradient(listOf(pal.skyLow, pal.asphalt)))
        val length = if (shape == 5) 5.4f else 4.5f
        drawCar(0f, 0f, 0f, length, if (shape == 5) 2f else 1.85f, paint, 6f, shape, Lights.Brake)
    }

    private fun DrawScope.drawSky(w: Float, h: Float) {
        // Where flat ground meets the sky, for this pitch.
        val horizon = cy - focal * (-fz) / sqrt(1f - fz * fz)
        drawRect(Brush.verticalGradient(0f to pal.skyTop, 1f to pal.skyLow, startY = horizon - h * 0.6f, endY = horizon), size = Size(w, max(0f, horizon + 2f)))
        if (pal.night) {
            // A few stars.
            for (k in 0 until 40) {
                val a = (k * 0.618034f) % 1f
                val b = (k * 0.381966f * 7f) % 1f
                val x = ((a * w * 3f - (atanYaw() / (2 * PI_F)) * w * 3f) % w + w) % w
                val y = horizon - 10f - b * h * 0.45f
                if (y > 0) drawCircle(Color.White.copy(alpha = 0.35f + 0.4f * ((k * 7) % 5) / 5f), radius = 1.2f + (k % 3) * 0.5f, center = Offset(x, y))
            }
        }
        // Distant haze band.
        drawRect(Brush.verticalGradient(0f to pal.haze.copy(alpha = 0f), 1f to pal.haze, startY = horizon - h * 0.08f, endY = horizon + 1f), topLeft = Offset(0f, horizon - h * 0.08f), size = Size(w, h * 0.08f + 2f))
        drawRect(hazed(pal.asphalt, FAR * 0.8f), topLeft = Offset(0f, horizon), size = Size(w, h - horizon + 1f))
    }

    private fun atanYaw() = kotlin.math.atan2(fx, fy)

    private fun DrawScope.drawGround() {
        // The streets are the bare ground; the blocks sit on it.
        groundRect(-ROAD_HALF - 40f, -ROAD_HALF - 40f, CityMap.width + ROAD_HALF + 40f, CityMap.height + ROAD_HALF + 40f, pal.asphalt)
        // The outer pavement.
        val o = ROAD_HALF
        val p = CityMap.PAVEMENT + 1f
        groundRect(-o - p, -o - p, CityMap.width + o + p, -o, pal.pavement, 0.01f)
        groundRect(-o - p, CityMap.height + o, CityMap.width + o + p, CityMap.height + o + p, pal.pavement, 0.01f)
        groundRect(-o - p, -o, -o, CityMap.height + o, pal.pavement, 0.01f)
        groundRect(CityMap.width + o, -o, CityMap.width + o + p, CityMap.height + o, pal.pavement, 0.01f)
        for (b in CityMap.blocks) {
            val color = when (b.kind) {
                CityMap.BlockKind.Buildings -> pal.pavement
                CityMap.BlockKind.Park -> pal.grass
                CityMap.BlockKind.CarPark -> pal.carPark
            }
            groundRect(b.x0, b.y0, b.x1, b.y1, color, 0.01f)
            // A kerb line round each block.
            if (b.kind != CityMap.BlockKind.Buildings) {
                val k = 0.45f
                val c = pal.pavement
                groundRect(b.x0, b.y0, b.x1, b.y0 + k, c, 0.015f)
                groundRect(b.x0, b.y1 - k, b.x1, b.y1, c, 0.015f)
                groundRect(b.x0, b.y0, b.x0 + k, b.y1, c, 0.015f)
                groundRect(b.x1 - k, b.y0, b.x1, b.y1, c, 0.015f)
            }
            if (b.kind == CityMap.BlockKind.Park) {
                // A path across the park.
                groundRect(b.cx - 1.2f, b.y0, b.cx + 1.2f, b.y1, Color(0xFFB8A98A).copy(alpha = 0.8f * pal.light + 0.2f), 0.02f)
            }
        }
    }

    private fun DrawScope.drawMarkings() {
        val white = pal.marking
        val dashFar = 85f
        // Along each street between two crossings.
        for (i in 0 until CityMap.COLS) for (j in 0 until CityMap.ROWS) {
            val x = i * BLOCK
            val y = j * BLOCK
            // Northward segment from (i, j).
            if (j < CityMap.ROWS - 1) streetMarks(x, y, true, white, dashFar)
            if (i < CityMap.COLS - 1) streetMarks(x, y, false, white, dashFar)
            crossingMarks(i, j, white)
        }
        // Bays in the car parks.
        for (b in CityMap.bays) {
            if (!visible(b.x, b.y, 0f, 4f) || hypot(b.x - camX, b.y - camY) > 110f) continue
            val hw = b.width / 2
            val hl = b.length / 2
            val c = hazed(Color(0xFFE5E7EB), hypot(b.x - camX, b.y - camY))
            groundRect(b.x - hw - 0.08f, b.y - hl, b.x - hw + 0.08f, b.y + hl, c, 0.03f)
            groundRect(b.x + hw - 0.08f, b.y - hl, b.x + hw + 0.08f, b.y + hl, c, 0.03f)
        }
    }

    private fun DrawScope.streetMarks(x: Float, y: Float, northward: Boolean, white: Color, far: Float) {
        val a = STOP_LINE + 0.6f
        val b = BLOCK - STOP_LINE - 0.6f
        val mx = if (northward) x else x + BLOCK / 2
        val my = if (northward) y + BLOCK / 2 else y
        val d = hypot(mx - camX, my - camY)
        if (!visible(mx, my, 0f, BLOCK / 2)) return
        val line = 0.13f
        val edge = LANE
        if (northward) {
            groundRect(x - edge - line, y + a, x - edge + line, y + b, white, 0.03f)
            groundRect(x + edge - line, y + a, x + edge + line, y + b, white, 0.03f)
        } else {
            groundRect(x + a, y - edge - line, x + b, y - edge + line, white, 0.03f)
            groundRect(x + a, y + edge - line, x + b, y + edge + line, white, 0.03f)
        }
        // The centre line: dashes up close, one faint line further off.
        val yellow = Color(0xFFF2C744)
        if (d > far) {
            if (northward) groundRect(x - line, y + a, x + line, y + b, yellow.copy(alpha = 0.7f), 0.03f)
            else groundRect(x + a, y - line, x + b, y + line, yellow.copy(alpha = 0.7f), 0.03f)
            return
        }
        var s = a
        while (s < b) {
            val e = min(s + 3f, b)
            if (northward) groundRect(x - line, y + s, x + line, y + e, yellow, 0.03f)
            else groundRect(x + s, y - line, x + e, y + line, yellow, 0.03f)
            s += 6f
        }
    }

    private fun DrawScope.crossingMarks(i: Int, j: Int, white: Color) {
        val x = i * BLOCK
        val y = j * BLOCK
        val d = hypot(x - camX, y - camY)
        if (d > 120f || !visible(x, y, 0f, 14f)) return
        for (dir in Dir.entries) {
            val ni = i - dir.dx
            val nj = j - dir.dy
            if (ni !in 0 until CityMap.COLS || nj !in 0 until CityMap.ROWS) continue
            // Stop line across the lane that arrives going [dir].
            val r = dir.right()
            val sx = x - dir.dx * STOP_LINE
            val sy = y - dir.dy * STOP_LINE
            val lx0 = sx
            val ly0 = sy
            val lx1 = sx + r.dx * LANE
            val ly1 = sy + r.dy * LANE
            groundRect(min(lx0, lx1) - abs(dir.dx) * 0.25f, min(ly0, ly1) - abs(dir.dy) * 0.25f, max(lx0, lx1) + abs(dir.dx) * 0.25f, max(ly0, ly1) + abs(dir.dy) * 0.25f, white, 0.035f)
            // Zebra crossing between the stop line and the crossing.
            if (d < 75f) {
                val c0 = ROAD_HALF + 0.3f
                val c1 = STOP_LINE - 0.5f
                var t = -ROAD_HALF + 0.4f
                while (t < ROAD_HALF - 0.3f) {
                    val ax = x - dir.dx * c0 + r.dx * t
                    val ay = y - dir.dy * c0 + r.dy * t
                    val bx = x - dir.dx * c1 + r.dx * (t + 0.55f)
                    val by = y - dir.dy * c1 + r.dy * (t + 0.55f)
                    groundRect(min(ax, bx), min(ay, by), max(ax, bx), max(ay, by), white.copy(alpha = 0.92f), 0.035f)
                    t += 1.1f
                }
            }
        }
    }

    private fun DrawScope.drawTargetOnGround(sim: CitySim) {
        val m = sim.mission
        val pulse = 0.55f + 0.25f * sin(sim.clock * 4f)
        m.bay?.let { bay ->
            val ok = sim.parkedWell()
            val c = if (ok) Color(0xFF22C55E) else Color(0xFFFACC15)
            val hw = bay.width / 2
            val hl = bay.length / 2
            groundRect(bay.x - hw, bay.y - hl, bay.x + hw, bay.y + hl, c.copy(alpha = 0.35f + pulse * 0.25f), 0.04f)
            val t = 0.16f
            groundRect(bay.x - hw, bay.y - hl, bay.x + hw, bay.y - hl + t, c, 0.045f)
            groundRect(bay.x - hw, bay.y + hl - t, bay.x + hw, bay.y + hl, c, 0.045f)
            groundRect(bay.x - hw, bay.y - hl, bay.x - hw + t, bay.y + hl, c, 0.045f)
            groundRect(bay.x + hw - t, bay.y - hl, bay.x + hw, bay.y + hl, c, 0.045f)
        }
        val spot = sim.currentSpot ?: return
        if (!spot.stop) return
        if (!visible(spot.x, spot.y, 0f, spot.radius)) return
        // A glowing ring.
        val n = 28
        val c = Color(0xFF22C55E)
        for (k in 0 until n) {
            val a0 = k * 2 * PI_F / n
            val a1 = (k + 1) * 2 * PI_F / n
            val r0 = spot.radius - 0.35f
            val r1 = spot.radius
            quad(
                spot.x + sin(a0) * r0, spot.y + cos(a0) * r0, 0.05f,
                spot.x + sin(a0) * r1, spot.y + cos(a0) * r1, 0.05f,
                spot.x + sin(a1) * r1, spot.y + cos(a1) * r1, 0.05f,
                spot.x + sin(a1) * r0, spot.y + cos(a1) * r0, 0.05f,
            )
            fill(4, c)
        }
        for (k in 0 until n) {
            val a0 = k * 2 * PI_F / n
            val a1 = (k + 1) * 2 * PI_F / n
            val r = spot.radius - 0.35f
            wx[0] = spot.x; wy[0] = spot.y; wz[0] = 0.04f
            wx[1] = spot.x + sin(a0) * r; wy[1] = spot.y + cos(a0) * r; wz[1] = 0.04f
            wx[2] = spot.x + sin(a1) * r; wy[2] = spot.y + cos(a1) * r; wz[2] = 0.04f
            fill(3, c.copy(alpha = 0.18f + pulse * 0.15f))
        }
    }

    // ---- Things that stand up ----

    private fun item(kind: Int, index: Int, dist: Float) {
        if (itemCount == items.size) items.add(Item())
        val it = items[itemCount++]
        it.kind = kind; it.index = index; it.dist = dist
    }

    private fun DrawScope.drawObjects(sim: CitySim, view: CityView, now: Long, showcase: Boolean) {
        itemCount = 0
        CityMap.buildings.forEachIndexed { k, b ->
            val mx = (b.x0 + b.x1) / 2
            val my = (b.y0 + b.y1) / 2
            val r = hypot(b.x1 - b.x0, b.y1 - b.y0) / 2 + b.height / 2
            if (!visible(mx, my, b.height / 2, r)) return@forEachIndexed
            // Nearest point of the footprint, so a long building sorts by its near end.
            val nx = camX.coerceIn(b.x0, b.x1)
            val ny = camY.coerceIn(b.y0, b.y1)
            item(0, k, hypot(nx - camX, ny - camY))
        }
        CityMap.trees.forEachIndexed { k, (x, y) ->
            if (visible(x, y, 3f, 4f)) item(1, k, hypot(x - camX, y - camY))
        }
        sim.parked.forEachIndexed { k, p ->
            if (visible(p.x, p.y, 0.8f, 3f) && hypot(p.x - camX, p.y - camY) < 150f) item(2, k, hypot(p.x - camX, p.y - camY))
        }
        sim.traffic.forEachIndexed { k, t ->
            if (visible(t.x, t.y, 1f, t.length)) item(3, k, hypot(t.x - camX, t.y - camY))
        }
        if (view == CityView.Chase && !showcase) item(4, 0, hypot(sim.x - camX, sim.y - camY))
        // Traffic lights: one on the near right corner of each approach.
        for (i in 0 until CityMap.COLS) for (j in 0 until CityMap.ROWS) {
            val x = i * BLOCK
            val y = j * BLOCK
            if (hypot(x - camX, y - camY) > 150f || !visible(x, y, 3f, 14f)) continue
            for (d in Dir.entries) {
                if (i - d.dx !in 0 until CityMap.COLS || j - d.dy !in 0 until CityMap.ROWS) continue
                val px = x - d.dx * (ROAD_HALF + 1.4f) + d.right().dx * (ROAD_HALF + 0.8f)
                val py = y - d.dy * (ROAD_HALF + 1.4f) + d.right().dy * (ROAD_HALF + 0.8f)
                item(5, (i * CityMap.ROWS + j) * 4 + d.ordinal, hypot(px - camX, py - camY))
            }
        }
        // The beacon over the target, and the next gate.
        val spot = sim.currentSpot
        val tx = sim.target.first
        val ty = sim.target.second
        if (!sim.isOver && !showcase) item(6, 0, hypot(tx - camX, ty - camY) + 0.5f)
        if (spot != null && !spot.stop && !showcase) item(7, 0, hypot(spot.x - camX, spot.y - camY))

        order.clear()
        for (k in 0 until itemCount) order.add(items[k])
        order.sortByDescending { it.dist }
        for (it in order) {
            when (it.kind) {
                0 -> drawBuilding(CityMap.buildings[it.index], it.dist)
                1 -> drawTree(CityMap.trees[it.index], it.dist)
                2 -> sim.parked[it.index].let { p ->
                    drawCar(p.x, p.y, p.heading, 4.3f, 1.8f, PARKED_PAINT[it.index % PARKED_PAINT.size], it.dist, shape = PARKED_SHAPES[it.index % PARKED_SHAPES.size], lights = Lights.Off)
                }
                3 -> sim.traffic[it.index].let { t -> drawTraffic(t, it.dist, now) }
                4 -> drawPlayer(sim, it.dist)
                5 -> drawTrafficLight(it.index, sim.clock, it.dist)
                6 -> drawBeacon(tx, ty, it.dist, sim.clock)
                7 -> spot?.let { s -> drawGate(s, it.dist) }
            }
        }
    }

    private fun DrawScope.drawBuilding(b: CityMap.Building, dist: Float) {
        val base = BUILDING_PAINT[b.color % BUILDING_PAINT.size]
        val h = b.height
        val near = dist < 95f
        // Walls facing the camera.
        if (camY < b.y0) wall(b.x0, b.y0, b.x1, b.y0, h, base, SHADE_SOUTH, dist, near, b.seed)
        if (camY > b.y1) wall(b.x1, b.y1, b.x0, b.y1, h, base, SHADE_NORTH, dist, near, b.seed + 1)
        if (camX < b.x0) wall(b.x0, b.y1, b.x0, b.y0, h, base, SHADE_WEST, dist, near, b.seed + 2)
        if (camX > b.x1) wall(b.x1, b.y0, b.x1, b.y1, h, base, SHADE_EAST, dist, near, b.seed + 3)
        if (camZ > h) {
            quad(b.x0, b.y0, h, b.x1, b.y0, h, b.x1, b.y1, h, b.x0, b.y1, h)
            fill(4, shaded(base.darker(0.82f), SHADE_ROOF, dist))
        }
        // A parapet line on top, so the roof edge reads at a glance.
        if (near && camY < b.y0) {
            quad(b.x0, b.y0 - 0.02f, h - 0.6f, b.x1, b.y0 - 0.02f, h - 0.6f, b.x1, b.y0 - 0.02f, h, b.x0, b.y0 - 0.02f, h)
            fill(4, shaded(base.darker(0.75f), SHADE_SOUTH, dist))
        }
    }

    private fun DrawScope.wall(x0: Float, y0: Float, x1: Float, y1: Float, h: Float, base: Color, shade: Float, dist: Float, windows: Boolean, seed: Int) {
        quad(x0, y0, 0f, x1, y1, 0f, x1, y1, h, x0, y0, h)
        fill(4, shaded(base, shade, dist))
        if (!windows) return
        val len = hypot(x1 - x0, y1 - y0)
        if (len < 4f) return
        val ex = (x1 - x0) / len
        val ey = (y1 - y0) / len
        // Push the glass a hair off the wall, towards the camera.
        val nx = -ey * 0.03f
        val ny = ex * 0.03f
        val floors = ((h - 2f) / 3.3f).toInt()
        val glass = if (pal.night) Color(0xFF1B2333) else Color(0xFF2E4458).copy(alpha = 0.85f)
        val lit = Color(0xFFFFD98A)
        val segs = if (dist < 60f) max(1, min(4, (len / 5f).toInt())) else 1
        val inset = 1.1f
        val seg = (len - inset * 2) / segs
        // The ground floor: a shop front.
        if (h > 6f) {
            val a = inset
            val bEnd = len - inset
            quad(x0 + ex * a + nx, y0 + ey * a + ny, 0.4f, x0 + ex * bEnd + nx, y0 + ey * bEnd + ny, 0.4f, x0 + ex * bEnd + nx, y0 + ey * bEnd + ny, 2.6f, x0 + ex * a + nx, y0 + ey * a + ny, 2.6f)
            fill(4, if (pal.night) hazed(Color(0xFFE8B66A).copy(alpha = 0.9f), dist) else shaded(Color(0xFF3B4B5A), shade, dist))
        }
        for (f in 1 until floors) {
            val z0 = 1.1f + f * 3.3f
            val z1 = z0 + 1.5f
            if (z1 > h - 0.8f) break
            for (s in 0 until segs) {
                val a = inset + s * seg + 0.35f
                val e = inset + (s + 1) * seg - 0.35f
                val on = pal.night && ((seed * 31 + f * 7 + s * 13) and 7) < 4
                quad(x0 + ex * a + nx, y0 + ey * a + ny, z0, x0 + ex * e + nx, y0 + ey * e + ny, z0, x0 + ex * e + nx, y0 + ey * e + ny, z1, x0 + ex * a + nx, y0 + ey * a + ny, z1)
                fill(4, if (on) hazed(lit, dist) else shaded(glass, shade + 0.1f, dist))
            }
        }
    }

    private fun DrawScope.drawTree(p: Pair<Float, Float>, dist: Float) {
        val (x, y) = p
        val base = project(x, y, 0f) ?: return
        val top = project(x, y, 4.2f) ?: return
        val s = focal / max(depth(x, y, 2f), NEAR)
        drawLine(hazed(Color(0xFF6B4A2E).copy(alpha = 1f), dist).copyLight(pal.light), base, top, strokeWidth = 0.35f * s)
        val leaf = Color(0xFF3F7A35)
        drawCircle(shaded(leaf.darker(0.8f), 1f, dist), radius = 2.4f * s, center = top + Offset(0f, 0.4f * s))
        drawCircle(shaded(leaf, 1f, dist), radius = 1.9f * s, center = top + Offset(-0.5f * s, -0.4f * s))
    }

    private fun project(x: Float, y: Float, z: Float): Offset? {
        val dx = x - camX
        val dy = y - camY
        val dz = z - camZ
        val d = dx * fx + dy * fy + dz * fz
        if (d < NEAR) return null
        val s = focal / d
        return Offset(cx + (dx * rx + dy * ry) * s, cy - (dx * ux + dy * uy + dz * uz) * s)
    }

    private fun DrawScope.drawTrafficLight(index: Int, clock: Float, dist: Float) {
        val d = Dir.entries[index % 4]
        val ij = index / 4
        val i = ij / CityMap.ROWS
        val j = ij % CityMap.ROWS
        val x = i * BLOCK
        val y = j * BLOCK
        val r = d.right()
        val px = x - d.dx * (ROAD_HALF + 1.4f) + r.dx * (ROAD_HALF + 0.8f)
        val py = y - d.dy * (ROAD_HALF + 1.4f) + r.dy * (ROAD_HALF + 0.8f)
        // The arm reaches out over the lane.
        val hx = x - d.dx * (ROAD_HALF + 1.4f) + r.dx * 1.9f
        val hy = y - d.dy * (ROAD_HALF + 1.4f) + r.dy * 1.9f
        val foot = project(px, py, 0f) ?: return
        val top = project(px, py, 5.6f) ?: return
        val head = project(hx, hy, 5.3f) ?: return
        val s = focal / max(depth(hx, hy, 5.3f), NEAR)
        val pole = hazed(Color(0xFF30343A), dist)
        drawLine(pole, foot, top, strokeWidth = max(1f, 0.18f * s), cap = StrokeCap.Round)
        drawLine(pole, top, head + Offset(0f, -0.3f * s), strokeWidth = max(1f, 0.12f * s))
        // Facing the drivers who arrive going [d]: lit only from the front.
        val facing = (camX - hx) * -d.dx + (camY - hy) * -d.dy > 0f
        val bw = 0.42f * s
        val bh = 1.15f * s
        drawRoundRect(hazed(Color(0xFF15171A), dist), topLeft = head - Offset(bw / 2, bh / 2), size = Size(bw, bh), cornerRadius = CornerRadius(bw * 0.25f))
        if (!facing || s < 0.6f) return
        val light = CityMap.light(i, j, d.northSouth, clock)
        val colors = listOf(
            if (light == CityMap.Light.Red) Color(0xFFFF3B30) else Color(0xFF3A1210),
            if (light == CityMap.Light.Amber) Color(0xFFFFB020) else Color(0xFF3A2A08),
            if (light == CityMap.Light.Green) Color(0xFF34D058) else Color(0xFF0D2A14),
        )
        for (k in 0 until 3) {
            val c = head + Offset(0f, (k - 1) * bh * 0.31f)
            val on = k == light.ordinal.let { when (light) { CityMap.Light.Red -> 0; CityMap.Light.Amber -> 1; CityMap.Light.Green -> 2 } }
            if (on && (pal.night || pal.light < 0.9f)) drawCircle(colors[k].copy(alpha = 0.28f), radius = bw * 1.3f, center = c)
            drawCircle(colors[k], radius = bw * 0.33f, center = c)
        }
    }

    private fun DrawScope.drawBeacon(x: Float, y: Float, dist: Float, clock: Float) {
        val foot = project(x, y, 0f) ?: return
        val top = project(x, y, 38f) ?: return
        val s = focal / max(depth(x, y, 0f), NEAR)
        val wPx = max(3f, 1.4f * s)
        val a = 0.32f + 0.12f * sin(clock * 3f)
        drawLine(
            Brush.verticalGradient(0f to Color(0xFF22C55E).copy(alpha = 0f), 1f to Color(0xFF4ADE80).copy(alpha = a), startY = top.y, endY = foot.y),
            foot, top, strokeWidth = wPx,
        )
    }

    private fun DrawScope.drawGate(spot: Spot, dist: Float) {
        // Posts on each side of the street with a banner across.
        val i = Math.round(spot.x / BLOCK)
        val ns = abs(spot.x - i * BLOCK) <= ROAD_HALF
        val ax = if (ns) spot.x - ROAD_HALF else spot.x
        val ay = if (ns) spot.y else spot.y - ROAD_HALF
        val bx = if (ns) spot.x + ROAD_HALF else spot.x
        val by = if (ns) spot.y else spot.y + ROAD_HALF
        val c = hazed(Color(0xFFF97316), dist)
        val a0 = project(ax, ay, 0f) ?: return
        val a1 = project(ax, ay, 5f) ?: return
        val b0 = project(bx, by, 0f) ?: return
        val b1 = project(bx, by, 5f) ?: return
        val s = focal / max(depth(spot.x, spot.y, 2.5f), NEAR)
        drawLine(c, a0, a1, strokeWidth = max(2f, 0.3f * s))
        drawLine(c, b0, b1, strokeWidth = max(2f, 0.3f * s))
        quad(ax, ay, 4.2f, bx, by, 4.2f, bx, by, 5.2f, ax, ay, 5.2f)
        fill(4, c)
        // Checks on the banner.
        val n = 8
        for (k in 0 until n step 2) {
            val t0 = k / n.toFloat()
            val t1 = (k + 1) / n.toFloat()
            quad(ax + (bx - ax) * t0, ay + (by - ay) * t0, 4.2f, ax + (bx - ax) * t1, ay + (by - ay) * t1, 4.2f, ax + (bx - ax) * t1, ay + (by - ay) * t1, 4.7f, ax + (bx - ax) * t0, ay + (by - ay) * t0, 4.7f)
            fill(4, hazed(Color.White, dist))
            quad(ax + (bx - ax) * (t0 + 1f / n), ay + (by - ay) * (t0 + 1f / n), 4.7f, ax + (bx - ax) * (t1 + 1f / n), ay + (by - ay) * (t1 + 1f / n), 4.7f, ax + (bx - ax) * (t1 + 1f / n), ay + (by - ay) * (t1 + 1f / n), 5.2f, ax + (bx - ax) * (t0 + 1f / n), ay + (by - ay) * (t0 + 1f / n), 5.2f)
            fill(4, hazed(Color.White, dist))
        }
    }

    // ---- Cars ----

    enum class Lights { Off, Normal, Brake, Reverse }

    private fun DrawScope.drawTraffic(t: TrafficCar, dist: Float, now: Long) {
        val paint = TRAFFIC_PAINT[t.color % TRAFFIC_PAINT.size]
        val lights = if (t.braking || t.speed < 0.2f) Lights.Brake else Lights.Normal
        val blink = t.signal != 0 && ((now / 350_000_000L) % 2L == 0L)
        when (t.kind) {
            2 -> drawBus(t, paint, dist)
            1 -> drawCar(t.x, t.y, t.heading, t.length, t.width, paint.darker(0.95f), dist, shape = 5, lights = lights, spin = t.s / 0.36f)
            else -> drawCar(t.x, t.y, t.heading, t.length, t.width, paint, dist, shape = TRAFFIC_SHAPES[t.id % TRAFFIC_SHAPES.size], lights = lights, spin = t.s / 0.33f)
        }
        if (blink && dist < 90f) {
            val side = t.signal.toFloat()
            val hl = t.length / 2
            val hw = t.width / 2
            for (end in floatArrayOf(1f, -1f)) {
                val px = t.x + sin(t.heading) * hl * end * 0.98f + cos(t.heading) * hw * side * 0.9f
                val py = t.y + cos(t.heading) * hl * end * 0.98f - sin(t.heading) * hw * side * 0.9f
                val p = project(px, py, 0.75f) ?: continue
                val s = focal / max(depth(px, py, 0.75f), NEAR)
                drawCircle(Color(0xFFFFA726), radius = max(1.5f, 0.17f * s), center = p)
                if (pal.night) drawCircle(Color(0xFFFFA726).copy(alpha = 0.3f), radius = max(3f, 0.5f * s), center = p)
            }
        }
    }

    private fun DrawScope.drawPlayer(sim: CitySim, dist: Float) {
        val car = sim.spec.car
        val lights = when {
            sim.gear == Gear.Reverse && sim.throttle > 0f -> Lights.Reverse
            sim.brake > 0.05f -> Lights.Brake
            else -> Lights.Normal
        }
        // Headlight beams on the road at dusk and night.
        if (pal.night || pal.light < 0.8f) {
            val f1 = sin(sim.heading); val f2 = cos(sim.heading)
            val r1 = cos(sim.heading); val r2 = -sin(sim.heading)
            val nx = sim.x + f1 * car.length / 2
            val ny = sim.y + f2 * car.length / 2
            wx[0] = nx - r1 * 0.8f; wy[0] = ny - r2 * 0.8f; wz[0] = 0.05f
            wx[1] = nx + r1 * 0.8f; wy[1] = ny + r2 * 0.8f; wz[1] = 0.05f
            wx[2] = nx + f1 * 22f + r1 * 5f; wy[2] = ny + f2 * 22f + r2 * 5f; wz[2] = 0.05f
            wx[3] = nx + f1 * 22f - r1 * 5f; wy[3] = ny + f2 * 22f - r2 * 5f; wz[3] = 0.05f
            if (build(4)) {
                val a = project(nx, ny, 0f)
                val b = project(nx + f1 * 22f, ny + f2 * 22f, 0f)
                if (a != null && b != null) {
                    drawPath(path, Brush.linearGradient(listOf(Color(0xFFFFF2C4).copy(alpha = 0.42f), Color(0xFFFFF2C4).copy(alpha = 0f)), start = a, end = b))
                }
            }
        }
        drawPlayerCar(car, sim.x, sim.y, sim.heading, dist, lights, sim.wheelAngle, wheelSpin, sim.damage)
    }

    private fun DrawScope.drawBus(t: TrafficCar, paint: Color, dist: Float) {
        val hl = t.length / 2
        val hw = t.width / 2
        shadow(t.x, t.y, t.heading, hl, hw, dist)
        box(t.x, t.y, t.heading, -hl, hl, -hw, hw, 0.35f, 3.1f, paint, dist)
        // Windows along the sides and a destination board.
        val glass = if (pal.night) Color(0xFFE9D9A8) else Color(0xFF1F2A36)
        sideBand(t.x, t.y, t.heading, -hl + 0.5f, hl - 1.5f, hw, 1.6f, 2.6f, glass, dist)
        box(t.x, t.y, t.heading, hl - 0.05f, hl + 0.02f, -hw + 0.2f, hw - 0.2f, 1.4f, 2.8f, Color(0xFF1F2A36), dist)
        endLights(t.x, t.y, t.heading, hl, hw, 0.6f, if (t.braking) Lights.Brake else Lights.Normal, dist)
    }

    // ---- Cars as smooth meshes ----

    /** True when the canvas can draw coloured triangles; older phones with a GPU canvas paint flat faces instead. */
    private var canTriangles = true
    private var flatFaces = false
    private var wheelSpin = 0f
    private val plainPaint = android.graphics.Paint().apply { color = android.graphics.Color.WHITE }
    private var sv = FloatArray(8192)
    private var stx = FloatArray(8192)
    private var sc = IntArray(8192)
    private var si = ShortArray(12288)
    private var nVert = 0
    private var nIdx = 0
    private var sortKeys = LongArray(2048)

    // The car being drawn: where it is and which way it faces, its colours and lights.
    private var mx0 = 0f
    private var my0 = 0f
    private var mf1 = 0f
    private var mf2 = 1f
    private var mr1 = 1f
    private var mr2 = 0f
    private var paintR = 0f
    private var paintG = 0f
    private var paintB = 0f
    private var roofR = 0f
    private var roofG = 0f
    private var roofB = 0f
    private var carLights = Lights.Normal
    private var carDist = 0f
    private var skinFlat: IntArray? = null

    // One face in world space.
    private val qx = FloatArray(4)
    private val qy = FloatArray(4)
    private val qz = FloatArray(4)
    private val qnx = FloatArray(4)
    private val qny = FloatArray(4)
    private val qnz = FloatArray(4)
    private val qu = FloatArray(4)
    private val qv = FloatArray(4)

    /** For tests: paint flat faces as older phones do. */
    internal var forceFlatFaces = false

    private fun DrawScope.prepareMeshes() {
        canTriangles = !forceFlatFaces && (android.os.Build.VERSION.SDK_INT >= 29 || !drawContext.canvas.nativeCanvas.isHardwareAccelerated)
    }

    /** One of your cars: its picture on a raised body if it has one, otherwise a town coupé in its colour. */
    private fun DrawScope.drawPlayerCar(car: CityCar, x: Float, y: Float, h: Float, dist: Float, lights: Lights, wheelAngle: Float, spin: Float, damage: Float) {
        val skin = if (car.fromPicture) skins?.of(car) else null
        if (skin == null) {
            drawCar(x, y, h, car.length, car.width, Color(car.paint), dist, if (car.fromPicture) 4 else car.body, lights, wheelAngle, damage, spin)
            return
        }
        val m = if (dist < 40f) skin.fine else skin.coarse
        shadow(x, y, h, m.halfLength, m.halfWidth * 0.92f, dist)
        val k = if (damage > 40f) 1f - (damage - 40f) / 250f else 1f
        paintR = k; paintG = k; paintB = k
        carLights = lights
        carDist = dist
        drawMesh(m, x, y, h, wheelAngle, spin, skin)
        val sh = skin.shape
        glows(x, y, h, m.halfLength - sh.headAt * sh.length, m.halfLength - sh.tailAt * sh.length, m.halfWidth * sh.lightB, sh.sill + 0.3f, lights, dist)
    }

    /** A town car: a smooth body lit by the sun and the sky. */
    private fun DrawScope.drawCar(
        x: Float, y: Float, h: Float, length: Float, width: Float, paint: Color, dist: Float,
        shape: Int, lights: Lights, wheelAngle: Float = 0f, damage: Float = 0f, spin: Float = 0f,
    ) {
        val m = CarMeshes.loft(shape, length, width, fine = dist < 32f)
        shadow(x, y, h, m.halfLength, m.halfWidth, dist)
        loftColours(paint, shape, damage)
        carLights = lights
        carDist = dist
        drawMesh(m, x, y, h, wheelAngle, spin, null)
        glows(x, y, h, m.halfLength, -m.halfLength, m.halfWidth - 0.3f, 0.75f, lights, dist)
    }

    private fun loftColours(paint: Color, shape: Int, damage: Float) {
        val k = if (damage > 40f) 1f - (damage - 40f) / 300f else 1f
        paintR = paint.red * k; paintG = paint.green * k; paintB = paint.blue * k
        if (CarMeshes.blackRoof(shape)) { roofR = 0.06f; roofG = 0.065f; roofB = 0.075f } else { roofR = paintR; roofG = paintG; roofB = paintB }
    }

    /** The driver's eye height in [car]. */
    private fun eyeHeight(car: CityCar): Float = when {
        car.fromPicture -> skins?.of(car)?.shape?.eye ?: 1.22f
        car.body == 5 -> 1.7f
        car.body == 2 -> 1.5f
        car.body == 4 -> 1.02f
        else -> 1.2f
    }

    private fun DrawScope.drawMesh(
        m: CarMesh, x: Float, y: Float, h: Float, wheelAngle: Float, spin: Float, skin: CarSkin?,
        /** From the driver's seat: only the faces ahead of this point along the car. */
        frontOf: Float = Float.NaN,
    ) {
        mx0 = x; my0 = y
        mf1 = sin(h); mf2 = cos(h); mr1 = cos(h); mr2 = -sin(h)
        val radius = hypot(m.halfLength, m.halfWidth)
        val seat = !frontOf.isNaN()
        val near = !seat && depth(x, y, 0.7f) < radius + 1.2f
        // A canvas without triangles draws your car in a picture of its own first.
        offscreen = !canTriangles && skin != null && !near && beginOffscreen(m, x, y)
        // Close to the camera, or on a canvas without triangles: flat faces clipped at the near plane.
        flatFaces = near || (!canTriangles && !offscreen)
        skinFlat = if (skin != null) m.flat else null
        nVert = 0; nIdx = 0
        if (!seat) {
            for (f in 0 until m.fixed) meshFace(m, f)
            for (w in m.wheels) wheel(w, h, wheelAngle, spin, tread = true, face = !m.openWheels)
            flushMesh(null)
        }

        var n = 0
        for (f in m.fixed until m.faces) {
            if (seat && m.ca[f] < frontOf) continue
            val cxw = x + mf1 * m.ca[f] + mr1 * m.cb[f]
            val cyw = y + mf2 * m.ca[f] + mr2 * m.cb[f]
            val nxw = mf1 * m.fa[f] + mr1 * m.fb[f]
            val nyw = mf2 * m.fa[f] + mr2 * m.fb[f]
            if ((camX - cxw) * nxw + (camY - cyw) * nyw + (camZ - m.cz[f]) * m.fz[f] <= 0f) continue
            val d = (depth(cxw, cyw, m.cz[f]) - m.bias[f]).coerceAtLeast(0f) + 1f
            if (n == sortKeys.size) sortKeys = sortKeys.copyOf(n * 2)
            sortKeys[n++] = (java.lang.Float.floatToRawIntBits(d).toLong() shl 32) or f.toLong()
        }
        java.util.Arrays.sort(sortKeys, 0, n)
        for (k in n - 1 downTo 0) meshFace(m, (sortKeys[k] and 0xFFFFFFFFL).toInt())
        flushMesh(skin)

        if (m.openWheels && !seat) {
            for (w in m.wheels) wheel(w, h, wheelAngle, spin, tread = false, face = true)
            flushMesh(null)
        }
        if (offscreen) {
            offscreen = false
            val bmp = offBitmap ?: return
            drawIntoCanvas { c ->
                offSrc.set(0, 0, offW, offH)
                offDst.set(offX, offY, offX + offW, offY + offH)
                c.nativeCanvas.drawBitmap(bmp, offSrc, offDst, null)
            }
        }
    }

    private var offscreen = false
    private var offBitmap: android.graphics.Bitmap? = null
    private val offCanvas = android.graphics.Canvas()
    private val offSrc = android.graphics.Rect()
    private val offDst = android.graphics.Rect()
    private var offX = 0
    private var offY = 0
    private var offW = 0
    private var offH = 0

    /** Sets up a cleared picture covering the car on screen. False if the car can't be framed. */
    private fun DrawScope.beginOffscreen(m: CarMesh, x: Float, y: Float): Boolean {
        var x0 = Float.MAX_VALUE; var y0 = Float.MAX_VALUE; var x1 = -Float.MAX_VALUE; var y1 = -Float.MAX_VALUE
        for (k in 0 until 8) {
            val a = if (k and 1 == 0) -m.halfLength - 0.3f else m.halfLength + 0.3f
            val b = if (k and 2 == 0) -m.halfWidth - 0.3f else m.halfWidth + 0.3f
            val z = if (k and 4 == 0) 0f else m.height + 0.2f
            val p = project(x + mf1 * a + mr1 * b, y + mf2 * a + mr2 * b, z) ?: return false
            x0 = min(x0, p.x); y0 = min(y0, p.y); x1 = max(x1, p.x); y1 = max(y1, p.y)
        }
        offX = x0.toInt().coerceIn(0, size.width.toInt())
        offY = y0.toInt().coerceIn(0, size.height.toInt())
        offW = (x1.toInt() + 2).coerceIn(0, size.width.toInt()) - offX
        offH = (y1.toInt() + 2).coerceIn(0, size.height.toInt()) - offY
        if (offW <= 0 || offH <= 0) return false
        var bmp = offBitmap
        if (bmp == null || bmp.width < offW || bmp.height < offH) {
            bmp = android.graphics.Bitmap.createBitmap(max(offW, bmp?.width ?: 0), max(offH, bmp?.height ?: 0), android.graphics.Bitmap.Config.ARGB_8888)
            offBitmap = bmp
        }
        bmp.eraseColor(0)
        offCanvas.setBitmap(bmp)
        return true
    }

    /** Face [f] of [m], moved into the world. */
    private fun DrawScope.meshFace(m: CarMesh, f: Int) {
        val count = m.corners[f].toInt()
        for (k in 0 until count) {
            val i = f * 4 + k
            qx[k] = mx0 + mf1 * m.pa[i] + mr1 * m.pb[i]
            qy[k] = my0 + mf2 * m.pa[i] + mr2 * m.pb[i]
            qz[k] = m.pz[i]
            qnx[k] = mf1 * m.na[i] + mr1 * m.nb[i]
            qny[k] = mf2 * m.na[i] + mr2 * m.nb[i]
            qnz[k] = m.nz[i]
            qu[k] = m.tu[i]; qv[k] = m.tv[i]
        }
        val mat = m.mat[f].toInt()
        if (flatFaces && mat == CarMat.SKIN) {
            val c = skinFlat?.get(f) ?: 0
            if (c == 0) return
            emitFlat(count, mat, c)
        } else emit(count, mat)
    }

    /** Adds the face in qx.. to the batch, or paints it straight away on a flat-face canvas. */
    private fun DrawScope.emit(count: Int, mat: Int) {
        if (flatFaces) {
            emitFlat(count, mat, 0)
            return
        }
        if (nVert + 4 > sc.size / 2) {
            sv = sv.copyOf(sv.size * 2); stx = stx.copyOf(stx.size * 2); sc = sc.copyOf(sc.size * 2)
        }
        if (nIdx + 6 > si.size) si = si.copyOf(si.size * 2)
        val base = nVert
        for (k in 0 until count) {
            val dx = qx[k] - camX
            val dy = qy[k] - camY
            val dz = qz[k] - camZ
            val vz = dx * fx + dy * fy + dz * fz
            if (vz < NEAR) { nVert = base; return }
            val s = focal / vz
            sv[nVert * 2] = cx + (dx * rx + dy * ry) * s
            sv[nVert * 2 + 1] = cy - (dx * ux + dy * uy + dz * uz) * s
            stx[nVert * 2] = qu[k]
            stx[nVert * 2 + 1] = qv[k]
            sc[nVert] = shade(mat, qnx[k], qny[k], qnz[k], qx[k], qy[k], qz[k])
            nVert++
        }
        si[nIdx++] = base.toShort(); si[nIdx++] = (base + 1).toShort(); si[nIdx++] = (base + 2).toShort()
        if (count == 4) { si[nIdx++] = base.toShort(); si[nIdx++] = (base + 2).toShort(); si[nIdx++] = (base + 3).toShort() }
    }

    /** Paints one face in a single colour, clipped at the near plane. */
    private fun DrawScope.emitFlat(count: Int, mat: Int, skinColor: Int) {
        var ax = 0f; var ay = 0f; var az = 0f; var nx = 0f; var ny = 0f; var nz = 0f
        for (k in 0 until count) {
            wx[k] = qx[k]; wy[k] = qy[k]; wz[k] = qz[k]
            ax += qx[k]; ay += qy[k]; az += qz[k]; nx += qnx[k]; ny += qny[k]; nz += qnz[k]
        }
        val l = sqrt(nx * nx + ny * ny + nz * nz).coerceAtLeast(1e-6f)
        val lit = shade(mat, nx / l, ny / l, nz / l, ax / count, ay / count, az / count)
        val argb = if (mat == CarMat.SKIN) {
            val k = (lit and 0xFF) / 255f
            (0xFF shl 24) or (((skinColor shr 16 and 0xFF) * k).toInt() shl 16) or (((skinColor shr 8 and 0xFF) * k).toInt() shl 8) or ((skinColor and 0xFF) * k).toInt()
        } else lit
        if (build(count)) drawPath(path, Color(argb))
    }

    private fun DrawScope.flushMesh(skin: CarSkin?) {
        if (nIdx > 0) {
            val verts = nVert * 2
            if (offscreen) {
                offCanvas.save()
                offCanvas.translate(-offX.toFloat(), -offY.toFloat())
                offCanvas.drawVertices(
                    android.graphics.Canvas.VertexMode.TRIANGLES, verts, sv, 0,
                    if (skin != null) stx else null, 0, sc, 0, si, 0, nIdx, skin?.paint ?: plainPaint,
                )
                offCanvas.restore()
            } else drawIntoCanvas { c ->
                c.nativeCanvas.drawVertices(
                    android.graphics.Canvas.VertexMode.TRIANGLES, verts, sv, 0,
                    if (skin != null) stx else null, 0, sc, 0, si, 0, nIdx, skin?.paint ?: plainPaint,
                )
            }
        }
        nVert = 0
        nIdx = 0
    }

    /** A wheel: the tread, then (when it faces the camera) the tyre wall and a five-spoke rim. */
    private fun DrawScope.wheel(w: WheelSpot, h: Float, steer: Float, spin: Float, tread: Boolean, face: Boolean) {
        val wcx = mx0 + mf1 * w.a + mr1 * w.b
        val wcy = my0 + mf2 * w.a + mr2 * w.b
        val r = w.radius
        if (carDist > 70f) return
        val hh = h + if (w.steers) steer else 0f
        val fx1 = sin(hh); val fy1 = cos(hh)
        val ax1 = cos(hh); val ay1 = -sin(hh)
        val side = if (w.b >= 0f) 1f else -1f
        val half = w.width / 2
        val segs = if (flatFaces || carDist > 30f) 8 else 12
        if (tread) {
            for (k in 0 until segs) {
                val t0 = k * 2 * PI_F / segs
                val t1 = (k + 1) * 2 * PI_F / segs
                val tm = (t0 + t1) / 2
                val nx = fx1 * sin(tm); val ny = fy1 * sin(tm); val nz = cos(tm)
                if ((camX - wcx - nx * r) * nx + (camY - wcy - ny * r) * ny + (camZ - r - nz * r) * nz <= 0f) continue
                for (q in 0 until 4) {
                    val t = if (q == 0 || q == 3) t0 else t1
                    val s = if (q < 2) -half else half
                    qx[q] = wcx + fx1 * r * sin(t) + ax1 * s
                    qy[q] = wcy + fy1 * r * sin(t) + ay1 * s
                    qz[q] = r + r * cos(t)
                    qnx[q] = fx1 * sin(t); qny[q] = fy1 * sin(t); qnz[q] = cos(t)
                }
                emit(4, CarMat.TYRE)
            }
            // The inner wall, seen across the car.
            val ix = wcx - ax1 * side * half
            val iy = wcy - ay1 * side * half
            val inx = -ax1 * side
            val iny = -ay1 * side
            if ((camX - ix) * inx + (camY - iy) * iny > 0f) {
                for (k in 0 until segs) {
                    val t0 = k * 2 * PI_F / segs
                    val t1 = (k + 1) * 2 * PI_F / segs
                    qx[0] = ix; qy[0] = iy; qz[0] = r
                    qx[1] = ix + fx1 * r * sin(t0); qy[1] = iy + fy1 * r * sin(t0); qz[1] = r + r * cos(t0)
                    qx[2] = ix + fx1 * r * sin(t1); qy[2] = iy + fy1 * r * sin(t1); qz[2] = r + r * cos(t1)
                    for (q in 0 until 3) { qnx[q] = inx; qny[q] = iny; qnz[q] = 0f }
                    emit(3, CarMat.SIDEWALL)
                }
            }
        }
        if (!face) return
        val ox = wcx + ax1 * side * half
        val oy = wcy + ay1 * side * half
        val nx = ax1 * side
        val ny = ay1 * side
        if ((camX - ox) * nx + (camY - oy) * ny <= 0f) return
        val rim = r * 0.66f
        val lip = rim * 0.86f
        fun ring(r0: Float, r1: Float, inset: Float, mat: Int) {
            for (k in 0 until segs) {
                val t0 = k * 2 * PI_F / segs + spin
                val t1 = (k + 1) * 2 * PI_F / segs + spin
                for (q in 0 until 4) {
                    val t = if (q == 0 || q == 3) t0 else t1
                    val rr = if (q < 2) r0 else r1
                    qx[q] = ox + fx1 * rr * sin(t) - nx * inset
                    qy[q] = oy + fy1 * rr * sin(t) - ny * inset
                    qz[q] = r + rr * cos(t)
                    qnx[q] = nx; qny[q] = ny; qnz[q] = 0f
                }
                emit(4, mat)
            }
        }
        ring(r, rim, 0f, CarMat.SIDEWALL)
        ring(rim, lip, 0.01f, CarMat.RIM)
        val spokes = 10
        for (k in 0 until spokes) {
            val t0 = k * 2 * PI_F / spokes + spin
            val t1 = (k + 1) * 2 * PI_F / spokes + spin
            qx[0] = ox - nx * 0.04f; qy[0] = oy - ny * 0.04f; qz[0] = r
            qx[1] = ox + fx1 * lip * sin(t0) - nx * 0.02f; qy[1] = oy + fy1 * lip * sin(t0) - ny * 0.02f; qz[1] = r + lip * cos(t0)
            qx[2] = ox + fx1 * lip * sin(t1) - nx * 0.02f; qy[2] = oy + fy1 * lip * sin(t1) - ny * 0.02f; qz[2] = r + lip * cos(t1)
            for (q in 0 until 3) { qnx[q] = nx; qny[q] = ny; qnz[q] = 0f }
            emit(3, if (k % 2 == 0) CarMat.RIM else CarMat.GAP)
        }
    }

    /**
     * The colour of a car's surface at a point: sun and sky light, a mirror of the sky that grows at
     * glancing angles, and a sharp highlight. Pictures only take the shading, as a grey.
     */
    private fun shade(mat: Int, nx: Float, ny: Float, nz: Float, px: Float, py: Float, pz: Float): Int {
        var vx = camX - px
        var vy = camY - py
        var vz = camZ - pz
        val vl = sqrt(vx * vx + vy * vy + vz * vz).coerceAtLeast(1e-4f)
        vx /= vl; vy /= vl; vz /= vl
        val ndv = (nx * vx + ny * vy + nz * vz).coerceIn(0f, 1f)
        val ndl = (nx * SUN_X + ny * SUN_Y + nz * SUN_Z).coerceAtLeast(0f)
        val light = pal.light
        if (mat == CarMat.SKIN) {
            val k = ((0.5f * nz.coerceAtLeast(0f) + 0.5f * ndl) / (0.5f + 0.5f * SUN_Z)).coerceIn(0.32f, 1f)
            val lv = (k * max(light, 0.62f) * paintR).coerceIn(0f, 1f)
            val g = (lv * 255f).toInt()
            return (0xFF shl 24) or (g shl 16) or (g shl 8) or g
        }
        // Half-way vector for the highlight.
        var hx = SUN_X + vx
        var hy = SUN_Y + vy
        var hz = SUN_Z + vz
        val hl = sqrt(hx * hx + hy * hy + hz * hz).coerceAtLeast(1e-4f)
        hx /= hl; hy /= hl; hz /= hl
        val ndh = (nx * hx + ny * hy + nz * hz).coerceAtLeast(0f)
        val h2 = ndh * ndh; val h4 = h2 * h2; val h8 = h4 * h4; val h16 = h8 * h8; val h32 = h16 * h16; val h64 = h32 * h32
        // What the surface mirrors: sky above the horizon, dark street below.
        val rz = 2f * ndv * nz - vz
        val er: Float; val eg: Float; val eb: Float
        if (rz > 0f) {
            val t = (rz * 1.4f).coerceAtMost(1f)
            er = pal.skyLow.red + (pal.skyTop.red - pal.skyLow.red) * t
            eg = pal.skyLow.green + (pal.skyTop.green - pal.skyLow.green) * t
            eb = pal.skyLow.blue + (pal.skyTop.blue - pal.skyLow.blue) * t
        } else {
            er = 0.16f * light; eg = 0.17f * light; eb = 0.19f * light
        }
        val g1 = 1f - ndv
        val g2 = g1 * g1
        var r: Float; var g: Float; var b: Float
        when (mat) {
            CarMat.PAINT, CarMat.ROOF -> {
                val br = if (mat == CarMat.PAINT) paintR else roofR
                val bg = if (mat == CarMat.PAINT) paintG else roofG
                val bb = if (mat == CarMat.PAINT) paintB else roofB
                val diff = (0.36f + 0.22f * nz + 0.62f * ndl) * light
                val fres = 0.05f + 0.6f * g2 * g2
                r = br * diff + (er - br * diff) * fres
                g = bg * diff + (eg - bg * diff) * fres
                b = bb * diff + (eb - bb * diff) * fres
                val spec = (h64 * 1.1f + h8 * 0.1f) * light
                r += spec; g += spec; b += spec
            }
            CarMat.GLASS -> {
                val fres = 0.22f + 0.65f * g2
                r = 0.04f + (er - 0.04f) * fres
                g = 0.055f + (eg - 0.055f) * fres
                b = 0.075f + (eb - 0.075f) * fres
                val spec = h64 * 1.4f * light
                r += spec; g += spec; b += spec
            }
            CarMat.TRIM -> {
                val d = (0.5f + 0.5f * ndl) * light
                val spec = h16 * 0.14f * light
                r = 0.085f * d + spec; g = 0.09f * d + spec; b = 0.1f * d + spec
            }
            CarMat.UNDER -> { r = 0.035f; g = 0.037f; b = 0.04f }
            CarMat.HEAD -> when (carLights) {
                Lights.Off -> { r = 0.55f * light + 0.1f; g = 0.58f * light + 0.1f; b = 0.62f * light + 0.1f }
                else -> { r = 0.93f; g = 0.96f; b = 1f }
            }
            CarMat.TAIL -> when (carLights) {
                Lights.Brake -> { r = 1f; g = 0.14f; b = 0.12f }
                Lights.Reverse -> { r = 0.95f; g = 0.93f; b = 0.9f }
                Lights.Off -> { r = 0.32f; g = 0.04f; b = 0.05f }
                else -> if (pal.night || light < 0.8f) { r = 0.8f; g = 0.08f; b = 0.08f } else { r = 0.55f; g = 0.05f; b = 0.06f }
            }
            CarMat.SIGN -> { r = 1f; g = 0.94f; b = 0.68f }
            CarMat.TYRE -> { val d = (0.45f + 0.55f * ndl) * light; r = 0.06f * d; g = 0.062f * d; b = 0.068f * d }
            CarMat.SIDEWALL -> { val d = (0.5f + 0.5f * ndl) * light; r = 0.1f * d; g = 0.1f * d; b = 0.11f * d }
            CarMat.RIM -> {
                val d = (0.4f + 0.6f * ndl) * light
                r = 0.7f * d + er * 0.3f + h32 * light
                g = 0.72f * d + eg * 0.3f + h32 * light
                b = 0.75f * d + eb * 0.3f + h32 * light
            }
            else -> { r = 0.05f; g = 0.05f; b = 0.055f }
        }
        if (carDist > FOG_START && mat != CarMat.HEAD && mat != CarMat.TAIL) {
            val t = fogAt(carDist)
            r += (pal.haze.red - r) * t; g += (pal.haze.green - g) * t; b += (pal.haze.blue - b) * t
        }
        return (0xFF shl 24) or ((r.coerceIn(0f, 1f) * 255f).toInt() shl 16) or ((g.coerceIn(0f, 1f) * 255f).toInt() shl 8) or (b.coerceIn(0f, 1f) * 255f).toInt()
    }

    /** Soft glows round the head and tail lights: [aFront] and [aBack] along the car, [b] out to each side. */
    private fun DrawScope.glows(x: Float, y: Float, h: Float, aFront: Float, aBack: Float, b: Float, z: Float, lights: Lights, dist: Float) {
        if (dist > 110f || lights == Lights.Off) return
        val dusk = pal.night || pal.light < 0.8f
        val f1 = sin(h); val f2 = cos(h)
        val r1 = cos(h); val r2 = -sin(h)
        val alongCam = (camX - x) * f1 + (camY - y) * f2
        val front = alongCam > 0
        if (front && !dusk) return
        if (!front && !dusk && lights != Lights.Brake) return
        val a = if (front) aFront else aBack
        val col = when {
            front -> Color(0xFFFFF6D5)
            lights == Lights.Brake -> Color(0xFFFF2A2A)
            lights == Lights.Reverse -> Color(0xFFF5F5F5)
            else -> Color(0xFFB71C1C)
        }
        for (side in floatArrayOf(-1f, 1f)) {
            val px = x + f1 * a + r1 * b * side
            val py = y + f2 * a + r2 * b * side
            val c = project(px, py, z) ?: continue
            val s = focal / max(depth(px, py, z), NEAR)
            val rad = max(2f, (if (front) 0.8f else 0.42f) * s)
            drawCircle(Brush.radialGradient(listOf(col.copy(alpha = if (pal.night) 0.5f else 0.34f), col.copy(alpha = 0f)), center = c, radius = rad), radius = rad, center = c)
        }
    }

    private fun DrawScope.shadow(x: Float, y: Float, h: Float, hl: Float, hw: Float, dist: Float) {
        if (dist > 120f) return
        val a = if (pal.night) 0.13f else 0.1f
        groundBox(x + 0.12f, y - 0.1f, h, hl + 0.35f, hw + 0.3f, Color.Black.copy(alpha = a), 0.04f)
        groundBox(x + 0.1f, y - 0.08f, h, hl + 0.1f, hw + 0.08f, Color.Black.copy(alpha = a), 0.045f)
        groundBox(x + 0.08f, y - 0.06f, h, hl - 0.2f, hw - 0.15f, Color.Black.copy(alpha = a * 1.5f), 0.05f)
    }

    /** An oriented box from a0..a1 along the heading, b0..b1 across, z0..z1 up. */
    private fun DrawScope.box(
        x: Float, y: Float, h: Float, a0: Float, a1: Float, b0: Float, b1: Float, z0: Float, z1: Float,
        color: Color, dist: Float, front: Float = 0f,
    ) {
        val f1 = sin(h); val f2 = cos(h)
        val r1 = cos(h); val r2 = -sin(h)
        fun px(a: Float, b: Float) = x + f1 * a + r1 * b
        fun py(a: Float, b: Float) = y + f2 * a + r2 * b
        val toCamX = camX - x
        val toCamY = camY - y
        // Front and back.
        val alongCam = toCamX * f1 + toCamY * f2
        val acrossCam = toCamX * r1 + toCamY * r2
        val k = shadeFor(f1, f2)
        if (alongCam > a1) {
            quad(px(a1, b0), py(a1, b0), z0, px(a1, b1), py(a1, b1), z0, px(a1 - front, b1), py(a1 - front, b1), z1, px(a1 - front, b0), py(a1 - front, b0), z1)
            fill(4, shaded(color, k, dist))
        } else if (alongCam < a0) {
            quad(px(a0, b0), py(a0, b0), z0, px(a0, b1), py(a0, b1), z0, px(a0, b1), py(a0, b1), z1, px(a0, b0), py(a0, b0), z1)
            fill(4, shaded(color, shadeFor(-f1, -f2), dist))
        }
        if (acrossCam > b1) {
            quad(px(a0, b1), py(a0, b1), z0, px(a1, b1), py(a1, b1), z0, px(a1 - front, b1), py(a1 - front, b1), z1, px(a0, b1), py(a0, b1), z1)
            fill(4, shaded(color, shadeFor(r1, r2), dist))
        } else if (acrossCam < b0) {
            quad(px(a0, b0), py(a0, b0), z0, px(a1, b0), py(a1, b0), z0, px(a1 - front, b0), py(a1 - front, b0), z1, px(a0, b0), py(a0, b0), z1)
            fill(4, shaded(color, shadeFor(-r1, -r2), dist))
        }
        if (camZ > z1) {
            quad(px(a0, b0), py(a0, b0), z1, px(a1 - front, b0), py(a1 - front, b0), z1, px(a1 - front, b1), py(a1 - front, b1), z1, px(a0, b1), py(a0, b1), z1)
            fill(4, shaded(color.lighter(0.06f), SHADE_ROOF, dist))
        }
    }

    private fun DrawScope.sideBand(x: Float, y: Float, h: Float, a0: Float, a1: Float, hw: Float, z0: Float, z1: Float, color: Color, dist: Float) {
        val f1 = sin(h); val f2 = cos(h)
        val r1 = cos(h); val r2 = -sin(h)
        val acrossCam = (camX - x) * r1 + (camY - y) * r2
        val b = if (acrossCam > 0) hw + 0.02f else -hw - 0.02f
        quad(
            x + f1 * a0 + r1 * b, y + f2 * a0 + r2 * b, z0,
            x + f1 * a1 + r1 * b, y + f2 * a1 + r2 * b, z0,
            x + f1 * a1 + r1 * b, y + f2 * a1 + r2 * b, z1,
            x + f1 * a0 + r1 * b, y + f2 * a0 + r2 * b, z1,
        )
        fill(4, if (pal.night) hazed(color, dist) else shaded(color, 1f, dist))
    }

    /** Head and tail lights on whichever end faces the camera. */
    private fun DrawScope.endLights(x: Float, y: Float, h: Float, hl: Float, hw: Float, z: Float, lights: Lights, dist: Float) {
        if (lights == Lights.Off && !pal.night) return
        if (dist > 110f) return
        val f1 = sin(h); val f2 = cos(h)
        val r1 = cos(h); val r2 = -sin(h)
        val alongCam = (camX - x) * f1 + (camY - y) * f2
        val front = alongCam > 0
        val a = if (front) hl + 0.02f else -hl - 0.02f
        val col = when {
            lights == Lights.Off -> return
            front -> Color(0xFFFFF6D5)
            lights == Lights.Brake -> Color(0xFFFF2A2A)
            lights == Lights.Reverse -> Color(0xFFF5F5F5)
            else -> Color(0xFF9A1B1B)
        }
        for (side in floatArrayOf(-1f, 1f)) {
            val b0 = side * (hw - 0.12f)
            val b1 = side * (hw - 0.48f)
            quad(
                x + f1 * a + r1 * b0, y + f2 * a + r2 * b0, z - 0.1f,
                x + f1 * a + r1 * b1, y + f2 * a + r2 * b1, z - 0.1f,
                x + f1 * a + r1 * b1, y + f2 * a + r2 * b1, z + 0.08f,
                x + f1 * a + r1 * b0, y + f2 * a + r2 * b0, z + 0.08f,
            )
            fill(4, col)
            val glowOn = pal.night || pal.light < 0.8f || lights == Lights.Brake
            if (glowOn) {
                val c = project(x + f1 * a + r1 * (b0 + b1) / 2, y + f2 * a + r2 * (b0 + b1) / 2, z) ?: continue
                val s = focal / max(depth(x, y, z), NEAR)
                val r = (if (front) 0.9f else 0.6f) * s
                drawCircle(Brush.radialGradient(listOf(col.copy(alpha = if (pal.night) 0.55f else 0.35f), col.copy(alpha = 0f)), center = c, radius = max(2f, r)), radius = max(2f, r), center = c)
            }
        }
    }

    private fun shadeFor(nx: Float, ny: Float): Float {
        // Sun from the south-east.
        val d = nx * 0.45f - ny * 0.6f
        return (0.74f + d * 0.28f).coerceIn(0.6f, 1f)
    }

    // ---- Cockpit ----

    private fun DrawScope.drawCockpit(sim: CitySim, w: Float, h: Float) {
        val car = sim.spec.car
        val paint = Color(car.paint)
        val skin = if (car.fromPicture) skins?.of(car) else null
        carLights = Lights.Normal
        carDist = 0f
        if (skin != null) {
            // The front of your own car, in front of you.
            val k = if (sim.damage > 40f) 1f - (sim.damage - 40f) / 250f else 1f
            paintR = k; paintG = k; paintB = k
            drawMesh(skin.fine, sim.x, sim.y, sim.heading, sim.wheelAngle, 0f, skin, frontOf = 0.55f)
        } else if (!car.fromPicture) {
            loftColours(paint, car.body, sim.damage)
            drawMesh(CarMeshes.loft(car.body, car.length, car.width, fine = true), sim.x, sim.y, sim.heading, sim.wheelAngle, 0f, null, frontOf = 0.55f)
        } else drawBonnet(sim, paint)
        drawDashboard(w, h)
    }

    private fun DrawScope.drawBonnet(sim: CitySim, paint: Color) {
        val car = sim.spec.car
        // The bonnet, in the world, in front of you.
        val f1 = sin(sim.heading); val f2 = cos(sim.heading)
        val r1 = cos(sim.heading); val r2 = -sin(sim.heading)
        val hw = car.width / 2 - 0.08f
        val a0 = 0.9f
        val a1 = car.length / 2 - 0.1f
        quad(
            sim.x + f1 * a0 - r1 * hw, sim.y + f2 * a0 - r2 * hw, 0.98f,
            sim.x + f1 * a0 + r1 * hw, sim.y + f2 * a0 + r2 * hw, 0.98f,
            sim.x + f1 * a1 + r1 * (hw - 0.15f), sim.y + f2 * a1 + r2 * (hw - 0.15f), 0.86f,
            sim.x + f1 * a1 - r1 * (hw - 0.15f), sim.y + f2 * a1 - r2 * (hw - 0.15f), 0.86f,
        )
        fill(4, shaded(paint.darker(0.78f), 0.95f, 0f))
    }

    private fun DrawScope.drawDashboard(w: Float, h: Float) {
        // Dashboard, pillars and roof lining.
        val dash = Color(0xFF16181C)
        val dashTop = h * 0.8f
        val p = Path()
        p.moveTo(0f, h)
        p.lineTo(0f, dashTop + h * 0.03f)
        p.cubicTo(w * 0.25f, dashTop - h * 0.02f, w * 0.75f, dashTop - h * 0.02f, w, dashTop + h * 0.03f)
        p.lineTo(w, h)
        p.close()
        drawPath(p, dash)
        drawLine(Color(0xFF2A2E35), Offset(0f, dashTop + h * 0.03f), Offset(w, dashTop + h * 0.03f), strokeWidth = 2f)
        val pillar = Color(0xFF0E0F12)
        val lp = Path()
        lp.moveTo(0f, 0f); lp.lineTo(w * 0.07f, 0f); lp.lineTo(w * 0.015f, dashTop); lp.lineTo(0f, dashTop); lp.close()
        drawPath(lp, pillar)
        val rp = Path()
        rp.moveTo(w, 0f); rp.lineTo(w * 0.93f, 0f); rp.lineTo(w * 0.985f, dashTop); rp.lineTo(w, dashTop); rp.close()
        drawPath(rp, pillar)
        drawRect(pillar, size = Size(w, h * 0.035f))
        // Rear-view mirror.
        drawRoundRect(Color(0xFF0B0C0F), topLeft = Offset(w * 0.44f, h * 0.035f), size = Size(w * 0.12f, h * 0.06f), cornerRadius = CornerRadius(h * 0.02f))
        drawRoundRect(pal.skyLow.copy(alpha = 0.55f), topLeft = Offset(w * 0.447f, h * 0.043f), size = Size(w * 0.106f, h * 0.044f), cornerRadius = CornerRadius(h * 0.015f))
    }

    // ---- Small helpers ----

    private fun Color.copyLight(l: Float) = Color(red * (0.4f + 0.6f * l), green * (0.4f + 0.6f * l), blue * (0.4f + 0.6f * l), alpha)
}

internal fun Color.darker(f: Float) = Color(red * f, green * f, blue * f, alpha)
internal fun Color.lighter(f: Float) = Color(red + (1 - red) * f, green + (1 - green) * f, blue + (1 - blue) * f, alpha)
