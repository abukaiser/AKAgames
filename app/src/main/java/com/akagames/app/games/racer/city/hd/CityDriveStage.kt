package com.akagames.app.games.racer.city.hd

import android.content.Context
import com.akagames.app.games.hd.DynamicMesh
import com.akagames.app.games.hd.FilamentStage
import com.akagames.app.games.hd.GltfKit
import com.akagames.app.games.hd.Mat4
import com.akagames.app.games.hd.Pool
import com.akagames.app.games.hd.Prop
import com.akagames.app.games.hd.SceneLook
import com.akagames.app.games.hd.Scenery
import com.akagames.app.games.hd.SkyRig
import com.akagames.app.games.hd.StaticMesh
import com.akagames.app.games.hd.WheelRolls
import com.akagames.app.games.hd.baseColor
import com.akagames.app.games.hd.carProp
import com.akagames.app.games.hd.emissive
import com.akagames.app.games.hd.roll
import com.akagames.app.games.hd.srgbToLinear
import com.akagames.app.games.racer.city.CityStatus
import com.akagames.app.games.racer.city.BUILDING_PAINT
import com.akagames.app.games.racer.city.CarMat
import com.akagames.app.games.racer.city.CarMesh
import com.akagames.app.games.racer.city.CarSkins
import com.akagames.app.games.racer.city.CityCar
import com.akagames.app.games.racer.city.CityMap
import com.akagames.app.games.racer.city.CityMap.BLOCK
import com.akagames.app.games.racer.city.CityMap.LANE
import com.akagames.app.games.racer.city.CityMap.ROAD_HALF
import com.akagames.app.games.racer.city.CityMap.STOP_LINE
import com.akagames.app.games.racer.city.CitySim
import com.akagames.app.games.racer.city.CityView
import com.akagames.app.games.racer.city.Dir
import com.akagames.app.games.racer.city.Gear
import com.akagames.app.games.racer.city.PARKED_PAINT
import com.akagames.app.games.racer.city.PARKED_SHAPES
import com.akagames.app.games.racer.city.TRAFFIC_PAINT
import com.akagames.app.games.racer.city.TRAFFIC_SHAPES
import com.akagames.app.games.racer.city.TimeOfDay
import com.akagames.app.games.racer.city.TrafficCar
import androidx.compose.ui.graphics.Color
import com.google.android.filament.Camera
import com.google.android.filament.ColorGrading
import com.google.android.filament.EntityManager
import com.google.android.filament.LightManager
import com.google.android.filament.MaterialInstance
import com.google.android.filament.ToneMapper
import com.google.android.filament.View
import com.google.android.filament.gltfio.FilamentAsset
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.sin

/**
 * City Missions in 3D: the town built once (streets, kerbs, buildings with windows that light up
 * at night, parks, car parks, traffic lights and street lamps), the traffic and parked cars, the
 * mission's bay, ring, beacon and gates, and your car, seen from behind or from the driver's seat;
 * or, for the menus, the town alone seen from high above.
 *
 * World coordinates are the game's own: x east, y north, z up, in metres.
 */
internal class CityDriveStage(
    context: Context,
    private val simNow: () -> CitySim?,
    private val viewNow: () -> CityView,
    private val time: TimeOfDay,
    private val car: CityCar,
    private val skins: CarSkins?,
    /** The menus' backdrop: no car of yours, the camera slowly circling high over the town. */
    private val showcase: Boolean = false,
) : FilamentStage(context) {
    private lateinit var kit: GltfKit
    private lateinit var sky: SkyRig
    private lateinit var colorGrading: ColorGrading
    private val look = SceneLook.of(sceneryOf(time))
    private val night = time != TimeOfDay.Day
    /** The brightness of an unlit surface on screen: the Unlit material ignores the exposure, so 1 is full white and more glows. */
    private val unit = 1f

    /** The menus' town and a mission are told apart, so one failing leaves the other in 3D. */
    override val kind get() = if (showcase) "${javaClass.name}.showcase" else javaClass.name

    private val built = ArrayList<StaticMesh.Built>()
    private val meshes = ArrayList<DynamicMesh>()
    private lateinit var dome: DynamicMesh
    private lateinit var signals: DynamicMesh
    private lateinit var marker: DynamicMesh
    private val rm get() = engine.renderableManager

    private val carPools = HashMap<String, Pool>()
    private val carHeads = HashSet<MaterialInstance>()
    private val lengths = HashMap<String, Float>()

    // Your car, and the dashboard seen from the driver's seat.
    private var player: CityCarModel? = null
    private lateinit var rig: FilamentAsset
    private val rigParts = HashMap<String, Int>()
    private val rigRest = HashMap<Int, FloatArray>()
    private var rigShown = false

    private var headlight = 0
    private val lampHeads = ArrayList<FloatArray>()
    private val lampLights = IntArray(LAMP_LIGHTS)

    private lateinit var sim: CitySim
    private var viewMode = CityView.Chase
    private var lastNanos = 0L
    private var clock = 0f
    private var wheelSpin = 0f
    private val wheelRolls = WheelRolls()
    private var chaseYaw = Float.NaN
    private var shownSpeed = -1f

    private val m = FloatArray(16)
    private val m2 = FloatArray(16)

    // ---------------------------------------------------------------- set up

    override fun setUp() {
        kit = GltfKit(context, engine)
        sky = SkyRig(engine, scene, look)
        colorGrading = ColorGrading.Builder().toneMapper(ToneMapper.Filmic()).build(engine)
        view.colorGrading = colorGrading
        view.dynamicResolutionOptions = View.DynamicResolutionOptions().apply {
            enabled = true
            minScale = 0.6f
            maxScale = 1f
            quality = View.QualityLevel.MEDIUM
        }
        view.antiAliasing = View.AntiAliasing.FXAA
        view.bloomOptions = View.BloomOptions().apply {
            enabled = true
            strength = look.bloom
            threshold = true
            levels = 6
        }
        camera.setExposure(1f, 2f.pow(-look.ev100), 100f)
        sky.fog(view)
        // Seen from high above the whole town, the street-level haze would wash it out.
        if (showcase) view.fogOptions = view.fogOptions.apply { density *= 0.3f }
        sky.turn(0f, 1f)

        val donor = kit.load("materials.glb")
        fun lend(name: String): MaterialInstance {
            val e = donor.getFirstEntityByName(name)
            return rm.getMaterialInstanceAt(rm.getInstance(e), 0)
        }
        val asphalt = lend("Asphalt")
        asphalt.setParameter("baseColorMap", kit.texture("asphalt.jpg"), GltfKit.repeating())
        val ground = lend("Ground")
        val pave = kit.copy(ground, "Pave").apply { setParameter("baseColorMap", kit.texture("ground_pave.jpg"), GltfKit.repeating()) }
        val grass = kit.copy(ground, "Grass").apply { setParameter("baseColorMap", kit.texture("ground_grass.jpg"), GltfKit.repeating()) }
        val unlit = lend("Unlit")

        dome = DynamicMesh(engine, 4000, unlit, scene, false, false, false, 0).also { meshes += it }
        sky.paintDome(dome, 1500f)
        signals = DynamicMesh(engine, 2400, unlit, scene, false, false, true).also { meshes += it }
        marker = DynamicMesh(engine, 1200, unlit, scene, false, false, true).also { meshes += it }

        buildStreets(asphalt, pave, grass, lend("Matte"), lend("Paint"))
        buildBuildings(kit.copy(lend("Matte"), "Walls"), kit.copy(lend("Paint"), "WinGlass"), unlit)
        buildLights(lend("Metal"), kit.copy(lend("Matte"), "Heads"))
        setUpTrees()
        setUpLamps()
        setUpTraffic()
        setUpParked()
        if (!showcase) setUpPlayer(lend("Paint"), ground)
        setUpLights()
        for (mi in carHeads) if (night) mi.emissive(7f, 6.5f, 5f) else mi.emissive(0f, 0f, 0f)
    }

    /** The streets, the kerbs, the blocks' pavements, parks and car parks, and the road markings. */
    private fun buildStreets(asphalt: MaterialInstance, pave: MaterialInstance, grass: MaterialInstance, matte: MaterialInstance, paint: MaterialInstance) {
        val w = CityMap.width
        val h = CityMap.height
        val road = StaticMesh()
        road.color(1f, 1f, 1f)
        road.rect(-ROAD_HALF - 90f, -ROAD_HALF - 90f, w + ROAD_HALF + 90f, h + ROAD_HALF + 90f, 0f, 8f)
        val walks = StaticMesh()
        walks.color(1f, 1f, 1f)
        val lawns = StaticMesh()
        lawns.color(1f, 1f, 1f)
        val kerbs = StaticMesh()
        kerbs.color(0x9A9EA4)
        val marks = StaticMesh()

        // The pavement round the outside of the town, under the outer ring of buildings.
        val o = ROAD_HALF
        val far = o + 60f
        raised(walks, kerbs, -far, -far, w + far, -o)
        raised(walks, kerbs, -far, h + o, w + far, h + far)
        raised(walks, kerbs, -far, -o, -o, h + o)
        raised(walks, kerbs, w + o, -o, w + far, h + o)

        for (b in CityMap.blocks) when (b.kind) {
            CityMap.BlockKind.Buildings -> raised(walks, kerbs, b.x0, b.y0, b.x1, b.y1)
            CityMap.BlockKind.Park -> {
                raised(walks, kerbs, b.x0, b.y0, b.x1, b.y1)
                lawns.rect(b.x0 + 2.2f, b.y0 + 2.2f, b.x1 - 2.2f, b.y1 - 2.2f, KERB + 0.01f, 6f)
                // A path across the park.
                walks.color(0xD8C8A8)
                walks.rect(b.cx - 1.2f, b.y0 + 2.2f, b.cx + 1.2f, b.y1 - 2.2f, KERB + 0.02f, 4f)
                walks.color(1f, 1f, 1f)
            }
            CityMap.BlockKind.CarPark -> {
                road.color(0.78f, 0.8f, 0.84f)
                road.rect(b.x0, b.y0, b.x1, b.y1, 0.006f, 8f)
                road.color(1f, 1f, 1f)
                // A painted kerb line all round.
                marks.color(0xC9CDD2)
                val k = 0.45f
                marks.rect(b.x0, b.y0, b.x1, b.y0 + k, 0.012f)
                marks.rect(b.x0, b.y1 - k, b.x1, b.y1, 0.012f)
                marks.rect(b.x0, b.y0, b.x0 + k, b.y1, 0.012f)
                marks.rect(b.x1 - k, b.y0, b.x1, b.y1, 0.012f)
            }
        }

        // Lines along each street, stop lines and zebra crossings at each crossing, bays in the car parks.
        for (i in 0 until CityMap.COLS) for (j in 0 until CityMap.ROWS) {
            if (j < CityMap.ROWS - 1) streetMarks(marks, i * BLOCK, j * BLOCK, true)
            if (i < CityMap.COLS - 1) streetMarks(marks, i * BLOCK, j * BLOCK, false)
            crossingMarks(marks, i, j)
        }
        marks.color(0xE5E7EB)
        for (b in CityMap.bays) {
            val hw = b.width / 2
            val hl = b.length / 2
            marks.rect(b.x - hw - 0.08f, b.y - hl, b.x - hw + 0.08f, b.y + hl, 0.02f)
            marks.rect(b.x + hw - 0.08f, b.y - hl, b.x + hw + 0.08f, b.y + hl, 0.02f)
        }

        road.build(engine, scene, asphalt, castShadows = false)?.let { built += it }
        walks.build(engine, scene, pave, castShadows = false)?.let { built += it }
        lawns.build(engine, scene, grass, castShadows = false)?.let { built += it }
        kerbs.build(engine, scene, matte, castShadows = false)?.let { built += it }
        marks.build(engine, scene, paint, castShadows = false)?.let { built += it }
    }

    /** A block raised on a kerb: its pavement on top, the kerb's face all round. */
    private fun raised(top: StaticMesh, sides: StaticMesh, x0: Float, y0: Float, x1: Float, y1: Float) {
        top.rect(x0, y0, x1, y1, KERB, 4f)
        sides.wall(x0, y0, x1, y0, 0f, KERB)
        sides.wall(x1, y0, x1, y1, 0f, KERB)
        sides.wall(x1, y1, x0, y1, 0f, KERB)
        sides.wall(x0, y1, x0, y0, 0f, KERB)
    }

    private fun streetMarks(marks: StaticMesh, x: Float, y: Float, northward: Boolean) {
        val a = STOP_LINE + 0.6f
        val b = BLOCK - STOP_LINE - 0.6f
        val line = 0.12f
        val z = 0.015f
        marks.color(0xEDEDE8)
        if (northward) {
            marks.rect(x - LANE - line, y + a, x - LANE + line, y + b, z)
            marks.rect(x + LANE - line, y + a, x + LANE + line, y + b, z)
        } else {
            marks.rect(x + a, y - LANE - line, x + b, y - LANE + line, z)
            marks.rect(x + a, y + LANE - line, x + b, y + LANE + line, z)
        }
        marks.color(0xE8B930)
        var s = a
        while (s < b) {
            val e = min(s + 3f, b)
            if (northward) marks.rect(x - line, y + s, x + line, y + e, z) else marks.rect(x + s, y - line, x + e, y + line, z)
            s += 6f
        }
    }

    private fun crossingMarks(marks: StaticMesh, i: Int, j: Int) {
        val x = i * BLOCK
        val y = j * BLOCK
        marks.color(0xEDEDE8)
        for (dir in Dir.entries) {
            if (i - dir.dx !in 0 until CityMap.COLS || j - dir.dy !in 0 until CityMap.ROWS) continue
            val r = dir.right()
            // The stop line across the lane that arrives going [dir].
            val sx = x - dir.dx * STOP_LINE
            val sy = y - dir.dy * STOP_LINE
            val ex = sx + r.dx * LANE
            val ey = sy + r.dy * LANE
            marks.rect(min(sx, ex) - abs(dir.dx) * 0.25f, min(sy, ey) - abs(dir.dy) * 0.25f, max(sx, ex) + abs(dir.dx) * 0.25f, max(sy, ey) + abs(dir.dy) * 0.25f, 0.016f)
            // The zebra crossing between the stop line and the crossing.
            val c0 = ROAD_HALF + 0.3f
            val c1 = STOP_LINE - 0.5f
            var t = -ROAD_HALF + 0.4f
            while (t < ROAD_HALF - 0.3f) {
                val ax = x - dir.dx * c0 + r.dx * t
                val ay = y - dir.dy * c0 + r.dy * t
                val bx = x - dir.dx * c1 + r.dx * (t + 0.55f)
                val by = y - dir.dy * c1 + r.dy * (t + 0.55f)
                marks.rect(min(ax, bx), min(ay, by), max(ax, bx), max(ay, by), 0.016f)
                t += 1.1f
            }
        }
    }

    /** Every building: walls, a ledge and roof, windows on each floor and a shop front, lit at night. */
    private fun buildBuildings(walls: MaterialInstance, glass: MaterialInstance, unlit: MaterialInstance) {
        val wm = StaticMesh()
        val gm = StaticMesh()
        val lit = StaticMesh()
        gm.color(0x2B3846)
        for (b in CityMap.buildings) {
            val base = BUILDING_PAINT[b.color % BUILDING_PAINT.size].toArgb()
            val h = b.height
            wm.color(base)
            wm.wall(b.x0, b.y0, b.x1, b.y0, KERB, h - 0.5f)
            wm.wall(b.x1, b.y0, b.x1, b.y1, KERB, h - 0.5f)
            wm.wall(b.x1, b.y1, b.x0, b.y1, KERB, h - 0.5f)
            wm.wall(b.x0, b.y1, b.x0, b.y0, KERB, h - 0.5f)
            wm.color(base, 0.72f)
            wm.box(b.x0 - 0.18f, b.y0 - 0.18f, b.x1 + 0.18f, b.y1 + 0.18f, h - 0.5f, h)
            facade(gm, lit, b.x0, b.y0, b.x1, b.y0, h, b.seed)
            facade(gm, lit, b.x1, b.y0, b.x1, b.y1, h, b.seed + 1)
            facade(gm, lit, b.x1, b.y1, b.x0, b.y1, h, b.seed + 2)
            facade(gm, lit, b.x0, b.y1, b.x0, b.y0, h, b.seed + 3)
        }
        wm.build(engine, scene, walls, castShadows = true)?.let { built += it }
        gm.build(engine, scene, glass, castShadows = false)?.let { built += it }
        lit.build(engine, scene, unlit, castShadows = false, receiveShadows = false)?.let { built += it }
    }

    /** The windows of one wall, from (x0, y0) to (x1, y1), facing outwards to the right. */
    private fun facade(glass: StaticMesh, lit: StaticMesh, x0: Float, y0: Float, x1: Float, y1: Float, h: Float, seed: Int) {
        val len = hypot(x1 - x0, y1 - y0)
        if (len < 4f) return
        val ex = (x1 - x0) / len
        val ey = (y1 - y0) / len
        // A hair off the wall, outwards.
        val nx = ey * 0.04f
        val ny = -ex * 0.04f
        val inset = 1.1f
        // Kept under the glow threshold: a whole street of lit windows would otherwise blind.
        val glow = if (time == TimeOfDay.Night) 0.78f else 0.5f
        fun pane(a: Float, e: Float, z0: Float, z1: Float, on: Boolean, warm: Int, k: Float = 1f) {
            val target = if (on) lit else glass
            if (on) target.color(warm, unit * glow * k)
            target.wall(x0 + ex * a + nx, y0 + ey * a + ny, x0 + ex * e + nx, y0 + ey * e + ny, z0, z1)
        }
        // The ground floor: a shop front.
        if (h > 6f) {
            // Shop windows, a door's width apart; some shops already shut after dark.
            val shops = max(1, ((len - inset * 2) / 4.2f).toInt())
            val w = (len - inset * 2) / shops
            for (k in 0 until shops) {
                val open = night && ((seed * 17 + k * 5) and 3) != 0
                pane(inset + k * w + 0.3f, inset + (k + 1) * w - 0.3f, KERB + 0.35f, KERB + 2.5f, open, if (time == TimeOfDay.Dusk) 0xC79A5A else 0xE8B66A, 0.8f)
            }
        }
        val floors = ((h - 2f) / 3.3f).toInt()
        val segs = max(1, min(8, (len / 3.4f).toInt()))
        val seg = (len - inset * 2) / segs
        for (f in 1 until floors) {
            val z0 = 1.1f + f * 3.3f
            val z1 = z0 + 1.5f
            if (z1 > h - 0.9f) break
            for (s in 0 until segs) {
                val share = if (time == TimeOfDay.Night) 4 else 2
                val on = night && ((seed * 31 + f * 7 + s * 13) and 7) < share
                pane(inset + s * seg + 0.35f, inset + (s + 1) * seg - 0.35f, z0, z1, on, if ((seed + f + s) % 3 == 0) 0xFFE2B0 else 0xFFC878)
            }
        }
    }

    /** A pole on the near right corner of each approach, an arm over the lane and the lamp head. */
    private fun buildLights(metal: MaterialInstance, heads: MaterialInstance) {
        val poles = StaticMesh()
        poles.color(0x30343A)
        val boxes = StaticMesh()
        boxes.color(0x15171A)
        forEachApproach { _, _, d, px, py, hx, hy ->
            poles.box(px - 0.09f, py - 0.09f, px + 0.09f, py + 0.09f, KERB, 5.6f)
            val ax0 = min(px, hx) - 0.06f
            val ax1 = max(px, hx) + 0.06f
            val ay0 = min(py, hy) - 0.06f
            val ay1 = max(py, hy) + 0.06f
            poles.box(ax0, ay0, ax1, ay1, 5.45f, 5.58f)
            // The head, its face towards drivers arriving going [d].
            val across = if (d.northSouth) 0.21f else 0.17f
            val along = if (d.northSouth) 0.17f else 0.21f
            boxes.box(hx - across, hy - along, hx + across, hy + along, 4.72f, 5.88f)
        }
        poles.build(engine, scene, metal, castShadows = true)?.let { built += it }
        boxes.build(engine, scene, heads, castShadows = true)?.let { built += it }
    }

    /** Calls [f] with each crossing, the way traffic arrives, its pole's foot and its lamp head. */
    private inline fun forEachApproach(f: (Int, Int, Dir, Float, Float, Float, Float) -> Unit) {
        for (i in 0 until CityMap.COLS) for (j in 0 until CityMap.ROWS) {
            val x = i * BLOCK
            val y = j * BLOCK
            for (d in Dir.entries) {
                if (i - d.dx !in 0 until CityMap.COLS || j - d.dy !in 0 until CityMap.ROWS) continue
                val r = d.right()
                val px = x - d.dx * (ROAD_HALF + 1.4f) + r.dx * (ROAD_HALF + 0.8f)
                val py = y - d.dy * (ROAD_HALF + 1.4f) + r.dy * (ROAD_HALF + 0.8f)
                val hx = x - d.dx * (ROAD_HALF + 1.4f) + r.dx * 1.9f
                val hy = y - d.dy * (ROAD_HALF + 1.4f) + r.dy * 1.9f
                f(i, j, d, px, py, hx, hy)
            }
        }
    }

    private fun setUpTrees() {
        val names = listOf("tree_0", "tree_1", "tree_2")
        val per = (CityMap.trees.size + names.size - 1) / names.size
        val sets = names.map { kit.loadMany("$it.glb", per) }
        val tm = engine.transformManager
        CityMap.trees.forEachIndexed { k, (x, y) ->
            val inst = sets[k % names.size][k / names.size]
            Mat4.place(m, x, y, KERB, k * 2.4f, scale = 0.75f + (k * 37 % 10) * 0.04f)
            tm.setTransform(tm.getInstance(inst.root), m)
            scene.addEntities(inst.entities)
        }
    }

    /** Street lamps at the middle of every street between two crossings, on alternate sides. */
    private fun setUpLamps() {
        data class Spot(val x: Float, val y: Float, val heading: Float)
        val spots = ArrayList<Spot>()
        val side = ROAD_HALF + 0.7f
        for (i in 0 until CityMap.COLS) for (j in 0 until CityMap.ROWS) {
            val x = i * BLOCK
            val y = j * BLOCK
            if (j < CityMap.ROWS - 1) {
                // A north-south street: the lamp east of it reaching west, or west of it reaching east.
                val my = y + BLOCK / 2
                var east = (i + j) % 2 == 0
                if (CityMap.blockAt(x + (if (east) side + 1f else -side - 1f), my)?.kind == CityMap.BlockKind.CarPark) east = !east
                spots += if (east) Spot(x + side, my, 0f) else Spot(x - side, my, PI.toFloat())
            }
            if (i < CityMap.COLS - 1) {
                val mx = x + BLOCK / 2
                var north = (i + j) % 2 == 1
                if (CityMap.blockAt(mx, y + (if (north) side + 1f else -side - 1f))?.kind == CityMap.BlockKind.CarPark) north = !north
                spots += if (north) Spot(mx, y + side, -PI.toFloat() / 2) else Spot(mx, y - side, PI.toFloat() / 2)
            }
        }
        val lamps = kit.loadMany("lamp.glb", spots.size)
        val tm = engine.transformManager
        // Where the lamp's light is, in the model: at the end of the arm, near the top.
        val bb = lamps[0].asset.boundingBox
        val reach = bb.center[0] - bb.halfExtent[0] * 0.85f
        val top = bb.center[1] + bb.halfExtent[1] - 0.35f
        spots.forEachIndexed { k, s ->
            Mat4.place(m, s.x, s.y, KERB, s.heading)
            tm.setTransform(tm.getInstance(lamps[k].root), m)
            scene.addEntities(lamps[k].entities)
            // The head in the world: the arm reaches along the model's -x.
            lampHeads += floatArrayOf(s.x + cos(s.heading) * reach, s.y - sin(s.heading) * reach, KERB + top)
        }
        // Lit only after dark.
        val glow = HashSet<MaterialInstance>()
        for (inst in lamps) for (e in inst.entities) {
            if (!rm.hasComponent(e)) continue
            val ri = rm.getInstance(e)
            for (p in 0 until rm.getPrimitiveCount(ri)) rm.getMaterialInstanceAt(ri, p).let { if (it.name == "LampGlow") glow += it }
        }
        for (mi in glow) if (!night) mi.emissive(0f, 0f, 0f)
    }

    private fun setUpTraffic() {
        for ((name, n) in TRAFFIC) {
            val list = kit.loadMany("car_$name.glb", n)
            lengths[name] = list[0].asset.boundingBox.halfExtent[2] * 2f
            carPools[name] = Pool(list.mapIndexed { k, inst -> carProp(engine, kit, scene, inst, "$name$k", carHeads) })
        }
    }

    /** The cars parked in the car parks: placed once, never moved. */
    private fun setUpParked() {
        val parked = CityMap.parkedCars
        val counts = HashMap<String, Int>()
        parked.indices.forEach { k -> shapeModel(PARKED_SHAPES[k % PARKED_SHAPES.size]).let { counts[it] = (counts[it] ?: 0) + 1 } }
        val sets = counts.mapValues { (name, n) -> ArrayDeque(kit.loadMany("car_$name.glb", n).toList()) }
        parked.forEachIndexed { k, b ->
            val name = shapeModel(PARKED_SHAPES[k % PARKED_SHAPES.size])
            val inst = sets.getValue(name).removeFirst()
            val prop = carProp(engine, kit, scene, inst, "parked$k", HashSet())
            val heading = if (b.vertical) (if (k % 2 == 0) 0f else PI.toFloat()) else PI.toFloat() / 2
            val len = inst.asset.boundingBox.halfExtent[2] * 2f
            Mat4.place(m, b.x, b.y, 0f, heading, scale = 4.3f / len)
            val tm = engine.transformManager
            tm.setTransform(tm.getInstance(inst.root), m)
            prop.shown.show(true)
            prop.paint?.baseColor(lin(PARKED_PAINT[k % PARKED_PAINT.size]))
            prop.tail?.emissive(0f, 0f, 0f)
        }
    }

    // ---------------------------------------------------------------- your car

    private fun setUpPlayer(paint: MaterialInstance, ground: MaterialInstance) {
        player = CityCarModel(engine, kit, scene, car, skins, paint, ground, carHeads)
        rig = kit.load("cockpit_city.glb")
        val tm = engine.transformManager
        for (name in listOf("Dash", "Wheel", "NeedleSpeed", "NeedleRev")) {
            val e = rig.getFirstEntityByName(name)
            if (e != 0) rigParts[name] = e
        }
        for (name in listOf("Wheel", "NeedleSpeed", "NeedleRev")) {
            val e = rigParts[name] ?: continue
            rigRest[e] = tm.getTransform(tm.getInstance(e), FloatArray(16))
        }
    }

    // ---------------------------------------------------------------- lights

    private fun setUpLights() {
        headlight = EntityManager.get().create()
        LightManager.Builder(LightManager.Type.FOCUSED_SPOT)
            .color(1f, 0.95f, 0.85f)
            .intensityCandela(0f)
            .falloff(45f)
            .spotLightCone(0.25f, 0.55f)
            .castShadows(false)
            .position(0f, 1f, 0f)
            .direction(0f, -0.1f, -1f)
            .build(engine, headlight)
        scene.addEntity(headlight)
        for (k in lampLights.indices) {
            val e = EntityManager.get().create()
            LightManager.Builder(LightManager.Type.POINT)
                .color(1f, 0.82f, 0.55f)
                .intensity(0f)
                .falloff(22f)
                .castShadows(false)
                .position(0f, -100f, 0f)
                .build(engine, e)
            scene.addEntity(e)
            lampLights[k] = e
        }
    }

    // ---------------------------------------------------------------- each frame

    override val still: Any? get() = if (simNow()?.status == CityStatus.Paused) viewNow() else null

    override fun update(frameTimeNanos: Long) {
        sim = simNow() ?: return
        viewMode = viewNow()
        val dt = if (lastNanos == 0L) 0f else ((frameTimeNanos - lastNanos) / 1e9f).coerceIn(0f, 0.1f)
        lastNanos = frameTimeNanos
        clock += dt
        wheelSpin = wheelRolls.at(WheelRolls.OWN, sim.x, sim.y, 0.34f, back = sim.speed < 0f)

        if (showcase) {
            orbit()
            placeTraffic()
            drawSignals()
        } else {
            placeCamera(dt)
            placeTraffic()
            placePlayer(dt)
            drawSignals()
            drawMarker()
        }
        wheelRolls.endFrame()
        lights()
        // The sky stays round the camera.
        Mat4.place(m, camX, camY, 0f, 0f)
        dome.transform(m)
    }

    private var camX = 0f
    private var camY = 0f
    /** How far round the town the camera sees cars and lights: further when circling above it. */
    private val sight = if (showcase) 420f else 260f

    /** The menus' camera: circling the middle of town, high up and looking down across it. */
    private fun orbit() {
        val angle = clock * 0.045f + 0.6f
        val mx = CityMap.width / 2
        val my = CityMap.height / 2
        val r = 150f
        camX = mx + sin(angle) * r
        camY = my + cos(angle) * r
        Mat4.place(m, camX, camY, 78f, angle + PI.toFloat(), 0f, -0.42f)
        camera.setModelMatrix(m)
        camera.setProjection(38.0, width.toDouble() / height, 0.5, 2500.0, Camera.Fov.VERTICAL)
    }

    private fun placeCamera(dt: Float) {
        val aspect = width.toDouble() / height
        // A knock shakes the camera for a moment.
        val since = sim.elapsed - sim.lastHitAt
        val shake = if (since in 0f..0.35f) (0.35f - since) * min(sim.lastImpact, 12f) * 0.01f else 0f
        val jx = shake * sin(clock * 61f)
        val jz = shake * cos(clock * 53f)
        if (viewMode == CityView.Cockpit) {
            chaseYaw = Float.NaN
            val (ex, ey, ez) = eye()
            camX = ex; camY = ey
            Mat4.place(m, ex + jx, ey, ez + jz, sim.heading, 0f, -0.1f)
            camera.setModelMatrix(m)
            camera.setProjection(54.0, aspect, 0.05, 2000.0, Camera.Fov.VERTICAL)
        } else {
            if (chaseYaw.isNaN()) chaseYaw = sim.heading
            else chaseYaw = CitySim.wrap(chaseYaw + CitySim.wrap(sim.heading - chaseYaw) * (1f - exp(-dt * 3.2f)))
            val tall = max(0f, eyeHeight() - 1.2f)
            val back = 8.6f + (car.length - 4.4f) + tall * 1.5f + min(abs(sim.speed), 30f) * 0.06f
            var bx = sim.x - sin(chaseYaw) * back
            var by = sim.y - cos(chaseYaw) * back
            // Don't let the camera sink into a building: pull it in towards the car.
            var tries = 0
            while (CityMap.solidAt(bx, by) && tries < 6) {
                bx = (bx + sim.x) / 2; by = (by + sim.y) / 2; tries++
            }
            camX = bx; camY = by
            Mat4.place(m, bx + jx, by, 3.9f + tall * 1.6f + jz, chaseYaw, 0f, -0.2f)
            camera.setModelMatrix(m)
            camera.setProjection(50.0, aspect, 0.2, 2000.0, Camera.Fov.VERTICAL)
        }
    }

    /** Where the driver's eyes are: a little ahead of the middle of the car, left of centre. */
    private fun eye(): Triple<Float, Float, Float> {
        val side = -0.37f
        val ahead = 0.1f
        val x = sim.x + sin(sim.heading) * ahead + cos(sim.heading) * side
        val y = sim.y + cos(sim.heading) * ahead - sin(sim.heading) * side
        return Triple(x, y, eyeHeight())
    }

    private fun eyeHeight(): Float = player?.eye ?: 1.2f

    private fun placeTraffic() {
        carPools.values.forEach { it.used = 0 }
        val blinkOn = (clock * 2.8f).toInt() % 2 == 0
        for (t in sim.traffic) {
            if (hypot(t.x - camX, t.y - camY) > sight) continue
            val name = trafficModel(t)
            val prop = carPools[name]?.take() ?: carPools["saloon"]?.take() ?: continue
            val len = lengths[name] ?: 4.4f
            Mat4.place(m, t.x, t.y, 0f, t.heading, scale = t.length / len)
            val tm = engine.transformManager
            tm.setTransform(tm.getInstance(prop.shown.instance.root), m)
            prop.shown.show(true)
            prop.axles.firstOrNull()?.let { prop.axles.roll(engine, wheelRolls.at(t.id, t.x, t.y, it.radius * t.length / len)) }
            val paint = TRAFFIC_PAINT[t.color % TRAFFIC_PAINT.size]
            prop.paint?.baseColor(lin(if (t.kind == 1) lighten(paint, 0.35f) else paint))
            val braking = t.braking || t.speed < 0.2f
            if (braking) prop.tail?.emissive(5f, 0.25f, 0.2f) else prop.tail?.emissive(if (night) 1.6f else 0.5f, 0.04f, 0.03f)
            prop.blink(scene, if (blinkOn) t.signal else 0)
        }
        carPools.values.forEach { it.hideRest() }
    }

    private fun trafficModel(t: TrafficCar) = when (t.kind) {
        2 -> "bus"
        1 -> "van"
        else -> shapeModel(TRAFFIC_SHAPES[t.id % TRAFFIC_SHAPES.size])
    }

    private fun placePlayer(dt: Float) {
        val cockpit = viewMode == CityView.Cockpit
        val k = if (sim.damage > 40f) 1f - (sim.damage - 40f) / 250f else 1f
        val reverse = sim.gear == Gear.Reverse && sim.throttle > 0f
        val tail = when {
            reverse -> REVERSING
            sim.brake > 0.05f -> BRAKING
            night -> TAIL_NIGHT
            else -> TAIL_DAY
        }
        player?.place(sim.x, sim.y, sim.heading, sim.wheelAngle, wheelSpin, cockpit, k, tail)
        val tm = engine.transformManager
        // The dashboard, wheel and dials, at the driver's eye.
        if (cockpit != rigShown) {
            rigShown = cockpit
            if (cockpit) scene.addEntities(rig.entities) else scene.removeEntities(rig.entities)
        }
        if (cockpit) {
            val (ex, ey, ez) = eye()
            Mat4.place(m, ex, ey, ez, sim.heading)
            tm.setTransform(tm.getInstance(rig.root), m)
            val ease = if (shownSpeed < 0f) 1f else min(1f, dt * 10f)
            shownSpeed += (abs(sim.speed) * 3.6f - shownSpeed) * ease
            turn("Wheel", -sim.steer * 2.4f)
            turn("NeedleSpeed", -dial(shownSpeed / 200f))
            turn("NeedleRev", -dial(0.15f + (if (sim.throttle > 0f) 0.35f else 0.05f) + (shownSpeed % 45f) / 45f * 0.4f))
        }
    }

    /** A needle's angle, clockwise from straight up, for a dial [t] (0..1) of the way round. */
    private fun dial(t: Float) = (-0.75f + 1.5f * t.coerceIn(0f, 1f)) * PI.toFloat()

    private fun turn(name: String, angle: Float) {
        val e = rigParts[name] ?: return
        val r = rigRest[e] ?: return
        Mat4.spinZ(m2, angle)
        Mat4.multiply(m, r, m2)
        val tm = engine.transformManager
        tm.setTransform(tm.getInstance(e), m)
    }

    /** The lit lamp of every traffic light near the camera, facing the drivers it is for. */
    private fun drawSignals() {
        signals.begin()
        forEachApproach { i, j, d, _, _, hx, hy ->
            if (hypot(hx - camX, hy - camY) > sight * 0.65f) return@forEachApproach
            val light = CityMap.light(i, j, d.northSouth, sim.clock)
            // The face is on the side the drivers come from.
            val fx = hx - d.dx * 0.18f
            val fy = hy - d.dy * 0.18f
            val r = d.right()
            for (k in 0 until 3) {
                val on = k == when (light) { CityMap.Light.Red -> 0; CityMap.Light.Amber -> 1; CityMap.Light.Green -> 2 }
                val c = when (k) { 0 -> 0xFF3B30; 1 -> 0xFFB020; else -> 0x34D058 }
                signals.color(c, unit * (if (on) 2.4f else 0.05f))
                signals.normal(-d.dx.toFloat(), -d.dy.toFloat(), 0f)
                val z = 5.6f - k * 0.36f
                val s = 0.13f
                val ax = fx - r.dx * s; val ay = fy - r.dy * s
                val bx = fx + r.dx * s; val by = fy + r.dy * s
                signals.quad(ax, ay, z - s, bx, by, z - s, bx, by, z + s, ax, ay, z + s)
            }
        }
        signals.end()
    }

    /** The bay to park in, the ring to stop in, the beacon over the target and the next gate. */
    private fun drawMarker() {
        marker.begin()
        marker.normal(0f, 0f, 1f)
        val pulse = 0.55f + 0.25f * sin(sim.clock * 4f)
        val mission = sim.mission
        mission.bay?.let { bay ->
            val ok = sim.parkedWell()
            marker.color(if (ok) 0x22C55E else 0xFACC15, unit * (0.4f + pulse * 0.4f))
            val hw = bay.width / 2
            val hl = bay.length / 2
            val t = 0.16f
            val z = 0.03f
            flat(bay.x - hw, bay.y - hl, bay.x + hw, bay.y - hl + t, z)
            flat(bay.x - hw, bay.y + hl - t, bay.x + hw, bay.y + hl, z)
            flat(bay.x - hw, bay.y - hl, bay.x - hw + t, bay.y + hl, z)
            flat(bay.x + hw - t, bay.y - hl, bay.x + hw, bay.y + hl, z)
            // Corner arrows pointing in.
            val c = 0.7f
            flat(bay.x - hw + t, bay.y - hl + t, bay.x - hw + c, bay.y - hl + t + 0.1f, z)
            flat(bay.x + hw - c, bay.y + hl - t - 0.1f, bay.x + hw - t, bay.y + hl - t, z)
        }
        val spot = sim.currentSpot
        if (spot != null && spot.stop) {
            marker.color(0x22C55E, unit * (0.4f + pulse * 0.4f))
            val n = 40
            for (k in 0 until n) {
                val a0 = k * 2 * PI.toFloat() / n
                val a1 = (k + 1) * 2 * PI.toFloat() / n
                val r0 = spot.radius - 0.35f
                val r1 = spot.radius
                marker.quad(
                    spot.x + sin(a0) * r0, spot.y + cos(a0) * r0, 0.04f,
                    spot.x + sin(a0) * r1, spot.y + cos(a0) * r1, 0.04f,
                    spot.x + sin(a1) * r1, spot.y + cos(a1) * r1, 0.04f,
                    spot.x + sin(a1) * r0, spot.y + cos(a1) * r0, 0.04f,
                )
            }
        }
        if (spot != null && !spot.stop) gate(spot.x, spot.y)
        if (!sim.isOver) beacon(sim.target.first, sim.target.second)
        marker.end()
    }

    private fun flat(x0: Float, y0: Float, x1: Float, y1: Float, z: Float) = marker.quad(x0, y0, z, x1, y0, z, x1, y1, z, x0, y1, z)

    /** A tall green column of light over the target, fading upwards. */
    private fun beacon(x: Float, y: Float) {
        val s = 0.35f
        val a = 0.42f + 0.12f * sin(sim.clock * 3f)
        val g = SceneLookColor.green
        for (k in 0 until 8) {
            val z0 = k * 4.5f
            val z1 = z0 + 4.5f
            val f0 = (1f - k / 8f) * a * unit
            val f1 = (1f - (k + 1) / 8f) * a * unit
            val cc = floatArrayOf(g[0] * f0, g[1] * f0, g[2] * f0, g[0] * f0, g[1] * f0, g[2] * f0, g[0] * f1, g[1] * f1, g[2] * f1, g[0] * f1, g[1] * f1, g[2] * f1)
            // Two crossed panels, so it reads from every side.
            marker.cornerColors(cc)
            marker.quad(x - s, y, z0, x + s, y, z0, x + s, y, z1, x - s, y, z1)
            marker.cornerColors(cc)
            marker.quad(x, y - s, z0, x, y + s, z0, x, y + s, z1, x, y - s, z1)
        }
    }

    /** Posts on each side of the street with a chequered banner across. */
    private fun gate(x: Float, y: Float) {
        val i = Math.round(x / BLOCK)
        val ns = abs(x - i * BLOCK) <= ROAD_HALF
        val ax = if (ns) x - ROAD_HALF else x
        val ay = if (ns) y else y - ROAD_HALF
        val bx = if (ns) x + ROAD_HALF else x
        val by = if (ns) y else y + ROAD_HALF
        val orange = unit * 0.6f
        marker.color(0xF97316, orange)
        val p = 0.15f
        for ((px, py) in listOf(ax to ay, bx to by)) {
            marker.quad(px - p, py, 0f, px + p, py, 0f, px + p, py, 5.2f, px - p, py, 5.2f)
            marker.quad(px, py - p, 0f, px, py + p, 0f, px, py + p, 5.2f, px, py - p, 5.2f)
        }
        val n = 8
        for (row in 0 until 2) for (k in 0 until n) {
            val t0 = k / n.toFloat()
            val t1 = (k + 1) / n.toFloat()
            val white = (k + row) % 2 == 0
            if (white) marker.color(0xF5F5F4, unit * 0.62f) else marker.color(0xF97316, orange)
            val z0 = 4.2f + row * 0.5f
            val z1 = z0 + 0.5f
            marker.quad(ax + (bx - ax) * t0, ay + (by - ay) * t0, z0, ax + (bx - ax) * t1, ay + (by - ay) * t1, z0, ax + (bx - ax) * t1, ay + (by - ay) * t1, z1, ax + (bx - ax) * t0, ay + (by - ay) * t0, z1)
        }
    }

    private fun lights() {
        val lm = engine.lightManager
        val li = lm.getInstance(headlight)
        if (night && !showcase) {
            val hx = sim.x + sin(sim.heading) * (car.length / 2)
            val hy = sim.y + cos(sim.heading) * (car.length / 2)
            lm.setPosition(li, hx, 0.75f, -hy)
            lm.setDirection(li, sin(sim.heading), -0.12f, -cos(sim.heading))
            lm.setIntensityCandela(li, look.headlight)
        } else {
            lm.setIntensityCandela(li, 0f)
        }
        // The street lamps nearest the camera light the road.
        if (!night || look.lampLumens <= 0f) return
        val nearest = lampHeads.sortedBy { hypot(it[0] - camX, it[1] - camY) }.take(lampLights.size)
        for (k in lampLights.indices) {
            val l = lm.getInstance(lampLights[k])
            val p = nearest.getOrNull(k)
            if (p == null) {
                lm.setIntensity(l, 0f)
                continue
            }
            lm.setPosition(l, p[0], p[2], -p[1])
            lm.setIntensity(l, look.lampLumens)
        }
    }

    // ---------------------------------------------------------------- tear down

    override fun tearDown() {
        scene.removeEntities(scene.entities)
        meshes.forEach { it.destroy(scene) }
        meshes.clear()
        built.forEach { it.destroy(engine, scene) }
        built.clear()
        player?.destroy()
        sky.destroy()
        val em = EntityManager.get()
        for (e in lampLights + headlight) {
            engine.destroyEntity(e)
            em.destroy(e)
        }
        kit.destroy()
        view.colorGrading = null
        engine.destroyColorGrading(colorGrading)
    }

    companion object {
        /** The pavements' height above the street. */
        const val KERB = 0.15f
        private const val LAMP_LIGHTS = 6

        /** The traffic's models and how many of each can be on screen at once. */
        private val REVERSING = floatArrayOf(4f, 3.8f, 3.5f)
        private val BRAKING = floatArrayOf(6f, 0.3f, 0.2f)
        private val TAIL_NIGHT = floatArrayOf(1.6f, 0.04f, 0.03f)
        private val TAIL_DAY = floatArrayOf(0.5f, 0.04f, 0.03f)

        private val TRAFFIC = listOf("hatch" to 8, "saloon" to 10, "suv" to 5, "coupe" to 5, "van" to 6, "bus" to 4)

        fun sceneryOf(time: TimeOfDay) = when (time) {
            TimeOfDay.Day -> Scenery.CityDay
            TimeOfDay.Dusk -> Scenery.CityDusk
            TimeOfDay.Night -> Scenery.CityNight
        }

        /** The town's car shapes as models: hatch, saloon, pickup, cab, coupé, van. */
        fun shapeModel(shape: Int) = when (shape) {
            0 -> "hatch"
            1 -> "saloon"
            2 -> "suv"
            3 -> "taxi"
            4 -> "coupe"
            else -> "van"
        }

        private fun lin(c: Color) = floatArrayOf(srgbToLinear(c.red), srgbToLinear(c.green), srgbToLinear(c.blue))
        private fun lighten(c: Color, k: Float) = Color(c.red + (1 - c.red) * k, c.green + (1 - c.green) * k, c.blue + (1 - c.blue) * k)
        private fun linear(argb: Long) = com.akagames.app.games.hd.linear(argb)
        private fun Color.toArgb(): Int = (((red * 255f).toInt() and 0xFF) shl 16) or (((green * 255f).toInt() and 0xFF) shl 8) or ((blue * 255f).toInt() and 0xFF)
    }
}

/** The beacon's green, in linear light. */
private object SceneLookColor {
    val green = SceneLook.lin(0x4ADE80)
}
