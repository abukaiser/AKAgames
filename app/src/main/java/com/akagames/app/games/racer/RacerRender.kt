package com.akagames.app.games.racer

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.lerp
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin

/**
 * Highway Dash's 3D view: the 2D simulation in [RacerRules] seen through a camera, either from the
 * driver's seat or from behind the car. Everything is drawn with flat shapes and perspective, far
 * to near, with haze in the distance.
 *
 * World units are metres: x across the road (0 is the centre line, right is positive), y up from
 * the road, and z along the road, ahead of the centre of your car.
 */
enum class RacerView(val label: String) { Cockpit("COCKPIT"), Chase("CHASE") }

/** Metres per field unit across the road (a lane is 3.5 m) and along it. */
internal const val LAT = 3.5f / RacerRules.LANE_WIDTH
internal const val DZ = 0.3f
/** Metres of road per field unit driven, so the road goes by at the speed on the speedometer. */
internal const val ROAD_SCROLL = 1f / 3.6f / RacerRules.SCROLL
/** The road is built from segments this long. */
internal const val SEG = 3f
/** Vehicles and roadside detail are drawn this far ahead; the bare road runs on to [ROAD_DIST]. */
internal const val DRAW_DIST = 150f
internal const val ROAD_DIST = 270f
/** The field height that puts new traffic at the edge of the view. */
const val VIEW_FIELD_HEIGHT = 520f

/** Half the road (four 3.5 m lanes), the kerb, the gravel and the guardrail, in metres from the centre. */
private const val ROAD_HALF = 7f
private const val KERB = 7.7f
private const val VERGE = 9.6f
private const val RAIL = 9.9f

/** The road runs straight for the first kilometre, then the bends ease in over the next one. */
internal const val STRAIGHT_KM = 1f
internal const val BENDS_IN_KM = 1f

/** How much of the bends the road has at world position [s] metres: 0 at the start, 1 once they are fully in. */
internal fun bendAmount(s: Float): Float {
    val t = ((ruleKm(s) - STRAIGHT_KM) / BENDS_IN_KM).coerceIn(0f, 1f)
    return t * t * (3f - 2f * t)
}

/** The world position, in metres, of [km] kilometres of the run. */
internal fun worldAtKm(km: Float) = km * 1000f / RacerRules.metres(1f) * ROAD_SCROLL

/** The road's bend (1/m) at world position [s] metres, and its heading (the integral) for the far hills. */
internal fun curvature(s: Float) = bendAmount(s) * (0.0013f * sin(s / 210f) + 0.0006f * sin(s / 77f + 1.3f))
internal fun heading(s: Float) = bendAmount(s) * (-0.0013f * 210f * cos(s / 210f) - 0.0006f * 77f * cos(s / 77f + 1.3f))

/** Converts world metres along the road to the rules' kilometres, for the scenery. */
internal fun ruleKm(worldMetres: Float) = RacerRules.metres(worldMetres / ROAD_SCROLL) / 1000f

/** The camera for one frame. */
internal class Camera3D(
    val w: Float,
    val h: Float,
    val x: Float,
    val y: Float,
    val z: Float,
    val horizon: Float,
    val focal: Float,
) {
    fun scale(z: Float) = focal / (z - this.z)
    fun sx(x: Float, z: Float) = w / 2 + (x - this.x) * scale(z)
    fun sy(y: Float, z: Float) = horizon + (this.y - y) * scale(z)
    val near get() = z + 0.35f
}

/** The road's centre line for one frame, bending away from the camera. */
internal class RoadShape(val sPlayer: Float, camZ: Float) {
    val n: Int
    val zs: FloatArray
    val xs: FloatArray

    init {
        val count = ((ROAD_DIST - camZ) / SEG).toInt() + 3
        zs = FloatArray(count)
        xs = FloatArray(count)
        var z = camZ + 0.35f
        var x = 0f
        var dx = 0f
        var i = 0
        zs[0] = z
        // Boundaries sit on whole segments of the world, so the stripes move with the road.
        var k = floor((sPlayer + z) / SEG).toInt() + 1
        while (i < count - 1) {
            val next = k * SEG - sPlayer
            val step = next - z
            dx += curvature(sPlayer + z) * step
            x += dx * step
            i++
            zs[i] = next
            xs[i] = x
            z = next
            k++
            if (next > ROAD_DIST) break
        }
        n = i + 1
    }

    /** The world segment number of the strip from boundary [i] to [i] + 1. */
    fun segment(i: Int) = floor((sPlayer + (zs[i] + zs[i + 1]) / 2) / SEG).toInt()

    fun offset(z: Float): Float {
        if (z <= zs[0]) return xs[0]
        for (i in 1 until n) if (zs[i] >= z) {
            val t = (z - zs[i - 1]) / (zs[i] - zs[i - 1])
            return xs[i - 1] + (xs[i] - xs[i - 1]) * t
        }
        return xs[n - 1]
    }
}

/** How much haze covers something [z] metres ahead (0 to 0.92). */
internal fun fog(z: Float): Float {
    val t = ((z - 25f) / (ROAD_DIST - 25f)).coerceIn(0f, 1f)
    return (t * (2f - t)).coerceAtMost(1f) * 0.92f
}

internal fun hazed(c: Color, haze: Color, z: Float) = lerp(c, haze.copy(alpha = c.alpha), fog(z))

private fun hash(k: Int, salt: Int): Int {
    var h = k * 374761393 + salt * 668265263
    h = (h xor (h ushr 13)) * 1274126177
    return h xor (h ushr 16)
}

private fun DrawScope.poly(color: Color, vararg pts: Float) {
    val p = Path()
    p.moveTo(pts[0], pts[1])
    var i = 2
    while (i < pts.size) { p.lineTo(pts[i], pts[i + 1]); i += 2 }
    p.close()
    drawPath(p, color)
}

/** Everything the world view needs to know about the frame. */
internal class Frame(
    val state: RacerState,
    val cam: Camera3D,
    val road: RoadShape,
    val palette: ScenePalette,
    val view: RacerView,
    val car: RacerCar,
)

internal fun buildFrame(state: RacerState, view: RacerView, car: RacerCar, w: Float, h: Float, camLat: Float): Frame {
    val landscape = w >= h
    // The view widens a little at high speed, which makes it feel faster.
    val kick = 1f - 0.16f * ((state.speed - 90f) / 190f).coerceIn(0f, 1f)
    val focal = (if (landscape) w * 0.6f else w * 0.95f) * kick
    val playerLat = (state.playerX - RacerRules.CENTER_LINE) * LAT
    val cam = when (view) {
        RacerView.Cockpit -> Camera3D(w, h, playerLat - 0.36f, 1.17f, 0.15f, h * (if (landscape) 0.43f else 0.40f), focal)
        RacerView.Chase -> Camera3D(w, h, camLat, 2.35f, -8.2f, h * (if (landscape) 0.37f else 0.42f), focal)
    }
    val s = state.distance * ROAD_SCROLL
    return Frame(state, cam, RoadShape(s, cam.z), RoadScene.paletteAt(state.kilometres), view, car)
}

/** The whole world: sky, hills, road, roadside and traffic, and your car in the chase view. */
internal fun DrawScope.drawWorld(f: Frame) {
    drawSky(f)
    drawGround(f)
    drawRoadSurface(f)
    drawRoadsideAndTraffic(f)
    drawSpeedStreaks(f)
}

/** Faint streaks rushing past at the sides when you go really fast. */
internal fun DrawScope.drawSpeedStreaks(f: Frame) {
    val st = f.state
    val strength = ((st.speed - 150f) / 110f).coerceIn(0f, 1f) * (if (st.gas) 1f else 0.5f)
    if (strength <= 0f || st.status != RacerStatus.Running) return
    val c = Offset(size.width / 2, f.cam.horizon)
    val reach = size.width * 0.75f
    for (i in 0 until 18) {
        val h = hash(i, 11)
        val ang = (h.mod(360)).toFloat() * 0.01745f
        val dx = cos(ang)
        val dy = sin(ang)
        // Only the sides and the bottom corners, not across the road ahead.
        if (kotlin.math.abs(dx) < 0.55f) continue
        val t = ((st.time * (1.6f + (h ushr 9).mod(10) * 0.12f) + (h ushr 4).mod(100) / 100f) % 1f)
        val r0 = reach * (0.25f + t * 0.8f)
        val r1 = r0 + reach * (0.08f + t * 0.18f)
        drawLine(
            Color.White.copy(alpha = 0.32f * strength * t),
            Offset(c.x + dx * r0, c.y + dy * r0 * 0.6f), Offset(c.x + dx * r1, c.y + dy * r1 * 0.6f),
            strokeWidth = 1.5f + t * 3f,
        )
    }
}

// ---------------------------------------------------------------- sky and hills

private fun DrawScope.drawSky(f: Frame) {
    val pal = f.palette
    val hz = f.cam.horizon
    drawRect(Brush.verticalGradient(0f to pal.skyTop, 1f to pal.skyLow, startY = 0f, endY = hz), size = Size(size.width, hz + 2f))
    val turn = heading(f.road.sPlayer) * f.cam.focal
    // The sun, low and orange at dusk.
    val sunX = (size.width * 0.72f - turn * 0.5f).mod(size.width * 2f) - size.width * 0.25f
    if (pal.dusk > 0.5f) {
        val r = size.height * 0.09f
        drawCircle(Brush.radialGradient(listOf(Color(0x66FFB37A), Color.Transparent), Offset(sunX, hz - r * 0.4f), r * 4f), r * 4f, Offset(sunX, hz - r * 0.4f))
        drawCircle(Color(0xFFFFC48A), r, Offset(sunX, hz - r * 0.4f))
    } else {
        val r = size.height * 0.05f
        val c = Offset(sunX, hz * 0.28f)
        drawCircle(Brush.radialGradient(listOf(Color(0x88FFFFFF), Color(0x00FFFFFF)), c, r * 5f), r * 5f, c)
        drawCircle(Color(0xFFFFFBEA), r, c)
    }
    // A few soft clouds.
    val cloud = if (pal.dusk > 0.5f) Color(0x55F6B6A0) else Color(0xCCFFFFFF)
    for (i in 0 until 5) {
        val span = size.width * 1.6f
        val cx = ((i * 0.37f + 0.1f) * span - turn * 0.6f - f.state.time * 4f).mod(span) - size.width * 0.3f
        val cy = hz * (0.18f + (i % 3) * 0.17f)
        val r = size.height * (0.035f + (i % 2) * 0.02f)
        drawOval(cloud, Offset(cx - r * 2.4f, cy - r * 0.5f), Size(r * 4.8f, r * 1.1f))
        drawOval(cloud, Offset(cx - r * 1.2f, cy - r * 1.05f), Size(r * 2.2f, r * 1.4f))
        drawOval(cloud, Offset(cx - r * 0.1f, cy - r * 0.8f), Size(r * 1.8f, r * 1.1f))
    }
    val scene = RoadScene.at(f.state.kilometres)
    if (scene == RoadScene.City) drawSkyline(f, turn) else {
        drawHills(f, turn * 0.7f, pal.farHills, 0.11f, 1)
        drawHills(f, turn, lerp(pal.nearHills, pal.haze, 0.35f), 0.065f, 2)
    }
}

private fun DrawScope.drawHills(f: Frame, turn: Float, color: Color, height: Float, seed: Int) {
    val hz = f.cam.horizon
    val p = Path()
    p.moveTo(0f, hz + 1f)
    val step = size.width / 48f
    var x = 0f
    val scene = RoadScene.at(f.state.kilometres)
    while (x <= size.width + step) {
        val a = (x + turn) / size.width * 6.283f
        var v = 0.55f + 0.3f * sin(a * 1.0f + seed) + 0.18f * sin(a * 2.7f + seed * 2f) + 0.1f * sin(a * 6.1f + seed)
        if (scene == RoadScene.Desert) v = if (sin(a * 1.6f + seed) > 0.2f) 0.75f + 0.05f * sin(a * 9f) else 0.25f + 0.1f * sin(a * 3f)
        p.lineTo(x, hz - v.coerceAtLeast(0.05f) * size.height * height * 2.2f)
        x += step
    }
    p.lineTo(size.width, hz + 1f)
    p.close()
    drawPath(p, color)
    if (scene == RoadScene.Snow && seed == 1) {
        // Snow on the far peaks: a lighter band along the top.
        drawPath(p, Brush.verticalGradient(listOf(Color(0xCCFFFFFF), Color(0x00FFFFFF)), startY = hz - size.height * height * 2.2f, endY = hz - size.height * height * 0.9f))
    }
}

private fun DrawScope.drawSkyline(f: Frame, turn: Float) {
    val hz = f.cam.horizon
    val pal = f.palette
    val w = size.width / 26f
    val first = floor(turn / w).toInt()
    for (i in first - 1..first + 28) {
        val x = i * w - turn
        val hh = (0.06f + (hash(i, 3).mod(100)) / 100f * 0.16f) * size.height
        val bw = w * (0.7f + (hash(i, 5).mod(30)) / 100f)
        drawRect(pal.farHills, Offset(x, hz - hh), Size(bw, hh + 1f))
        // Lit windows.
        val rows = (hh / (size.height * 0.018f)).toInt()
        for (r in 1 until rows) for (c in 0 until 3) {
            if (hash(i * 31 + r, c).mod(5) < 2) drawRect(Color(0xAAFFD38A), Offset(x + bw * (0.18f + c * 0.26f), hz - hh + r * size.height * 0.018f), Size(bw * 0.1f, size.height * 0.007f))
        }
    }
}

// ---------------------------------------------------------------- the road

private fun DrawScope.drawGround(f: Frame) {
    val pal = f.palette
    val cam = f.cam
    val nearY = size.height
    drawRect(
        Brush.verticalGradient(0f to pal.haze, 0.06f to lerp(pal.ground, pal.haze, 0.6f), 0.35f to pal.ground, 1f to pal.ground, startY = cam.horizon, endY = nearY),
        topLeft = Offset(0f, cam.horizon),
        size = Size(size.width, size.height - cam.horizon),
    )
    // Darker stripes across the fields, one every other segment, so you can feel the speed.
    val road = f.road
    for (i in 0 until road.n - 1) {
        val z0 = road.zs[i]
        if (z0 > DRAW_DIST) break
        if (road.segment(i).mod(2) != 0) continue
        val z1 = road.zs[i + 1]
        val y0 = cam.sy(0f, z0)
        val y1 = cam.sy(0f, z1)
        drawRect(hazed(pal.groundStripe, pal.haze, z0), Offset(0f, y1), Size(size.width, y0 - y1 + 0.5f))
    }
}

/** A band of road from [a] to [b] metres across, along the whole road, hazed with distance. */
private fun DrawScope.band(f: Frame, a: Float, b: Float, color: Color, maxZ: Float = ROAD_DIST) {
    val road = f.road
    val cam = f.cam
    val p = Path()
    var last = 0
    p.moveTo(cam.sx(road.xs[0] + a, road.zs[0]), cam.sy(0f, road.zs[0]))
    for (i in 1 until road.n) {
        if (road.zs[i] > maxZ) break
        p.lineTo(cam.sx(road.xs[i] + a, road.zs[i]), cam.sy(0f, road.zs[i]))
        last = i
    }
    for (i in last downTo 0) p.lineTo(cam.sx(road.xs[i] + b, road.zs[i]), cam.sy(0f, road.zs[i]))
    p.close()
    val pal = f.palette
    val yFar = cam.sy(0f, road.zs[last])
    val yNear = size.height
    fun stop(z: Float) = ((cam.sy(0f, z) - yFar) / (yNear - yFar)).coerceIn(0f, 1f)
    drawPath(
        p,
        Brush.verticalGradient(
            0f to hazed(color, pal.haze, road.zs[last]),
            stop(120f) to hazed(color, pal.haze, 120f),
            stop(60f) to hazed(color, pal.haze, 60f),
            stop(25f) to color,
            1f to color,
            startY = yFar,
            endY = yNear,
        ),
    )
}

/** One segment's piece of a band from [a] to [b] metres across. */
private fun DrawScope.piece(f: Frame, i: Int, a: Float, b: Float, color: Color) {
    val road = f.road
    val cam = f.cam
    val z0 = road.zs[i]
    val z1 = road.zs[i + 1]
    val x0 = road.xs[i]
    val x1 = road.xs[i + 1]
    poly(
        hazed(color, f.palette.haze, z0),
        cam.sx(x0 + a, z0), cam.sy(0f, z0), cam.sx(x0 + b, z0), cam.sy(0f, z0),
        cam.sx(x1 + b, z1), cam.sy(0f, z1), cam.sx(x1 + a, z1), cam.sy(0f, z1),
    )
}

private fun DrawScope.drawRoadSurface(f: Frame) {
    val pal = f.palette
    val city = RoadScene.at(f.state.kilometres) == RoadScene.City
    val kerbLight = if (city) Color(0xFFB9BCC2) else Color(0xFFEDEDED)
    val kerbDark = if (city) Color(0xFF8C9097) else Color(0xFFC8352E)
    band(f, -VERGE, -KERB, pal.verge)
    band(f, KERB, VERGE, pal.verge)
    band(f, -KERB, -ROAD_HALF + 0.05f, kerbLight)
    band(f, ROAD_HALF - 0.05f, KERB, kerbLight)
    band(f, -ROAD_HALF, ROAD_HALF, pal.asphalt)
    // Solid edge lines, and a double yellow line down the middle of a two-way road.
    val line = Color(0xFFE9ECEF)
    band(f, -ROAD_HALF + 0.25f, -ROAD_HALF + 0.42f, line, DRAW_DIST + 60f)
    band(f, ROAD_HALF - 0.42f, ROAD_HALF - 0.25f, line, DRAW_DIST + 60f)
    val twoWay = f.state.mode == RoadMode.TwoWay
    if (twoWay) {
        val yellow = Color(0xFFF2C230)
        band(f, -0.3f, -0.14f, yellow, DRAW_DIST + 60f)
        band(f, 0.14f, 0.3f, yellow, DRAW_DIST + 60f)
    }
    val road = f.road
    for (lane in 0 until 4) {
        // Worn tyre tracks in each lane, a shade darker.
        val c = -ROAD_HALF + 3.5f * lane + 1.75f
        band(f, c - 1.05f, c - 0.6f, pal.asphalt.darker(0.96f), DRAW_DIST)
        band(f, c + 0.6f, c + 1.05f, pal.asphalt.darker(0.96f), DRAW_DIST)
    }
    for (i in 0 until road.n - 1) {
        if (road.zs[i] > DRAW_DIST) break
        val k = road.segment(i)
        // Red and white kerbs.
        if (k.mod(2) == 0) {
            piece(f, i, -KERB, -ROAD_HALF + 0.05f, kerbDark)
            piece(f, i, ROAD_HALF - 0.05f, KERB, kerbDark)
        }
        // Lane dashes: 3 m of paint, 6 m of gap.
        if (k.mod(3) == 0) for (x in if (twoWay) listOf(-3.5f, 3.5f) else listOf(-3.5f, 0f, 3.5f)) {
            piece(f, i, x - 0.08f, x + 0.08f, line)
        }
    }
}

// ---------------------------------------------------------------- roadside and traffic, far to near

private fun DrawScope.drawRoadsideAndTraffic(f: Frame) {
    val road = f.road
    val cam = f.cam
    val state = f.state
    // Traffic, by depth.
    data class Item(val z: Float, val draw: () -> Unit)
    val items = ArrayList<Item>(64)
    val py = state.playerY
    for (v in state.vehicles) {
        val z = (py - v.y) * DZ
        val len = visualLength(v.kind)
        val zNear = z - len / 2
        if (z + len / 2 < cam.near || zNear > DRAW_DIST) continue
        items += Item(zNear) { drawVehicle3D(f, v, z, len) }
    }
    if (f.view == RacerView.Chase) items += Item(-PLAYER_VISUAL_LENGTH / 2) { drawPlayerChase(f) }

    // Roadside things and guardrails, one segment at a time, from the far end.
    var last = 0
    for (i in 0 until road.n - 1) { if (road.zs[i] > DRAW_DIST) break; last = i }
    val city = RoadScene.at(state.kilometres) == RoadScene.City
    items.sortByDescending { it.z }
    var next = 0
    for (i in last downTo 0) {
        val z0 = road.zs[i]
        // Traffic further away than this segment goes first.
        while (next < items.size && items[next].z >= z0) { items[next].draw(); next++ }
        val k = road.segment(i)
        val km = ruleKm(k * SEG)
        val scene = RoadScene.at(km)
        drawRoadside(f, i, k, scene)
        if (scene != RoadScene.City && !city) drawRail(f, i, k)
    }
    while (next < items.size) { items[next].draw(); next++ }
}

/** Grey guardrails on both sides, with a post every other segment. */
private fun DrawScope.drawRail(f: Frame, i: Int, k: Int) {
    val road = f.road
    val cam = f.cam
    val z0 = road.zs[i]
    val z1 = road.zs[i + 1]
    val hz = f.palette.haze
    val railFace = hazed(Color(0xFFB7BEC7), hz, z0)
    val railDark = hazed(Color(0xFF7D858F), hz, z0)
    for (side in listOf(-1f, 1f)) {
        val x0 = road.xs[i] + side * RAIL
        val x1 = road.xs[i + 1] + side * RAIL
        if (k.mod(2) == 0) {
            val px = cam.sx(x0, z0)
            val s = cam.scale(z0)
            drawRect(railDark, Offset(px - 0.06f * s, cam.sy(0.75f, z0)), Size(0.12f * s + 0.5f, 0.75f * s))
        }
        poly(
            railFace,
            cam.sx(x0, z0), cam.sy(0.78f, z0), cam.sx(x1, z1), cam.sy(0.78f, z1),
            cam.sx(x1, z1), cam.sy(0.5f, z1), cam.sx(x0, z0), cam.sy(0.5f, z0),
        )
        poly(
            railDark,
            cam.sx(x0, z0), cam.sy(0.6f, z0), cam.sx(x1, z1), cam.sy(0.6f, z1),
            cam.sx(x1, z1), cam.sy(0.56f, z1), cam.sx(x0, z0), cam.sy(0.56f, z0),
        )
    }
}

private fun DrawScope.drawRoadside(f: Frame, i: Int, k: Int, scene: RoadScene) {
    val road = f.road
    val z = road.zs[i]
    if (z < f.cam.near + 0.5f) return
    val x = road.xs[i]
    for (side in listOf(-1, 1)) {
        val h = hash(k, side + 7)
        when (scene) {
            RoadScene.City -> {
                if (k.mod(4) == 0) drawLamp(f, x + side * 8.6f, z, side)
                if (k.mod(6) == (if (side < 0) 0 else 3)) drawBuilding(f, x + side * (13f + (h.mod(6))), z, side, h)
            }
            else -> {
                if (h.mod(3) != 0) continue
                val dist = 12f + (h ushr 3).mod(26)
                val kind = (h ushr 9).mod(10)
                val lat = x + side * dist
                when (scene) {
                    RoadScene.Country -> if (kind < 6) drawTree(f, lat, z, h) else if (kind < 9) drawPine(f, lat, z, h, false) else drawBush(f, lat, z)
                    RoadScene.Snow -> if (kind < 8) drawPine(f, lat, z, h, true) else drawRock(f, lat, z, h, true)
                    else -> if (kind < 5) drawCactus(f, lat, z, h) else if (kind < 8) drawRock(f, lat, z, h, false) else drawBush(f, lat, z)
                }
            }
        }
    }
}

private fun DrawScope.drawTree(f: Frame, x: Float, z: Float, h: Int) {
    val cam = f.cam
    val s = cam.scale(z)
    val bx = cam.sx(x, z)
    val by = cam.sy(0f, z)
    val tall = 6f + (h ushr 5).mod(4)
    val hz = f.palette.haze
    drawRect(hazed(Color(0xFF5A3F2B), hz, z), Offset(bx - 0.18f * s, by - tall * 0.45f * s), Size(0.36f * s, tall * 0.45f * s))
    val leaf = hazed(Color(0xFF3F7A2E), hz, z)
    val leafLight = hazed(Color(0xFF58973F), hz, z)
    val r = tall * 0.3f * s
    drawCircle(leaf, r, Offset(bx, by - tall * 0.62f * s))
    drawCircle(leaf, r * 0.8f, Offset(bx - r * 0.7f, by - tall * 0.45f * s))
    drawCircle(leaf, r * 0.8f, Offset(bx + r * 0.7f, by - tall * 0.47f * s))
    drawCircle(leafLight, r * 0.5f, Offset(bx - r * 0.25f, by - tall * 0.72f * s))
}

private fun DrawScope.drawPine(f: Frame, x: Float, z: Float, h: Int, snow: Boolean) {
    val cam = f.cam
    val s = cam.scale(z)
    val bx = cam.sx(x, z)
    val by = cam.sy(0f, z)
    val tall = 7f + (h ushr 5).mod(5)
    val hz = f.palette.haze
    drawRect(hazed(Color(0xFF4A3424), hz, z), Offset(bx - 0.15f * s, by - 1.2f * s), Size(0.3f * s, 1.2f * s))
    val green = hazed(Color(0xFF24563A), hz, z)
    val white = hazed(Color(0xFFF4F7FA), hz, z)
    for (t in 0 until 3) {
        val base = by - (0.8f + t * tall * 0.24f) * s
        val wHalf = (1.9f - t * 0.5f) * s
        val top = base - tall * 0.42f * s
        poly(green, bx - wHalf, base, bx + wHalf, base, bx, top)
        if (snow) poly(white, bx - wHalf * 0.45f, top + (base - top) * 0.55f, bx + wHalf * 0.45f, top + (base - top) * 0.55f, bx, top)
    }
}

private fun DrawScope.drawBush(f: Frame, x: Float, z: Float) {
    val cam = f.cam
    val s = cam.scale(z)
    val c = hazed(if (RoadScene.at(f.state.kilometres) == RoadScene.Desert) Color(0xFF9A8B55) else Color(0xFF497F35), f.palette.haze, z)
    drawOval(c, Offset(cam.sx(x, z) - 1.2f * s, cam.sy(1.0f, z)), Size(2.4f * s, 1.0f * s))
}

private fun DrawScope.drawRock(f: Frame, x: Float, z: Float, h: Int, snow: Boolean) {
    val cam = f.cam
    val s = cam.scale(z)
    val bx = cam.sx(x, z)
    val by = cam.sy(0f, z)
    val r = (1f + (h ushr 4).mod(3)) * s
    val hz = f.palette.haze
    poly(hazed(Color(0xFF8B7D6B), hz, z), bx - r * 1.3f, by, bx - r, by - r * 0.8f, bx - r * 0.1f, by - r * 1.2f, bx + r * 0.9f, by - r * 0.7f, bx + r * 1.3f, by)
    poly(hazed(if (snow) Color(0xFFF4F7FA) else Color(0xFFA6977F), hz, z), bx - r, by - r * 0.8f, bx - r * 0.1f, by - r * 1.2f, bx + r * 0.9f, by - r * 0.7f, bx, by - r * 0.75f)
}

private fun DrawScope.drawCactus(f: Frame, x: Float, z: Float, h: Int) {
    val cam = f.cam
    val s = cam.scale(z)
    val bx = cam.sx(x, z)
    val by = cam.sy(0f, z)
    val tall = (3.5f + (h ushr 5).mod(3)) * s
    val c = hazed(Color(0xFF4E7A3A), f.palette.haze, z)
    val w = 0.5f * s
    val cr = androidx.compose.ui.geometry.CornerRadius(w / 2)
    drawRoundRect(c, Offset(bx - w / 2, by - tall), Size(w, tall), cr)
    drawRoundRect(c, Offset(bx - w * 2.2f, by - tall * 0.75f), Size(w * 0.8f, tall * 0.35f), cr)
    drawRect(c, Offset(bx - w * 2.2f, by - tall * 0.45f), Size(w * 1.8f, w * 0.7f))
    drawRoundRect(c, Offset(bx + w * 1.4f, by - tall * 0.85f), Size(w * 0.8f, tall * 0.4f), cr)
    drawRect(c, Offset(bx + w * 0.4f, by - tall * 0.5f), Size(w * 1.4f, w * 0.7f))
}

private fun DrawScope.drawLamp(f: Frame, x: Float, z: Float, side: Int) {
    val cam = f.cam
    val s = cam.scale(z)
    val bx = cam.sx(x, z)
    val pole = hazed(Color(0xFF3A3D44), f.palette.haze, z)
    val top = cam.sy(8f, z)
    drawRect(pole, Offset(bx - 0.1f * s, top), Size(0.2f * s + 0.5f, cam.sy(0f, z) - top))
    val armEnd = cam.sx(x - side * 1.8f, z)
    drawLine(pole, Offset(bx, top), Offset(armEnd, top), strokeWidth = 0.16f * s + 0.5f)
    val glow = Offset(armEnd, top + 0.15f * s)
    drawCircle(Brush.radialGradient(listOf(Color(0x88FFD89A), Color.Transparent), glow, 1.6f * s + 1f), 1.6f * s + 1f, glow)
    drawCircle(Color(0xFFFFF1CF), 0.22f * s + 0.5f, glow)
}

/** A city block: a tall box with rows of windows on the face towards the road. */
private fun DrawScope.drawBuilding(f: Frame, x: Float, z: Float, side: Int, h: Int) {
    val cam = f.cam
    val hz = f.palette.haze
    val tall = 14f + (h ushr 4).mod(28)
    val depth = 14f
    val len = 13f + (h ushr 8).mod(8)
    val inner = x
    val outer = x + side * depth
    val z1 = z + len
    val base = listOf(Color(0xFF6B6F7A), Color(0xFF8A7B6E), Color(0xFF55606E), Color(0xFF7A6A78))[(h ushr 12).mod(4)]
    // The face towards the road (seen at an angle), then the end facing you.
    val faceC = hazed(base.darker(0.72f), hz, z)
    poly(
        faceC,
        cam.sx(inner, z), cam.sy(0f, z), cam.sx(inner, z1), cam.sy(0f, z1),
        cam.sx(inner, z1), cam.sy(tall, z1), cam.sx(inner, z), cam.sy(tall, z),
    )
    val lit = hazed(Color(0xFFFFCF7A), hz, z)
    val dark = hazed(Color(0xFF2C3140), hz, z)
    var y = 3f
    while (y < tall - 1.5f) {
        poly(
            if (hash(h, y.toInt()).mod(3) == 0) lit else dark,
            cam.sx(inner, z + 1f), cam.sy(y, z + 1f), cam.sx(inner, z1 - 1f), cam.sy(y, z1 - 1f),
            cam.sx(inner, z1 - 1f), cam.sy(y + 1.3f, z1 - 1f), cam.sx(inner, z + 1f), cam.sy(y + 1.3f, z + 1f),
        )
        y += 3.2f
    }
    val l = min(cam.sx(inner, z), cam.sx(outer, z))
    val r = max(cam.sx(inner, z), cam.sx(outer, z))
    val top = cam.sy(tall, z)
    drawRect(hazed(base, hz, z), Offset(l, top), Size(r - l, cam.sy(0f, z) - top))
    val s = cam.scale(z)
    var wy = 3f
    while (wy < tall - 1.5f) {
        var wx = 1.2f
        while (wx < depth - 1.5f) {
            val lx = cam.sx(inner + side * wx, z)
            drawRect(if (hash(h + wx.toInt(), wy.toInt()).mod(3) == 0) lit else dark, Offset(min(lx, lx + side * 1.4f * s), cam.sy(wy + 1.3f, z)), Size(1.4f * s, 1.3f * s))
            wx += 2.6f
        }
        wy += 3.2f
    }
}

// ---------------------------------------------------------------- vehicles

internal const val PLAYER_VISUAL_LENGTH = 4.6f

internal fun visualLength(kind: VehicleKind) = when (kind) {
    VehicleKind.Car -> 4.6f
    VehicleKind.Van -> 5.4f
    VehicleKind.Truck -> 8.4f
    VehicleKind.Bus -> 9.3f
}

/**
 * Draws a box from [x0] to [x1] across, [y0] to [y1] up and [z0] to [z1] along, showing the sides
 * the camera can see. Returns the near face's rectangle on screen (left, top, right, bottom).
 */
internal fun DrawScope.box(
    cam: Camera3D, x0: Float, x1: Float, y0: Float, y1: Float, z0In: Float, z1: Float,
    near: Color, side: Color, top: Color,
): FloatArray? {
    val z0 = max(z0In, cam.near)
    if (z1 <= z0) return null
    if (cam.x > x1) poly(side, cam.sx(x1, z0), cam.sy(y0, z0), cam.sx(x1, z1), cam.sy(y0, z1), cam.sx(x1, z1), cam.sy(y1, z1), cam.sx(x1, z0), cam.sy(y1, z0))
    if (cam.x < x0) poly(side, cam.sx(x0, z0), cam.sy(y0, z0), cam.sx(x0, z1), cam.sy(y0, z1), cam.sx(x0, z1), cam.sy(y1, z1), cam.sx(x0, z0), cam.sy(y1, z0))
    if (cam.y > y1) poly(top, cam.sx(x0, z0), cam.sy(y1, z0), cam.sx(x1, z0), cam.sy(y1, z0), cam.sx(x1, z1), cam.sy(y1, z1), cam.sx(x0, z1), cam.sy(y1, z1))
    val l = cam.sx(x0, z0)
    val r = cam.sx(x1, z0)
    val t = cam.sy(y1, z0)
    val b = cam.sy(y0, z0)
    drawRect(near, Offset(l, t), Size(r - l, b - t))
    return floatArrayOf(l, t, r, b)
}

/** A rectangle on a box's near face, in fractions of the face (0..1 across, 0..1 down). */
private fun DrawScope.onFace(face: FloatArray, fx0: Float, fy0: Float, fx1: Float, fy1: Float, color: Color) {
    val w = face[2] - face[0]
    val h = face[3] - face[1]
    drawRect(color, Offset(face[0] + w * fx0, face[1] + h * fy0), Size(w * (fx1 - fx0), h * (fy1 - fy0)))
}

private fun DrawScope.glow(center: Offset, radius: Float, color: Color) {
    if (radius < 1f) return
    drawCircle(Brush.radialGradient(listOf(color, color.copy(alpha = 0f)), center, radius), radius, center)
}

private fun DrawScope.shadow(cam: Camera3D, x0: Float, x1: Float, z0: Float, z1: Float, alpha: Float) {
    val a = max(z0, cam.near)
    if (z1 <= a) return
    poly(
        Color.Black.copy(alpha = alpha),
        cam.sx(x0, a), cam.sy(0f, a), cam.sx(x1, a), cam.sy(0f, a),
        cam.sx(x1, z1), cam.sy(0f, z1), cam.sx(x0, z1), cam.sy(0f, z1),
    )
}

/** Paint shaded for the face it is on: [lightness] 1 for the face towards you. */
private fun shade(c: Color, lightness: Float, f: Frame, z: Float) =
    hazed(c.darker(lightness * (1f - f.palette.dusk * 0.35f)), f.palette.haze, z)

private fun DrawScope.drawVehicle3D(f: Frame, v: Vehicle, zc: Float, len: Float) {
    val cam = f.cam
    val zNear = zc - len / 2
    val zFar = zc + len / 2
    val off = f.road.offset(zc)
    val cx = (v.x - RacerRules.CENTER_LINE) * LAT + off
    val paint = TrafficPaints[v.color.mod(TrafficPaints.size)]
    // Far-away traffic fades in out of the haze.
    val fade = ((DRAW_DIST - zNear) / 15f).coerceIn(0f, 1f)
    if (fade <= 0f) return
    val blink = v.targetLane >= 0 && ((f.state.time * 3f).toInt() % 2 == 0)
    val blinkRight = v.targetLane > v.lane
    when (v.kind) {
        VehicleKind.Car -> drawCarBody(f, cx, 1.86f, zNear, zFar, paint, front = v.oncoming, fade = fade, blink = if (blink) (if (blinkRight != v.oncoming) 1 else -1) else 0, braking = false, style = null)
        VehicleKind.Van -> drawVan(f, cx, zNear, zFar, paint, v.oncoming, fade, blink, blinkRight)
        VehicleKind.Truck -> drawTruck(f, cx, zNear, zFar, paint, v.oncoming, fade)
        VehicleKind.Bus -> drawBus(f, cx, zNear, zFar, paint, v.oncoming, fade)
    }
}

/** Light falls from above, a little from behind and to the left. */
private val LightX = -0.33f
private val LightY = 0.82f
private val LightZ = -0.47f

/**
 * Draws the faces of a convex shape that face the camera, each lit by how it faces the light.
 * Faces are flat lists of x, y, z; [cx], [cy], [cz] is a point inside the shape.
 */
private fun DrawScope.drawConvex(f: Frame, faces: List<FloatArray>, cx: Float, cy: Float, cz: Float, minZ: Float, color: (Int, Float) -> Color) {
    val cam = f.cam
    for ((index, p) in faces.withIndex()) {
        val ux = p[3] - p[0]; val uy = p[4] - p[1]; val uz = p[5] - p[2]
        val vx = p[6] - p[0]; val vy = p[7] - p[1]; val vz = p[8] - p[2]
        var nx = uy * vz - uz * vy
        var ny = uz * vx - ux * vz
        var nz = ux * vy - uy * vx
        val count = p.size / 3
        var mx = 0f; var my = 0f; var mz = 0f
        for (k in 0 until count) { mx += p[k * 3]; my += p[k * 3 + 1]; mz += p[k * 3 + 2] }
        mx /= count; my /= count; mz /= count
        if (nx * (mx - cx) + ny * (my - cy) + nz * (mz - cz) < 0f) { nx = -nx; ny = -ny; nz = -nz }
        if (nx * (cam.x - mx) + ny * (cam.y - my) + nz * (cam.z - mz) <= 0f) continue
        val len = kotlin.math.sqrt(nx * nx + ny * ny + nz * nz).coerceAtLeast(1e-6f)
        val light = 0.62f + 0.38f * ((nx * LightX + ny * LightY + nz * LightZ) / len).coerceAtLeast(0f)
        val path = Path()
        for (k in 0 until count) {
            val z = max(p[k * 3 + 2], max(cam.near, minZ - 100f))
            val x = cam.sx(p[k * 3], z)
            val y = cam.sy(p[k * 3 + 1], z)
            if (k == 0) path.moveTo(x, y) else path.lineTo(x, y)
        }
        path.close()
        drawPath(path, color(index, light))
    }
}

/**
 * A car: a lower body, a narrower cabin with glass, wheels and lights. [front] shows its front
 * (oncoming traffic) instead of its back. [blink] is -1 or 1 for the indicator on that side.
 */
internal fun DrawScope.drawCarBody(
    f: Frame, cx: Float, width: Float, zNear: Float, zFar: Float, paint: Color, front: Boolean,
    fade: Float, blink: Int, braking: Boolean, style: RacerCar?,
) {
    val cam = f.cam
    val half = width / 2
    val x0 = cx - half
    val x1 = cx + half
    val a = fade
    fun c(col: Color, light: Float) = shade(col, light, f, zNear).copy(alpha = a)
    shadow(cam, x0 - 0.15f, x1 + 0.15f, zNear - 0.25f, zFar + 0.1f, 0.35f * a)
    // Wheels peeking out under the body.
    val tyre = c(Color(0xFF15161A), 1f)
    box(cam, x0 + 0.05f, x0 + 0.33f, 0f, 0.62f, zNear + 0.55f, zNear + 1.2f, tyre, tyre, tyre)
    box(cam, x1 - 0.33f, x1 - 0.05f, 0f, 0.62f, zNear + 0.55f, zNear + 1.2f, tyre, tyre, tyre)
    box(cam, x0 + 0.05f, x0 + 0.33f, 0f, 0.62f, zFar - 1.2f, zFar - 0.55f, tyre, tyre, tyre)
    box(cam, x1 - 0.33f, x1 - 0.05f, 0f, 0.62f, zFar - 1.2f, zFar - 0.55f, tyre, tyre, tyre)
    val low = if (style == RacerCar.Muscle) 0.85f else 0.92f
    val roof = when (style) { RacerCar.Coupe -> 1.28f; RacerCar.Muscle -> 1.33f; RacerCar.Rally -> 1.42f; null -> 1.45f }
    // Body: a box with bevelled top edges.
    val profile = floatArrayOf(-half, 0.32f, half, 0.32f, half, low - 0.2f, half - 0.13f, low, -half + 0.13f, low, -half, low - 0.2f)
    val ring0 = FloatArray(18)
    val ring1 = FloatArray(18)
    for (k in 0 until 6) {
        ring0[k * 3] = cx + profile[k * 2]; ring0[k * 3 + 1] = profile[k * 2 + 1]; ring0[k * 3 + 2] = zNear
        ring1[k * 3] = cx + profile[k * 2]; ring1[k * 3 + 1] = profile[k * 2 + 1]; ring1[k * 3 + 2] = zFar
    }
    val faces = ArrayList<FloatArray>(8)
    faces += ring0
    faces += ring1
    for (k in 1 until 6) {
        val n = (k + 1) % 6
        faces += floatArrayOf(ring0[k * 3], ring0[k * 3 + 1], zNear, ring0[n * 3], ring0[n * 3 + 1], zNear, ring1[n * 3], ring1[n * 3 + 1], zFar, ring1[k * 3], ring1[k * 3 + 1], zFar)
    }
    drawConvex(f, faces, cx, (0.32f + low) / 2, (zNear + zFar) / 2, zNear) { _, light -> c(paint, light) }
    // Cabin: sloping glass all round and a painted roof.
    val bw = half - 0.16f
    val tw = half - 0.36f
    val b0 = zNear + if (front) 1.15f else 0.95f
    val b1 = zFar - if (front) 0.95f else 1.15f
    val t0 = zNear + if (front) 1.75f else 1.55f
    val t1 = zFar - if (front) 1.55f else 1.75f
    val glass = Color(0xFF1C2633).copy(alpha = a)
    val cabin = listOf(
        floatArrayOf(cx - bw, low, b0, cx + bw, low, b0, cx + tw, roof, t0, cx - tw, roof, t0),
        floatArrayOf(cx - bw, low, b1, cx + bw, low, b1, cx + tw, roof, t1, cx - tw, roof, t1),
        floatArrayOf(cx - bw, low, b0, cx - bw, low, b1, cx - tw, roof, t1, cx - tw, roof, t0),
        floatArrayOf(cx + bw, low, b0, cx + bw, low, b1, cx + tw, roof, t1, cx + tw, roof, t0),
        floatArrayOf(cx - tw, roof, t0, cx + tw, roof, t0, cx + tw, roof, t1, cx - tw, roof, t1),
    )
    drawConvex(f, cabin, cx, (low + roof) / 2, (b0 + b1) / 2, zNear) { i, light ->
        when (i) {
            4 -> c(paint.lighter(0.08f), light)
            2, 3 -> c(paint, light)
            else -> lerp(glass, Color(0xFF5A6B80).copy(alpha = a), (light - 0.6f).coerceIn(0f, 0.4f))
        }
    }
    // Side windows inside the pillars.
    for (side in listOf(-1f, 1f)) {
        val x0w = cx + side * bw
        val x1w = cx + side * tw
        if ((side < 0 && cam.x < x0w) || (side > 0 && cam.x > x0w)) {
            val m = 0.12f
            val zs0 = max(b0 + (t0 - b0) * 0.35f + m, cam.near)
            val zs1 = b1 - (b1 - t1) * 0.35f - m
            val zt0 = max(t0 + m, cam.near)
            val zt1 = t1 - m
            if (zs1 > zs0 && zt1 > zt0) poly(
                glass,
                cam.sx(x0w + (x1w - x0w) * 0.12f, zs0), cam.sy(low + 0.05f, zs0), cam.sx(x0w + (x1w - x0w) * 0.12f, zs1), cam.sy(low + 0.05f, zs1),
                cam.sx(x1w - (x1w - x0w) * 0.08f, zt1), cam.sy(roof - 0.05f, zt1), cam.sx(x1w - (x1w - x0w) * 0.08f, zt0), cam.sy(roof - 0.05f, zt0),
            )
        }
    }
    if (zNear < cam.near) return
    val body = floatArrayOf(cam.sx(x0, zNear), cam.sy(low, zNear), cam.sx(x1, zNear), cam.sy(0.32f, zNear))
    if (style == RacerCar.Muscle || style == RacerCar.Rally) {
        // Racing stripes over the roof.
        val st = Color.White.copy(alpha = 0.9f * a)
        for (sx0 in listOf(-0.3f, 0.1f)) poly(
            st, cam.sx(cx + sx0, t0), cam.sy(roof + 0.005f, t0), cam.sx(cx + sx0 + 0.2f, t0), cam.sy(roof + 0.005f, t0),
            cam.sx(cx + sx0 + 0.2f, t1), cam.sy(roof + 0.005f, t1), cam.sx(cx + sx0, t1), cam.sy(roof + 0.005f, t1),
        )
    }
    val dusk = f.palette.dusk
    val w = body[2] - body[0]
    val h = body[3] - body[1]
    // Bumper.
    onFace(body, 0f, 0.78f, 1f, 1f, c(Color(0xFF26282D), 1f))
    if (front) {
        onFace(body, 0.3f, 0.35f, 0.7f, 0.7f, c(Color(0xFF16181C), 1f))
        val lamp = Color(0xFFFFF6D8).copy(alpha = a)
        onFace(body, 0.05f, 0.2f, 0.27f, 0.42f, lamp)
        onFace(body, 0.73f, 0.2f, 0.95f, 0.42f, lamp)
        if (dusk > 0.3f) {
            glow(Offset(body[0] + w * 0.16f, body[1] + h * 0.3f), w * 0.5f, Color(0x99FFF4D0).copy(alpha = 0.6f * a * dusk))
            glow(Offset(body[0] + w * 0.84f, body[1] + h * 0.3f), w * 0.5f, Color(0x99FFF4D0).copy(alpha = 0.6f * a * dusk))
        }
    } else {
        val red = if (braking) Color(0xFFFF2A2A) else Color(0xFFC0161C)
        onFace(body, 0.04f, 0.14f, 0.27f, 0.36f, red.copy(alpha = a))
        onFace(body, 0.73f, 0.14f, 0.96f, 0.36f, red.copy(alpha = a))
        if (braking || dusk > 0.3f) {
            val g = if (braking) 0.85f else 0.5f * dusk
            glow(Offset(body[0] + w * 0.15f, body[1] + h * 0.25f), w * 0.35f, Color(0xFFFF2020).copy(alpha = g * a))
            glow(Offset(body[0] + w * 0.85f, body[1] + h * 0.25f), w * 0.35f, Color(0xFFFF2020).copy(alpha = g * a))
        }
        // Number plate, plain.
        onFace(body, 0.38f, 0.42f, 0.62f, 0.68f, Color(0xFFE9EAE4).copy(alpha = a))
        if (style != null) {
            // Your car: exhausts and, on the coupe and rally car, a spoiler.
            val pipe = Color(0xFF8A8F98).copy(alpha = a)
            drawOval(pipe, Offset(body[0] + w * 0.18f, body[1] + h * 0.84f), Size(w * 0.08f, h * 0.12f))
            drawOval(pipe, Offset(body[0] + w * 0.74f, body[1] + h * 0.84f), Size(w * 0.08f, h * 0.12f))
            if (style != RacerCar.Muscle) {
                val sp = c(paint.darker(0.6f), 1f)
                box(cam, x0 + 0.08f, x1 - 0.08f, low + 0.17f, low + 0.25f, zNear + 0.1f, zNear + 0.45f, sp, sp, c(paint, 0.85f))
                box(cam, x0 + 0.3f, x0 + 0.38f, low, low + 0.17f, zNear + 0.2f, zNear + 0.3f, sp, sp, sp)
                box(cam, x1 - 0.38f, x1 - 0.3f, low, low + 0.17f, zNear + 0.2f, zNear + 0.3f, sp, sp, sp)
            }
            if (style == RacerCar.Muscle || style == RacerCar.Rally) {
                onFace(body, 0.42f, 0f, 0.47f, 0.4f, Color.White.copy(alpha = 0.85f * a))
                onFace(body, 0.53f, 0f, 0.58f, 0.4f, Color.White.copy(alpha = 0.85f * a))
            }
        }
    }
    if (blink != 0) {
        val bx = if (blink < 0) body[0] + w * 0.08f else body[2] - w * 0.08f
        glow(Offset(bx, body[1] + h * 0.3f), w * 0.22f, Color(0xFFFFB020).copy(alpha = a))
    }
}

private fun DrawScope.drawVan(f: Frame, cx: Float, zNear: Float, zFar: Float, paint: Color, front: Boolean, a: Float, blink: Boolean, right: Boolean) {
    val cam = f.cam
    val x0 = cx - 0.98f
    val x1 = cx + 0.98f
    fun c(col: Color, light: Float) = shade(col, light, f, zNear).copy(alpha = a)
    shadow(cam, x0 - 0.15f, x1 + 0.15f, zNear - 0.25f, zFar + 0.1f, 0.35f * a)
    val tyre = c(Color(0xFF15161A), 1f)
    box(cam, x0 + 0.05f, x0 + 0.33f, 0f, 0.66f, zNear + 0.6f, zNear + 1.3f, tyre, tyre, tyre)
    box(cam, x1 - 0.33f, x1 - 0.05f, 0f, 0.66f, zNear + 0.6f, zNear + 1.3f, tyre, tyre, tyre)
    val body = box(cam, x0, x1, 0.33f, 2.05f, zNear, zFar, c(paint, 0.95f), c(paint, 0.72f), c(paint.lighter(0.1f), 1f)) ?: return
    val glass = Color(0xFF1C2633).copy(alpha = a)
    if (front) {
        onFace(body, 0.06f, 0.05f, 0.94f, 0.42f, glass)
        onFace(body, 0.06f, 0.55f, 0.24f, 0.65f, Color(0xFFFFF6D8).copy(alpha = a))
        onFace(body, 0.76f, 0.55f, 0.94f, 0.65f, Color(0xFFFFF6D8).copy(alpha = a))
        onFace(body, 0.3f, 0.55f, 0.7f, 0.72f, c(Color(0xFF16181C), 1f))
    } else {
        onFace(body, 0.1f, 0.08f, 0.46f, 0.36f, glass)
        onFace(body, 0.54f, 0.08f, 0.9f, 0.36f, glass)
        onFace(body, 0.495f, 0f, 0.505f, 0.88f, c(paint.darker(0.6f), 1f))
        onFace(body, 0.02f, 0.5f, 0.1f, 0.75f, Color(0xFFC0161C).copy(alpha = a))
        onFace(body, 0.9f, 0.5f, 0.98f, 0.75f, Color(0xFFC0161C).copy(alpha = a))
    }
    onFace(body, 0f, 0.88f, 1f, 1f, c(Color(0xFF26282D), 1f))
    if (blink) {
        val w = body[2] - body[0]
        val bx = if (right != front) body[2] - w * 0.06f else body[0] + w * 0.06f
        glow(Offset(bx, body[1] + (body[3] - body[1]) * 0.6f), w * 0.2f, Color(0xFFFFB020).copy(alpha = a))
    }
}

private fun DrawScope.drawTruck(f: Frame, cx: Float, zNear: Float, zFar: Float, paint: Color, front: Boolean, a: Float) {
    val cam = f.cam
    val x0 = cx - 1.22f
    val x1 = cx + 1.22f
    fun c(col: Color, light: Float) = shade(col, light, f, zNear).copy(alpha = a)
    shadow(cam, x0 - 0.15f, x1 + 0.15f, zNear - 0.3f, zFar + 0.1f, 0.4f * a)
    val tyre = c(Color(0xFF15161A), 1f)
    val cargo = c(Color(0xFFDDE1E6), 0.95f)
    val cargoSide = c(Color(0xFFDDE1E6), 0.74f)
    val cargoTop = c(Color(0xFFDDE1E6), 1f)
    if (front) {
        // The trailer behind, then the cab in front of it.
        box(cam, x0 + 0.05f, x1 - 0.05f, 0.95f, 3.7f, zNear + 2.4f, zFar, cargo, cargoSide, cargoTop)
        box(cam, x0 + 0.1f, x0 + 0.45f, 0f, 1.0f, zNear + 0.5f, zNear + 1.5f, tyre, tyre, tyre)
        box(cam, x1 - 0.45f, x1 - 0.1f, 0f, 1.0f, zNear + 0.5f, zNear + 1.5f, tyre, tyre, tyre)
        val cab = box(cam, x0 + 0.08f, x1 - 0.08f, 0.45f, 3.0f, zNear, zNear + 2.3f, c(paint, 0.95f), c(paint, 0.72f), c(paint.lighter(0.1f), 1f)) ?: return
        onFace(cab, 0.06f, 0.06f, 0.94f, 0.42f, Color(0xFF1C2633).copy(alpha = a))
        onFace(cab, 0.22f, 0.55f, 0.78f, 0.85f, c(Color(0xFF2A2D33), 1f))
        onFace(cab, 0.04f, 0.72f, 0.18f, 0.82f, Color(0xFFFFF6D8).copy(alpha = a))
        onFace(cab, 0.82f, 0.72f, 0.96f, 0.82f, Color(0xFFFFF6D8).copy(alpha = a))
        onFace(cab, 0f, 0.88f, 1f, 1f, c(Color(0xFF26282D), 1f))
    } else {
        box(cam, x0 + 0.08f, x1 - 0.08f, 0.45f, 3.0f, zFar - 2.3f, zFar, c(paint, 0.95f), c(paint, 0.72f), c(paint.lighter(0.1f), 1f))
        box(cam, x0 + 0.1f, x0 + 0.5f, 0f, 1.0f, zNear + 0.5f, zNear + 1.6f, tyre, tyre, tyre)
        box(cam, x1 - 0.5f, x1 - 0.1f, 0f, 1.0f, zNear + 0.5f, zNear + 1.6f, tyre, tyre, tyre)
        val back = box(cam, x0, x1, 0.95f, 3.7f, zNear, zFar - 2.35f, cargo, cargoSide, cargoTop) ?: return
        // Two doors with their bars, a bumper bar and lights low down.
        onFace(back, 0.495f, 0.02f, 0.505f, 0.98f, c(Color(0xFF8E959F), 1f))
        for (fx in listOf(0.22f, 0.36f, 0.64f, 0.78f)) onFace(back, fx - 0.008f, 0.04f, fx + 0.008f, 0.96f, c(Color(0xFFAAB0B8), 1f))
        val face = back
        val w = face[2] - face[0]
        val ph = (face[3] - face[1]) / 2.75f
        drawRect(c(Color(0xFF2A2D33), 1f), Offset(face[0] + w * 0.05f, face[3]), Size(w * 0.9f, ph * 0.18f))
        drawRect(Color(0xFFC0161C).copy(alpha = a), Offset(face[0] + w * 0.03f, face[3] - ph * 0.22f), Size(w * 0.1f, ph * 0.14f))
        drawRect(Color(0xFFC0161C).copy(alpha = a), Offset(face[2] - w * 0.13f, face[3] - ph * 0.22f), Size(w * 0.1f, ph * 0.14f))
        if (f.palette.dusk > 0.3f) {
            glow(Offset(face[0] + w * 0.08f, face[3] - ph * 0.15f), w * 0.25f, Color(0xFFFF2020).copy(alpha = 0.5f * a))
            glow(Offset(face[2] - w * 0.08f, face[3] - ph * 0.15f), w * 0.25f, Color(0xFFFF2020).copy(alpha = 0.5f * a))
        }
    }
}

private fun DrawScope.drawBus(f: Frame, cx: Float, zNear: Float, zFar: Float, paint: Color, front: Boolean, a: Float) {
    val cam = f.cam
    val x0 = cx - 1.25f
    val x1 = cx + 1.25f
    fun c(col: Color, light: Float) = shade(col, light, f, zNear).copy(alpha = a)
    shadow(cam, x0 - 0.15f, x1 + 0.15f, zNear - 0.3f, zFar + 0.1f, 0.4f * a)
    val tyre = c(Color(0xFF15161A), 1f)
    box(cam, x0 + 0.1f, x0 + 0.45f, 0f, 1.0f, zNear + 1.6f, zNear + 2.6f, tyre, tyre, tyre)
    box(cam, x1 - 0.45f, x1 - 0.1f, 0f, 1.0f, zNear + 1.6f, zNear + 2.6f, tyre, tyre, tyre)
    val glass = Color(0xFF1C2633).copy(alpha = a)
    // The windows along the side you can see.
    val z0 = max(zNear, cam.near)
    val sideX = if (cam.x > x1) x1 else if (cam.x < x0) x0 else Float.NaN
    val body = box(cam, x0, x1, 0.35f, 3.15f, zNear, zFar, c(paint, 0.95f), c(paint, 0.72f), c(paint.lighter(0.1f), 1f)) ?: return
    if (!sideX.isNaN()) poly(
        glass,
        cam.sx(sideX, z0 + 0.3f), cam.sy(1.45f, z0 + 0.3f), cam.sx(sideX, zFar - 0.4f), cam.sy(1.45f, zFar - 0.4f),
        cam.sx(sideX, zFar - 0.4f), cam.sy(2.65f, zFar - 0.4f), cam.sx(sideX, z0 + 0.3f), cam.sy(2.65f, z0 + 0.3f),
    )
    if (front) {
        onFace(body, 0.05f, 0.07f, 0.95f, 0.17f, Color(0xFF111111).copy(alpha = a))
        onFace(body, 0.2f, 0.09f, 0.8f, 0.15f, Color(0xFFFFA726).copy(alpha = a))
        onFace(body, 0.05f, 0.2f, 0.95f, 0.66f, glass)
        onFace(body, 0.05f, 0.74f, 0.2f, 0.82f, Color(0xFFFFF6D8).copy(alpha = a))
        onFace(body, 0.8f, 0.74f, 0.95f, 0.82f, Color(0xFFFFF6D8).copy(alpha = a))
    } else {
        onFace(body, 0.1f, 0.1f, 0.9f, 0.4f, glass)
        onFace(body, 0.22f, 0.55f, 0.78f, 0.8f, c(Color(0xFF3A3D44), 1f))
        for (k in 0 until 5) onFace(body, 0.25f, 0.58f + k * 0.045f, 0.75f, 0.6f + k * 0.045f, c(Color(0xFF1E2025), 1f))
        onFace(body, 0.04f, 0.72f, 0.14f, 0.84f, Color(0xFFC0161C).copy(alpha = a))
        onFace(body, 0.86f, 0.72f, 0.96f, 0.84f, Color(0xFFC0161C).copy(alpha = a))
    }
    onFace(body, 0f, 0.9f, 1f, 1f, c(Color(0xFF26282D), 1f))
}

/** Your car's paint. */
internal fun RacerCar.paint() = when (this) {
    RacerCar.Coupe -> Color(0xFFC8102E)
    RacerCar.Muscle -> Color(0xFF1F2937)
    RacerCar.Rally -> Color(0xFF1D4ED8)
}

/** Your car seen from behind, leaning a little into turns, spinning after a crash. */
private fun DrawScope.drawPlayerChase(f: Frame) {
    val state = f.state
    val cam = f.cam
    val half = PLAYER_VISUAL_LENGTH / 2
    val cx = (state.playerX - RacerRules.CENTER_LINE) * LAT + f.road.offset(0f)
    val pivot = Offset(cam.sx(cx, -half), cam.sy(0f, -half))
    val spin = if (state.isOver) (state.crashAge * 40f).coerceAtMost(24f) else 0f
    rotate(-state.lean * 2.5f + spin, pivot) {
        drawCarBody(f, cx, 1.9f, -half, half, f.car.paint(), front = false, fade = 1f, blink = 0, braking = state.braking, style = f.car)
    }
}

/** A knock that cost a life: a red glow round the edges of the screen that fades in half a second. */
internal fun DrawScope.drawKnock(s: RacerState) {
    if (s.isOver || s.status != RacerStatus.Running) return
    drawKnock(s.hitAge)
}

/** A red flash round the edges of the screen, [hitAge] seconds after a knock. */
internal fun DrawScope.drawKnock(hitAge: Float) {
    val a = (0.55f - hitAge * 1.1f).coerceIn(0f, 0.55f)
    if (a <= 0f) return
    val red = Color(0xFFDC2626)
    drawRect(
        Brush.radialGradient(
            0.45f to Color.Transparent, 1f to red.copy(alpha = a),
            center = Offset(size.width / 2, size.height / 2), radius = max(size.width, size.height) * 0.62f,
        ),
    )
}
