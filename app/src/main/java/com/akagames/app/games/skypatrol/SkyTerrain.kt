package com.akagames.app.games.skypatrol

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Canvas
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.CanvasDrawScope
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.LayoutDirection
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.hypot
import kotlin.math.sin

/**
 * The ground under Sky Patrol, made up as you fly: no two rounds the same. Everything is drawn
 * with vector shapes from a seed and the distance flown, so it can go on for ever and is the same
 * wherever it is asked for: rivers and roads that wind on, fields, forests and villages, dunes,
 * mesas and oases, a harbour city on the coast, islands in the sea, a canyon, snow and frozen
 * lakes, and lava fields.
 *
 * Ground distance [g] counts forward along the ground in field units: a point at distance g is
 * [screenY] = travelled - g down the field, so it slides down the screen as you fly on.
 */
object SkyTerrain {
    /** How fast the ground slides down the field, units a second. */
    const val SPEED = 14f
    /** The ground is drawn and kept in strips this long. */
    const val CHUNK = 40f
    private const val CELL = 20f

    fun travelled(time: Float) = time * SPEED

    /** Where the ground at distance [g] is on the field at [time]. */
    fun screenY(g: Float, time: Float) = travelled(time) - g

    /** A whole-number hash of (a, b, c), spread evenly. */
    fun hash(a: Int, b: Int, c: Int = 0): Int {
        var h = a * 374761393 + b * 668265263 + c * 1274126177
        h = (h xor (h ushr 13)) * 1274126177
        return (h xor (h ushr 16)) and 0x7fffffff
    }

    /** 0..1 from a hash. */
    fun unit(a: Int, b: Int, c: Int = 0) = (hash(a, b, c) % 10007) / 10007f

    // ---------------------------------------------------------------- the lines across the map

    /** The middle of the river (or lava flow) at distance [g]. */
    fun riverX(seed: Int, g: Float): Float {
        val a = (seed % 97) * 0.13f
        return 50f + 26f * sin(g * 0.0105f + a) + 9f * sin(g * 0.029f + a * 2.1f)
    }

    fun riverHalfWidth(seed: Int, g: Float) = 4.2f + 1.4f * sin(g * 0.021f + seed % 31)

    /** The middle of the road at distance [g]. */
    fun roadX(seed: Int, g: Float): Float {
        val a = (seed % 89) * 0.17f + 2f
        return 50f + 34f * sin(g * 0.0072f + a) + 6f * sin(g * 0.023f + a)
    }

    /** The harbour's coast: land to its left, sea to its right. */
    fun coastX(seed: Int, g: Float) = 46f + 14f * sin(g * 0.009f + seed % 13) + 5f * sin(g * 0.037f + seed % 7)

    /** An island's centre and radius in cell (cx, cy), or null where there is none. */
    fun island(seed: Int, cx: Int, cy: Int): Triple<Float, Float, Float>? {
        if (hash(seed, cx, cy * 7 + 3) % 100 >= 34) return null
        val x = (cx + 0.2f + unit(seed, cx, cy + 11) * 0.6f) * ISLAND_CELL
        val y = (cy + 0.2f + unit(seed, cx + 5, cy) * 0.6f) * ISLAND_CELL
        return Triple(x, y, 9f + unit(seed + 3, cx, cy) * 11f)
    }
    private const val ISLAND_CELL = 32f

    /** True where a vehicle could stand at ([x], distance [g]): not on water, ice or lava. */
    fun landAt(scene: SkyScene, seed: Int, x: Float, g: Float): Boolean = when (scene) {
        SkyScene.Valley, SkyScene.Canyon -> abs(x - riverX(seed, g)) > riverHalfWidth(seed, g) + 3f
        SkyScene.Desert -> true
        SkyScene.Harbor -> x < coastX(seed, g) - 3f
        SkyScene.Islands -> {
            val cx = floor(x / ISLAND_CELL).toInt()
            val cy = floor(g / ISLAND_CELL).toInt()
            var on = false
            for (i in cx - 1..cx + 1) for (j in cy - 1..cy + 1) {
                val isl = island(seed, i, j) ?: continue
                if (hypot(x - isl.first, g - isl.second) < isl.third - 3f) on = true
            }
            on
        }
        SkyScene.Arctic -> lakeAt(seed, x, g) == null
        SkyScene.Volcano -> abs(x - riverX(seed, g)) > 6f
        SkyScene.Space -> false
    }

    /** True where a boat can float: the sea of the harbour and the islands. */
    fun seaAt(scene: SkyScene, seed: Int, x: Float, g: Float): Boolean = when (scene) {
        SkyScene.Harbor -> x > coastX(seed, g) + 6f
        SkyScene.Islands -> !landAt(scene, seed, x, g) && run {
            // Clear of every island's shallows too.
            val cx = floor(x / ISLAND_CELL).toInt()
            val cy = floor(g / ISLAND_CELL).toInt()
            (cx - 1..cx + 1).all { i -> (cy - 1..cy + 1).all { j -> island(seed, i, j)?.let { hypot(x - it.first, g - it.second) > it.third + 5f } ?: true } }
        }
        else -> false
    }

    /** A frozen lake in the snow that covers ([x], [g]): its centre and radii, or null. */
    private fun lakeAt(seed: Int, x: Float, g: Float): FloatArray? {
        val cx = floor(x / 40f).toInt()
        val cy = floor(g / 40f).toInt()
        for (i in cx - 1..cx + 1) for (j in cy - 1..cy + 1) {
            val l = lake(seed, i, j) ?: continue
            val dx = (x - l[0]) / l[2]
            val dy = (g - l[1]) / l[3]
            if (dx * dx + dy * dy < 1.15f) return l
        }
        return null
    }

    private fun lake(seed: Int, cx: Int, cy: Int): FloatArray? {
        if (hash(seed, cx, cy * 3 + 1) % 100 >= 30) return null
        return floatArrayOf((cx + 0.5f) * 40f + (unit(seed, cx, cy) - 0.5f) * 14f, (cy + 0.5f) * 40f, 8f + unit(seed, cx, cy + 9) * 8f, 6f + unit(seed, cx + 9, cy) * 6f)
    }

    // ---------------------------------------------------------------- drawing

    /** The ground's colour, for the strips at the side of a narrow field. */
    fun base(scene: SkyScene): Color = when (scene) {
        SkyScene.Valley -> Color(0xFF5B8A3A)
        SkyScene.Desert -> Color(0xFFD6AE6C)
        SkyScene.Harbor -> Color(0xFF2E6A8E)
        SkyScene.Islands -> Color(0xFF1C7BA6)
        SkyScene.Canyon -> Color(0xFFB56C40)
        SkyScene.Arctic -> Color(0xFFE6ECF2)
        SkyScene.Volcano -> Color(0xFF2B2421)
        SkyScene.Space -> Color(0xFF020617)
    }

    /**
     * Draws the strip of ground from distance [g0] to [g0] + [CHUNK] into the current canvas, which is
     * the field's width by the strip's length at [k] pixels a unit, the strip's far end at the top.
     */
    fun DrawScope.drawChunk(scene: SkyScene, seed: Int, g0: Float, k: Float) {
        val g1 = g0 + CHUNK
        // A point on the ground at (x, g) in the strip's pixels.
        fun px(x: Float) = x * k
        fun py(g: Float) = (g1 - g) * k
        fun o(x: Float, g: Float) = Offset(px(x), py(g))
        val w = SkyRules.WIDTH
        drawRect(base(scene))
        // The cells near this strip, with a margin so shapes cross the seams.
        val c0 = floor((g0 - 30f) / CELL).toInt()
        val c1 = floor((g1 + 30f) / CELL).toInt()
        val cols = (w / CELL).toInt() + 1

        fun band(center: (Float) -> Float, half: (Float) -> Float, color: Color, extra: Float = 0f) {
            val p = Path()
            var g = g0 - 6f
            p.moveTo(px(center(g) - half(g) - extra), py(g))
            while (g <= g1 + 6f) { p.lineTo(px(center(g) - half(g) - extra), py(g)); g += 2f }
            g = g1 + 6f
            while (g >= g0 - 6f) { p.lineTo(px(center(g) + half(g) + extra), py(g)); g -= 2f }
            p.close()
            drawPath(p, color)
        }
        fun line(center: (Float) -> Float, color: Color, width: Float, dash: Boolean = false, dx: Float = 0f) {
            val p = Path()
            var g = g0 - 6f
            p.moveTo(px(center(g) + dx), py(g))
            while (g <= g1 + 6f) { g += 2f; p.lineTo(px(center(g) + dx), py(g)) }
            drawPath(
                p, color,
                style = Stroke(width * k, cap = StrokeCap.Butt, join = StrokeJoin.Round, pathEffect = if (dash) PathEffect.dashPathEffect(floatArrayOf(2.2f * k, 2.2f * k), ((g1 % 4.4f) * k)) else null),
            )
        }
        fun blob(cx: Float, cg: Float, r: Float, color: Color, seedA: Int, lumps: Int = 9, rough: Float = 0.25f) {
            val p = Path()
            for (i in 0..lumps) {
                val a = i * 2 * PI.toFloat() / lumps
                val rr = r * (1f - rough / 2 + rough * unit(seedA, i % lumps, 77))
                val pt = o(cx + cos(a) * rr, cg + sin(a) * rr)
                if (i == 0) p.moveTo(pt.x, pt.y) else p.lineTo(pt.x, pt.y)
            }
            p.close()
            drawPath(p, color)
        }
        fun tree(x: Float, g: Float, r: Float, dark: Color, light: Color) {
            drawCircle(Color.Black.copy(alpha = 0.22f), r * k, Offset(px(x + r * 0.35f), py(g - r * 0.35f)))
            drawCircle(dark, r * k, o(x, g))
            drawCircle(light, r * 0.55f * k, Offset(px(x - r * 0.25f), py(g + r * 0.25f)))
        }
        fun house(x: Float, g: Float, ww: Float, hh: Float, angle: Float, roof: Color) {
            val c = o(x, g)
            rotate(angle, c) {
                drawRect(Color.Black.copy(alpha = 0.25f), Offset(c.x - ww * k / 2 + 0.5f * k, c.y - hh * k / 2 + 0.5f * k), Size(ww * k, hh * k))
                drawRect(roof, Offset(c.x - ww * k / 2, c.y - hh * k / 2), Size(ww * k, hh * k / 2))
                drawRect(roof.copy(red = roof.red * 0.78f, green = roof.green * 0.78f, blue = roof.blue * 0.78f), Offset(c.x - ww * k / 2, c.y), Size(ww * k, hh * k / 2))
            }
        }
        fun road(seedRoad: Int = seed) {
            band({ roadX(seedRoad, it) }, { 2.4f }, Color(0xFF8A8476), extra = 0.6f)
            band({ roadX(seedRoad, it) }, { 2.4f }, Color(0xFF4A4C50))
            line({ roadX(seedRoad, it) }, Color(0xFFF2E8C9), 0.28f, dash = true)
        }
        fun river(water: Color, bank: Color, shine: Color) {
            band({ riverX(seed, it) }, { riverHalfWidth(seed, it) }, bank, extra = 1.4f)
            band({ riverX(seed, it) }, { riverHalfWidth(seed, it) }, water)
            line({ riverX(seed, it) }, shine, 0.35f, dx = -1.2f)
        }
        fun bridge() {
            // Where the road crosses the river.
            var g = g0 - 4f
            while (g < g1 + 4f) {
                val d0 = roadX(seed, g) - riverX(seed, g)
                val d1 = roadX(seed, g + 1f) - riverX(seed, g + 1f)
                if (d0 == 0f || d0 * d1 < 0f) {
                    val x = riverX(seed, g)
                    val hw = riverHalfWidth(seed, g) + 2.2f
                    drawRect(Color.Black.copy(alpha = 0.3f), Offset(px(x - hw + 0.6f), py(g + 2.2f) + 0.6f * k), Size(hw * 2 * k, 5.2f * k))
                    drawRect(Color(0xFF9A9A92), Offset(px(x - hw), py(g + 2.8f)), Size(hw * 2 * k, 5.6f * k))
                    drawRect(Color(0xFF4A4C50), Offset(px(x - hw), py(g + 2.2f)), Size(hw * 2 * k, 4.4f * k))
                }
                g += 1f
            }
        }

        when (scene) {
            SkyScene.Valley -> {
                // A patchwork of fields, some ploughed in stripes.
                val crops = listOf(Color(0xFF7FA24A), Color(0xFFB9A85A), Color(0xFF6A9440), Color(0xFF9C7E4E), Color(0xFF88AE52), Color(0xFFC7B56A))
                for (cy in c0..c1) for (cx in 0 until cols) {
                    val h = hash(seed, cx, cy)
                    if (h % 100 < 22) continue
                    val x = cx * CELL + 1f
                    val g = cy * CELL + 1f
                    val c = crops[h % crops.size]
                    drawRect(c, Offset(px(x), py(g + CELL - 2f)), Size((CELL - 2f) * k, (CELL - 2f) * k))
                    if (h % 3 == 0) for (s in 1 until 6) {
                        val yy = py(g + s * (CELL - 2f) / 6)
                        drawLine(c.copy(red = c.red * 0.85f, green = c.green * 0.85f, blue = c.blue * 0.85f), Offset(px(x), yy), Offset(px(x + CELL - 2f), yy), 0.4f * k)
                    }
                }
                river(Color(0xFF3B7EA8), Color(0xFFB8AC7E), Color(0xFF8CC4E0))
                road()
                bridge()
                // Woods and villages.
                for (cy in c0..c1) for (cx in 0 until cols) {
                    val h = hash(seed + 5, cx, cy)
                    val x = cx * CELL + 10f
                    val g = cy * CELL + 10f
                    if (abs(x - riverX(seed, g)) < 12f) continue
                    when {
                        h % 100 < 20 -> for (t in 0 until 14) tree(x + (unit(h, t) - 0.5f) * 18f, g + (unit(h, t, 1) - 0.5f) * 18f, 1.6f + unit(h, t, 2) * 1.2f, Color(0xFF2F5E2A), Color(0xFF4A823A))
                        h % 100 < 28 && abs(x - roadX(seed, g)) < 22f -> for (t in 0 until 6) {
                            val hx = roadX(seed, g) + (if (t % 2 == 0) -6f else 6f) + (unit(h, t) - 0.5f) * 4f
                            house(hx, g - 8f + t * 3f, 3.6f, 2.8f, (unit(h, t, 3) - 0.5f) * 30f, if (t % 3 == 0) Color(0xFFA34A2E) else Color(0xFF8E5A3C))
                        }
                    }
                }
            }
            SkyScene.Desert -> {
                // Dunes in long curving bands, rocks and mesas, and now and then an oasis.
                for (i in -2..((CHUNK / 9f).toInt() + 2)) {
                    val g = floor(g0 / 9f) * 9f + i * 9f
                    val p = Path()
                    for (s in 0..20) {
                        val x = s * 5f
                        val gg = g + 2.5f * sin(x * 0.09f + g * 0.3f + seed)
                        if (s == 0) p.moveTo(px(x), py(gg)) else p.lineTo(px(x), py(gg))
                    }
                    drawPath(p, Color(0xFFC2924F).copy(alpha = 0.55f), style = Stroke(1.6f * k))
                    drawPath(p, Color(0xFFEACB8E).copy(alpha = 0.6f), style = Stroke(0.6f * k))
                }
                road()
                for (cy in c0..c1) for (cx in 0 until cols) {
                    val h = hash(seed + 9, cx, cy)
                    val x = cx * CELL + 4f + unit(h, 1) * 12f
                    val g = cy * CELL + 4f + unit(h, 2) * 12f
                    if (abs(x - roadX(seed, g)) < 7f) continue
                    when {
                        h % 100 < 14 -> {
                            blob(x + 1.2f, g - 1.2f, 6f + unit(h, 3) * 4f, Color(0xFF7A4E2C).copy(alpha = 0.55f), h)
                            blob(x, g, 6f + unit(h, 3) * 4f, Color(0xFFA56E42), h)
                            blob(x - 1f, g + 1f, 3.5f + unit(h, 3) * 2f, Color(0xFFBF8752), h + 1)
                        }
                        h % 100 < 18 -> {
                            blob(x, g, 6f, Color(0xFF5E8F45), h)
                            blob(x, g, 3.6f, Color(0xFF2F86A8), h + 2)
                            for (t in 0 until 5) tree(x + cos(t * 1.3f) * 6.5f, g + sin(t * 1.3f) * 6.5f, 1.4f, Color(0xFF3F6E2E), Color(0xFF6A9A45))
                        }
                        else -> for (t in 0 until 3) drawCircle(Color(0xFF8A7A45).copy(alpha = 0.7f), 0.6f * k, o(x + t * 2.3f, g + unit(h, t) * 3f))
                    }
                }
            }
            SkyScene.Harbor -> {
                // The sea, the coast with a beach and the city: streets in a grid, blocks of roofs, quays.
                band({ coastX(seed, it) / 2f }, { coastX(seed, it) / 2f + 2.2f }, Color(0xFFDCCB97))
                band({ coastX(seed, it) / 2f }, { coastX(seed, it) / 2f }, Color(0xFF6E7378))
                for (cy in c0..c1) for (cx in 0 until cols) {
                    val x0 = cx * CELL
                    val gb = cy * CELL
                    for (bx in 0 until 2) for (by in 0 until 2) {
                        val h = hash(seed, cx * 2 + bx, cy * 2 + by)
                        val x = x0 + bx * 10f + 1.4f
                        val g = gb + by * 10f + 1.4f
                        if (x + 7.2f > coastX(seed, g) - 1f || x + 7.2f > coastX(seed, g + 7.2f) - 1f) continue
                        if (h % 7 == 0) {
                            // A park.
                            drawRect(Color(0xFF4E7F3E), Offset(px(x), py(g + 7.2f)), Size(7.2f * k, 7.2f * k))
                            tree(x + 2f, g + 2f, 1.3f, Color(0xFF2F5E2A), Color(0xFF4A823A)); tree(x + 5f, g + 5f, 1.4f, Color(0xFF2F5E2A), Color(0xFF4A823A))
                        } else {
                            val roofs = listOf(Color(0xFFB9BCC2), Color(0xFF9097A0), Color(0xFFC9A27E), Color(0xFF7E8691), Color(0xFFD6D3CC))
                            val tall = 0.5f + unit(h, 4) * 1.6f
                            drawRect(Color.Black.copy(alpha = 0.32f), Offset(px(x + tall), py(g + 7.2f - tall)), Size(7.2f * k, 7.2f * k))
                            drawRect(roofs[h % roofs.size], Offset(px(x), py(g + 7.2f)), Size(7.2f * k, 7.2f * k))
                            drawRect(Color.Black.copy(alpha = 0.12f), Offset(px(x + 1.2f), py(g + 6f)), Size(2f * k, 2f * k))
                        }
                    }
                }
                // Quays and moored ships along the coast.
                for (cy in c0..c1) {
                    val h = hash(seed + 2, 0, cy)
                    if (h % 2 == 0) continue
                    val g = cy * CELL + 8f
                    val cx = coastX(seed, g)
                    drawRect(Color(0xFF8D8F92), Offset(px(cx - 1f), py(g + 1.4f)), Size(12f * k, 2.8f * k))
                    drawRect(Color.Black.copy(alpha = 0.3f), Offset(px(cx + 3f), py(g - 1.6f) + 0.4f * k), Size(9f * k, 2.6f * k))
                    drawRect(if (h % 3 == 0) Color(0xFFB5473A) else Color(0xFF3F5D7A), Offset(px(cx + 2.6f), py(g - 1.4f)), Size(9f * k, 2.6f * k))
                    drawRect(Color(0xFFE5E7EB), Offset(px(cx + 8f), py(g - 1.6f)), Size(2.4f * k, 2.2f * k))
                }
                // Light on the water.
                for (cy in c0..c1) for (t in 0 until 3) {
                    val h = hash(seed + 4, cy, t)
                    val g = cy * CELL + unit(h, 1) * CELL
                    val x = coastX(seed, g) + 6f + unit(h, 2) * 40f
                    drawLine(Color.White.copy(alpha = 0.18f), o(x, g), o(x + 4f, g), 0.4f * k)
                }
            }
            SkyScene.Islands -> {
                // Deep water, and islands ringed with shallows and beaches, covered in palms.
                for (t in 0 until 10) {
                    val h = hash(seed + 7, floor(g0).toInt(), t)
                    drawLine(Color.White.copy(alpha = 0.12f), o(unit(h, 1) * w, g0 + unit(h, 2) * CHUNK), o(unit(h, 1) * w + 5f, g0 + unit(h, 2) * CHUNK), 0.35f * k)
                }
                val ic0 = floor((g0 - 30f) / ISLAND_CELL).toInt()
                val ic1 = floor((g1 + 30f) / ISLAND_CELL).toInt()
                for (j in ic0..ic1) for (i in -1..((w / ISLAND_CELL).toInt() + 1)) {
                    val isl = island(seed, i, j) ?: continue
                    val (x, g, r) = isl
                    val h = hash(seed, i, j)
                    blob(x, g, r + 5f, Color(0xFF3FB8C8), h, 12, 0.2f)
                    blob(x, g, r + 1.2f, Color(0xFFE7D6A0), h, 12, 0.2f)
                    blob(x, g, r - 1f, Color(0xFF3E8A3C), h, 12, 0.2f)
                    for (t in 0 until (r * 0.9f).toInt()) {
                        val a = unit(h, t) * 2 * PI.toFloat()
                        val d = unit(h, t, 1) * (r - 3f)
                        tree(x + cos(a) * d, g + sin(a) * d, 1.4f, Color(0xFF2E6B2E), Color(0xFF5CA046))
                    }
                }
            }
            SkyScene.Canyon -> {
                // Red rock cut into layers, and a deep canyon with its river.
                for (i in -1..((CHUNK / 6f).toInt() + 1)) {
                    val g = floor(g0 / 6f) * 6f + i * 6f
                    val p = Path()
                    for (s in 0..20) {
                        val x = s * 5f
                        if (s == 0) p.moveTo(px(x), py(g + 1.5f * sin(x * 0.12f + g))) else p.lineTo(px(x), py(g + 1.5f * sin(x * 0.12f + g)))
                    }
                    drawPath(p, Color(0xFF9A5533).copy(alpha = 0.5f), style = Stroke(0.7f * k))
                }
                band({ riverX(seed, it) }, { riverHalfWidth(seed, it) + 9f }, Color(0xFF6B3C24))
                band({ riverX(seed, it) }, { riverHalfWidth(seed, it) + 5f }, Color(0xFF835034))
                river(Color(0xFF3D7F86), Color(0xFF9D7A55), Color(0xFF9FD4D6))
                line({ riverX(seed, it) - riverHalfWidth(seed, it) - 9f }, Color(0xFFD08A58), 0.6f)
                for (cy in c0..c1) for (cx in 0 until cols) {
                    val h = hash(seed + 3, cx, cy)
                    val x = cx * CELL + 10f
                    val g = cy * CELL + 10f
                    if (abs(x - riverX(seed, g)) < 18f) continue
                    if (h % 100 < 24) {
                        blob(x + 1.5f, g - 1.5f, 7f, Color(0xFF5E331E).copy(alpha = 0.6f), h)
                        blob(x, g, 7f, Color(0xFFC77D4A), h)
                        blob(x, g, 4f, Color(0xFFD9935D), h + 1)
                    } else if (h % 100 < 50) {
                        for (t in 0 until 4) drawCircle(Color(0xFF6E7A3A), (0.7f + unit(h, t) * 0.6f) * k, o(x + (unit(h, t, 1) - 0.5f) * 16f, g + (unit(h, t, 2) - 0.5f) * 16f))
                    }
                }
            }
            SkyScene.Arctic -> {
                // Snow with blue shadows, frozen lakes, dark pines and a snowy track.
                for (cy in c0..c1) for (cx in 0 until cols) {
                    val h = hash(seed + 1, cx, cy)
                    blob(cx * CELL + 10f, cy * CELL + 10f, 9f + unit(h, 1) * 5f, Color(0xFFD3DEE8).copy(alpha = 0.7f), h)
                }
                val lc0 = floor((g0 - 30f) / 40f).toInt()
                for (j in lc0..lc0 + 3) for (i in -1..3) {
                    val l = lake(seed, i, j) ?: continue
                    drawOval(Color(0xFFB9D7EA), Offset(px(l[0] - l[2] - 1f), py(l[1] + l[3] + 1f)), Size((l[2] + 1f) * 2 * k, (l[3] + 1f) * 2 * k))
                    drawOval(Color(0xFF9CC6E2), Offset(px(l[0] - l[2]), py(l[1] + l[3])), Size(l[2] * 2 * k, l[3] * 2 * k))
                    for (t in 0 until 4) drawLine(Color.White.copy(alpha = 0.7f), o(l[0] - l[2] * 0.6f + t * 2f, l[1] - l[3] * 0.4f + t), o(l[0] + t * 1.5f, l[1] + l[3] * 0.3f - t), 0.25f * k)
                }
                band({ roadX(seed, it) }, { 1.8f }, Color(0xFFB4BFCB))
                line({ roadX(seed, it) }, Color(0xFF9AA6B4), 0.3f, dx = -0.9f)
                line({ roadX(seed, it) }, Color(0xFF9AA6B4), 0.3f, dx = 0.9f)
                for (cy in c0..c1) for (cx in 0 until cols) {
                    val h = hash(seed + 6, cx, cy)
                    val x = cx * CELL + 10f
                    val g = cy * CELL + 10f
                    if (abs(x - roadX(seed, g)) < 6f) continue
                    if (h % 100 < 40) for (t in 0 until 10) {
                        val tx = x + (unit(h, t) - 0.5f) * 18f
                        val tg = g + (unit(h, t, 1) - 0.5f) * 18f
                        if (lakeAt(seed, tx, tg) == null) tree(tx, tg, 1.1f + unit(h, t, 2) * 0.8f, Color(0xFF2C4A3A), Color(0xFFE8F0F5))
                    } else if (h % 100 < 52) {
                        blob(x, g, 3f, Color(0xFF8A94A0), h)
                        blob(x - 0.6f, g + 0.6f, 1.8f, Color(0xFFF4F7FA), h + 1)
                    }
                }
            }
            SkyScene.Volcano -> {
                // Dark basalt and ash, craters, and a river of lava that glows.
                for (cy in c0..c1) for (cx in 0 until cols) {
                    val h = hash(seed + 8, cx, cy)
                    val x = cx * CELL + 10f
                    val g = cy * CELL + 10f
                    blob(x, g, 8f + unit(h, 1) * 4f, Color(0xFF3A322D), h)
                    if (h % 100 < 18 && abs(x - riverX(seed, g)) > 14f) {
                        drawCircle(Color(0xFF1A1513), 5f * k, o(x, g))
                        drawCircle(Color(0xFF51443C), 5f * k, o(x, g), style = Stroke(1.2f * k))
                        drawCircle(Color(0xFFEA580C).copy(alpha = 0.7f), 1.6f * k, o(x, g))
                    }
                }
                band({ riverX(seed, it) }, { 4.6f + 0.8f * sin(it * 0.05f) }, Color(0xFF7C2D12))
                band({ riverX(seed, it) }, { 3.2f + 0.6f * sin(it * 0.05f) }, Color(0xFFF97316))
                line({ riverX(seed, it) }, Color(0xFFFDE047), 0.9f)
            }
            SkyScene.Space -> Unit
        }
    }
}

/**
 * Keeps the strips of ground drawn so far as pictures, so each is drawn once and then only moved.
 * A new round (a new seed), a new scene or a new size starts afresh.
 */
class TerrainCache(
    private val keep: Int = 9,
    /** Where the next strip is painted before it is needed (away from the main thread); null to paint each as it comes. */
    private val ahead: CoroutineScope? = null,
) {
    private val strips = LinkedHashMap<Int, ImageBitmap>()
    private var key: Triple<SkyScene, Int, Int>? = null

    fun strip(scene: SkyScene, seed: Int, index: Int, k: Float): ImageBitmap {
        val wanted = Triple(scene, seed, (k * 100).toInt())
        if (wanted != key) {
            strips.clear()
            preparing = null
            key = wanted
        }
        strips[index]?.let {
            // Most recently used last.
            strips.remove(index)
            strips[index] = it
            return it
        }
        return paint(scene, seed, index, k).also { add(index, it) }
    }

    /** Has strip [index] painted in the background, so that the frame that first shows it is not held up. */
    fun prepare(scene: SkyScene, seed: Int, index: Int, k: Float) {
        val scope = ahead ?: return
        if (index in strips || preparing == index) return
        preparing = index
        val wanted = key
        scope.launch {
            val image = withContext(Dispatchers.Default) { paint(scene, seed, index, k) }
            if (preparing == index) preparing = null
            if (key == wanted && index !in strips) add(index, image)
        }
    }

    private var preparing: Int? = null

    private fun add(index: Int, image: ImageBitmap) {
        strips[index] = image
        while (strips.size > keep) strips.remove(strips.keys.first())
    }

    private fun paint(scene: SkyScene, seed: Int, index: Int, k: Float): ImageBitmap {
        val w = (SkyRules.WIDTH * k).toInt().coerceAtLeast(1)
        val h = (SkyTerrain.CHUNK * k).toInt().coerceAtLeast(1)
        val image = ImageBitmap(w, h)
        CanvasDrawScope().draw(Density(1f), LayoutDirection.Ltr, Canvas(image), Size(w.toFloat(), h.toFloat())) {
            with(SkyTerrain) { drawChunk(scene, seed, index * SkyTerrain.CHUNK, k) }
        }
        return image
    }
}

/**
 * Draws the ground for [scene] under the field at [time], from strips kept in [cache]; Space has
 * no ground, only stars.
 */
fun DrawScope.drawTerrain(scene: SkyScene, seed: Int, time: Float, height: Float, k: Float, cache: TerrainCache) {
    if (scene == SkyScene.Space) {
        drawScenery(scene, time, height, k)
        return
    }
    val travelled = SkyTerrain.travelled(time)
    // The strips from the bottom of the field (g = travelled - height) to its top (g = travelled).
    val first = floor((travelled - height) / SkyTerrain.CHUNK).toInt()
    val last = floor(travelled / SkyTerrain.CHUNK).toInt()
    val px = (SkyRules.WIDTH * k).toInt()
    for (i in first..last) {
        val image = cache.strip(scene, seed, i, k)
        val top = SkyTerrain.screenY((i + 1) * SkyTerrain.CHUNK, time) * k
        // One pixel of overlap hides any seam.
        drawImage(image, dstOffset = IntOffset(0, kotlin.math.round(top).toInt()), dstSize = IntSize(px, (SkyTerrain.CHUNK * k).toInt() + 1))
    }
    cache.prepare(scene, seed, last + 1, k)
}

/**
 * Clouds drifting past below you and faster than the ground, with their shadows on it: they give
 * a sense of height. In the snow and over the sea they are thicker.
 */
fun DrawScope.drawClouds(scene: SkyScene, seed: Int, time: Float, height: Float, k: Float) {
    if (scene == SkyScene.Space) return
    val speed = SkyTerrain.SPEED * 1.9f
    val spacing = 46f
    val travelled = time * speed
    val first = floor((travelled - height - 30f) / spacing).toInt()
    val last = floor((travelled + 30f) / spacing).toInt()
    val alpha = if (scene == SkyScene.Arctic || scene == SkyScene.Islands) 0.55f else 0.42f
    for (i in first..last) {
        val h = SkyTerrain.hash(seed + 99, i, 1)
        if (h % 100 < 35) continue
        val y = travelled - i * spacing
        val x = SkyTerrain.unit(seed, i, 2) * 110f - 5f
        val size = 12f + SkyTerrain.unit(seed, i, 3) * 14f
        for (pass in 0..1) {
            val sx = if (pass == 0) 7f else 0f
            val sy = if (pass == 0) 9f else 0f
            for (p in 0 until 6) {
                val a = p * 1.05f + i
                val r = size * (0.35f + 0.25f * SkyTerrain.unit(h, p))
                val c = Offset((x + sx + cos(a) * size * 0.45f) * k, (y + sy + sin(a) * size * 0.22f) * k)
                if (pass == 0) {
                    drawCircle(Brush.radialGradient(listOf(Color.Black.copy(alpha = 0.07f), Color.Transparent), c, r * k), r * k, c)
                } else {
                    drawCircle(
                        Brush.radialGradient(listOf(Color.White.copy(alpha = alpha), Color.White.copy(alpha = alpha * 0.6f), Color.Transparent), c, r * k),
                        r * k, c,
                    )
                }
            }
        }
    }
}
