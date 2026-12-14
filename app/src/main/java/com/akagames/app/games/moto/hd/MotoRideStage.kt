package com.akagames.app.games.moto.hd

import android.content.Context
import com.akagames.app.games.moto.Bike
import com.akagames.app.games.moto.MotoCar
import com.akagames.app.games.moto.MotoCourse
import com.akagames.app.games.moto.MotoMode
import com.akagames.app.games.moto.MotoScene
import com.akagames.app.games.moto.MotoSim
import com.akagames.app.games.moto.MotoStatus
import com.akagames.app.games.moto.MotoVehicle
import com.akagames.app.games.moto.MotoView
import com.akagames.app.games.racer.city.TRAFFIC_PAINT
import com.google.android.filament.Camera
import com.google.android.filament.ColorGrading
import com.google.android.filament.EntityManager
import com.google.android.filament.LightManager
import com.google.android.filament.MaterialInstance
import com.google.android.filament.ToneMapper
import com.google.android.filament.View
import com.google.android.filament.gltfio.FilamentAsset
import com.google.android.filament.gltfio.FilamentInstance
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.ceil
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.sign
import kotlin.math.sin

/**
 * Moto Rush in 3D with Filament: the road laid out from the bike forwards and backwards along its
 * bends (so the world turns round you, as in the classic renderer), traffic and roadside models
 * from glTF files, a sky, sun, shadows and haze, the rider's view over the bars or the chase view.
 */
internal class MotoRideStage(
    context: Context,
    private val simNow: () -> MotoSim?,
    private val viewNow: () -> MotoView,
    private val course: MotoScene,
    private val bike: Bike,
) : FilamentStage(context) {
    private val look = SceneLook.of(course)

    private lateinit var kit: GltfKit
    private lateinit var sky: SkyRig
    private lateinit var colorGrading: ColorGrading

    // The road and what is laid along it, rebuilt every frame.
    private lateinit var road: DynamicMesh
    private lateinit var verge: DynamicMesh
    private lateinit var marks: DynamicMesh
    private lateinit var metal: DynamicMesh
    private lateinit var matte: DynamicMesh
    private lateinit var glow: DynamicMesh
    private lateinit var groundMesh: DynamicMesh
    private lateinit var dome: DynamicMesh
    private val meshes = ArrayList<DynamicMesh>()

    private lateinit var hills: FilamentAsset
    private lateinit var bikeAsset: FilamentAsset
    private val bikeParts = HashMap<String, Int>()
    private val wheelRest = HashMap<Int, FloatArray>()
    private val riderRest = HashMap<Int, FloatArray>()
    private var tailLamp: MaterialInstance? = null

    private val propPools = HashMap<String, Pool>()
    private val carPools = HashMap<String, Pool>()
    private var headlight = 0
    private val lamps = IntArray(LAMP_LIGHTS)

    // The road's centre line for this frame, in the bike's frame.
    private val rs = FloatArray(MAX_SAMPLES)
    private val rxs = FloatArray(MAX_SAMPLES)
    private val rys = FloatArray(MAX_SAMPLES)
    private val rhs = FloatArray(MAX_SAMPLES)
    private var rn = 0
    private var px = 0f
    private var py = 0f

    // Where the bike is in the world, built up as you ride, to keep the ground and sky still.
    private var absHeading = 0f
    private var absX = 0f
    private var absY = 0f
    private var lastS = Float.NaN

    private var lastNanos = 0L
    private var clock = 0f
    private var wheelSpin = 0f
    private var shade = 1f

    private val m = FloatArray(16)
    private val m2 = FloatArray(16)
    private val m3 = FloatArray(16)
    private val bikeWorld = FloatArray(16)

    // ---------------------------------------------------------------- set up

    override fun setUp() {
        kit = GltfKit(context, engine)
        sky = SkyRig(engine, scene, look)
        sky.fog(view)
        colorGrading = ColorGrading.Builder().toneMapper(ToneMapper.Filmic()).build(engine)
        view.colorGrading = colorGrading
        view.bloomOptions = View.BloomOptions().apply {
            enabled = true
            strength = look.bloom
            threshold = true
            levels = 6
        }
        view.dynamicResolutionOptions = View.DynamicResolutionOptions().apply {
            enabled = true
            minScale = 0.6f
            maxScale = 1f
            quality = View.QualityLevel.MEDIUM
        }
        view.antiAliasing = View.AntiAliasing.FXAA
        exposure(look.ev100)

        // Materials lent by a small file, for the meshes built here.
        val donor = kit.load("materials.glb")
        val rm = engine.renderableManager
        fun lend(name: String): MaterialInstance {
            val e = donor.getFirstEntityByName(name)
            return rm.getMaterialInstanceAt(rm.getInstance(e), 0)
        }
        val asphalt = lend("Asphalt")
        asphalt.setParameter("baseColorMap", kit.texture("asphalt.jpg"), GltfKit.repeating())
        val groundMat = lend("Ground")
        groundMat.setParameter("baseColorMap", kit.texture(look.groundTexture), GltfKit.repeating())
        val glowMat = lend("Glow")
        road = mesh(800, asphalt, castShadows = false)
        verge = mesh(800, lend("Matte"), castShadows = false)
        marks = mesh(6000, lend("Paint"), castShadows = false)
        metal = mesh(12000, lend("Metal"), castShadows = true)
        matte = mesh(8000, kit.copy(lend("Matte"), "Walls"), castShadows = true)
        glow = mesh(1200, glowMat, castShadows = false, receiveShadows = false)
        groundMesh = mesh(GROUND_N * GROUND_N * 4, groundMat, castShadows = false, priority = 2)
        dome = mesh(4000, lend("Unlit"), castShadows = false, receiveShadows = false, fog = false, priority = 0)
        sky.paintDome(dome, 1500f)

        // The far hills.
        hills = kit.load("hills_${course.name.lowercase()}.glb")
        scene.addEntities(hills.entities)
        for (e in hills.renderableEntities) {
            val ri = rm.getInstance(e)
            rm.setFogEnabled(ri, false)
            rm.setCastShadows(ri, false)
        }

        setUpBike()
        setUpTraffic()
        setUpProps()
        setUpLights()
    }

    private fun mesh(capacity: Int, mat: MaterialInstance, castShadows: Boolean, receiveShadows: Boolean = true, fog: Boolean = true, priority: Int = 4) =
        DynamicMesh(engine, capacity, mat, scene, castShadows, receiveShadows, fog, priority).also { meshes += it }

    private fun exposure(ev: Float) {
        camera.setExposure(1f, 2f.pow(-ev), 100f)
    }

    private fun setUpBike() {
        bikeAsset = kit.load("bike_${bike.style.name.lowercase()}.glb")
        scene.addEntities(bikeAsset.entities)
        val tm = engine.transformManager
        for (name in listOf("Body", "WheelF", "WheelR", "RiderBody", "RiderHead", "RiderArms", "Eye")) {
            val e = bikeAsset.getFirstEntityByName(name)
            if (e != 0) bikeParts[name] = e
        }
        for (name in listOf("WheelF", "WheelR")) {
            val e = bikeParts[name] ?: continue
            wheelRest[e] = tm.getTransform(tm.getInstance(e), FloatArray(16))
        }
        for (name in listOf("RiderBody", "RiderHead")) {
            val e = bikeParts[name] ?: continue
            riderRest[e] = tm.getTransform(tm.getInstance(e), FloatArray(16))
        }
        val paint = linear(bike.paint)
        val accent = linear(bike.accent)
        forEachMaterial(bikeAsset.renderableEntities) { _, _, mi ->
            when (mi.name) {
                "Paint" -> mi.baseColor(paint)
                "Trim" -> mi.baseColor(accent)
                "TailLamp" -> tailLamp = mi
                "HeadLamp" -> if (look.night) mi.emissive(6f, 5.6f, 4.8f)
            }
        }
    }

    /** Calls [f] with each renderable, primitive and material of [entities]. */
    private inline fun forEachMaterial(entities: IntArray, f: (Int, Int, MaterialInstance) -> Unit) {
        val rm = engine.renderableManager
        for (e in entities) {
            if (!rm.hasComponent(e)) continue
            val ri = rm.getInstance(e)
            for (p in 0 until rm.getPrimitiveCount(ri)) f(ri, p, rm.getMaterialInstanceAt(ri, p))
        }
    }

    private fun setUpTraffic() {
        val counts = mapOf("hatch" to 10, "saloon" to 10, "taxi" to 5, "coupe" to 6, "coupe2" to 6, "suv" to 8, "van" to 8, "lorry" to 7, "bus" to 6)
        for ((name, n) in counts) {
            val list = kit.loadMany("car_$name.glb", n)
            carPools[name] = Pool(list.mapIndexed { k, inst -> carProp(inst, "$name$k") })
        }
    }

    /** One car: its own paint and tail lights, so each can differ, and its indicators. */
    private fun carProp(inst: FilamentInstance, tag: String): Prop {
        val rm = engine.renderableManager
        var paint: MaterialInstance? = null
        var tail: MaterialInstance? = null
        for (e in inst.entities) {
            if (!rm.hasComponent(e)) continue
            val ri = rm.getInstance(e)
            for (p in 0 until rm.getPrimitiveCount(ri)) {
                val mi = rm.getMaterialInstanceAt(ri, p)
                when (mi.name) {
                    "Paint" -> {
                        val copy = paint ?: kit.copy(mi, "Paint$tag").also { paint = it }
                        rm.setMaterialInstanceAt(ri, p, copy)
                    }
                    "CarTail" -> {
                        val copy = tail ?: kit.copy(mi, "Tail$tag").also { tail = it }
                        rm.setMaterialInstanceAt(ri, p, copy)
                    }
                    "CarHead" -> if (look.night) mi.emissive(7f, 6.5f, 5f)
                }
            }
        }
        val asset = inst.asset
        val left = inst.entities.filter { asset.getName(it) == "BlinkL" }.toIntArray()
        val right = inst.entities.filter { asset.getName(it) == "BlinkR" }.toIntArray()
        return Prop(Shown(scene, inst), paint, tail, left, right)
    }

    /** The roadside models this scene uses, a pool of copies each. */
    private fun setUpProps() {
        val list = when (course) {
            MotoScene.Countryside -> listOf(
                "pine_0" to 9, "pine_1" to 9, "pine_2" to 9, "tree_0" to 9, "tree_1" to 6, "tree_2" to 9,
                "house_0" to 5, "house_1" to 5, "pole" to 8, "bush_0" to 10, "bush_1" to 10, "rock_0" to 5, "rock_1" to 5,
                "bridge" to 1,
            )
            MotoScene.Snow -> listOf("snowpine_0" to 16, "snowpine_1" to 16, "snowrock_0" to 12, "cabin_0" to 7, "bridge" to 1)
            MotoScene.City -> listOf("tower_0" to 18, "tower_1" to 18, "tower_2" to 18, "lamp" to 16)
            MotoScene.Desert -> listOf(
                "cactus_0" to 8, "cactus_1" to 8, "redrock_0" to 9, "redrock_1" to 9, "palm_0" to 4, "palm_1" to 4,
                "deadtree_0" to 6, "portal" to 2,
            )
        } + listOf("gantry" to 1)
        for ((name, n) in list) {
            propPools[name] = Pool(kit.loadMany("$name.glb", n).map { Prop(Shown(scene, it)) })
        }
    }

    private fun setUpLights() {
        headlight = EntityManager.get().create()
        LightManager.Builder(LightManager.Type.FOCUSED_SPOT)
            .color(1f, 0.95f, 0.85f)
            .intensityCandela(0f)
            .falloff(70f)
            .spotLightCone(0.18f, 0.42f)
            .castShadows(false)
            .position(0f, 1f, 0f)
            .direction(0f, -0.08f, -1f)
            .build(engine, headlight)
        scene.addEntity(headlight)
        if (look.lampLumens > 0f) {
            for (k in lamps.indices) {
                val e = EntityManager.get().create()
                LightManager.Builder(LightManager.Type.POINT)
                    .color(1f, 0.82f, 0.55f)
                    .intensity(0f)
                    .falloff(24f)
                    .castShadows(false)
                    .position(0f, -100f, 0f)
                    .build(engine, e)
                scene.addEntity(e)
                lamps[k] = e
            }
        }
    }

    override fun resized(width: Int, height: Int) = Unit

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
            if (s > sp + FAR) break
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
        if (s <= rs[0]) return 0
        if (s >= rs[rn - 1]) return rn - 2
        var lo = 0
        var hi = rn - 2
        while (lo < hi) {
            val mid = (lo + hi + 1) / 2
            if (rs[mid] <= s) lo = mid else hi = mid - 1
        }
        return lo
    }

    /** Sets [px], [py] to the point [s] metres along the road and [d] across it. Returns the heading there. */
    private fun at(s: Float, d: Float): Float {
        val i = index(s)
        val t = ((s - rs[i]) / (rs[i + 1] - rs[i])).coerceIn(-2f, 2f)
        val h = rhs[i] + (rhs[i + 1] - rhs[i]) * t
        px = rxs[i] + (rxs[i + 1] - rxs[i]) * t + cos(h) * d
        py = rys[i] + (rys[i + 1] - rys[i]) * t - sin(h) * d
        return h
    }

    /** Calls [f] for each piece of road between [sa] and [sb], split where the road's samples are. */
    private inline fun pieces(sa: Float, sb: Float, f: (Float, Float) -> Unit) {
        if (sb <= sa) return
        var a = max(sa, rs[0])
        val end = min(sb, rs[rn - 1])
        var i = index(a)
        while (a < end - 0.01f) {
            val b = min(end, if (i + 1 < rn) rs[i + 1] else end)
            if (b > a + 0.01f) f(a, b)
            a = b
            i++
            if (i >= rn - 1) {
                if (a < end - 0.01f) f(a, end)
                break
            }
        }
    }

    // A flat strip on the road between [sa] and [sb], [d0] to [d1] across, at height [z].
    private fun flat(mesh: DynamicMesh, sa: Float, sb: Float, d0: Float, d1: Float, z: Float, uScale: Float = 0f, vBase: Float = 0f, vScale: Float = 1f) {
        val ha = at(sa, 0f); val ax = px; val ay = py
        val hb = at(sb, 0f); val bx = px; val by = py
        val ca = cos(ha); val sa2 = sin(ha); val cb = cos(hb); val sb2 = sin(hb)
        val u0 = if (uScale > 0f) d0 / uScale else 0f
        val u1 = if (uScale > 0f) d1 / uScale else 1f
        val va = (sa - vBase) / vScale
        val vb = (sb - vBase) / vScale
        mesh.quad(
            ax + ca * d0, ay - sa2 * d0, z, u0, va,
            ax + ca * d1, ay - sa2 * d1, z, u1, va,
            bx + cb * d1, by - sb2 * d1, z, u1, vb,
            bx + cb * d0, by - sb2 * d0, z, u0, vb,
        )
    }

    // An upright wall along the road at [d] between [sa] and [sb], from [z0] to [z1], facing the road.
    private fun wall(mesh: DynamicMesh, sa: Float, sb: Float, d: Float, z0: Float, z1: Float, dOut: Float = d) {
        val h = at(sa, d); val ax = px; val ay = py
        at(sb, d); val bx = px; val by = py
        at(sa, dOut); val ax2 = px; val ay2 = py
        at(sb, dOut); val bx2 = px; val by2 = py
        val side = if (d > 0f) -1f else 1f
        mesh.normal(cos(h) * side, -sin(h) * side, 0f)
        mesh.quad(ax, ay, z0, bx, by, z0, bx2, by2, z1, ax2, ay2, z1)
    }

    // ---------------------------------------------------------------- the frame

    override fun update(frameTimeNanos: Long) {
        val sim = simNow() ?: return
        val viewMode = viewNow()
        val dt = if (lastNanos == 0L) 0f else ((frameTimeNanos - lastNanos) / 1e9f).coerceIn(0f, 0.1f)
        lastNanos = frameTimeNanos
        clock += dt
        val sp = sim.s
        follow(sp)
        layRoad(sp)
        wheelSpin = (wheelSpin + sim.speed * dt / 0.31f) % (2 * PI.toFloat())

        val inTunnel = MotoCourse.tunnelAt(course, sp) != null
        shade += ((if (inTunnel) 0f else 1f) - shade) * min(1f, dt * 2.5f)
        sky.turn(absHeading, shade)
        exposure(look.ev100 - (1f - shade) * max(0f, look.ev100 - 10.5f))

        buildGround()
        buildRoad(sim)
        buildSides(sim)
        placeThings(sim)
        placeTraffic(sim)
        placeBike(sim, viewMode)
        placeCamera(sim, viewMode)
        lights(sim, inTunnel)

        // The far hills and the sky stay put in the world as the road turns.
        val tm = engine.transformManager
        Mat4.turnY(m, absHeading)
        tm.setTransform(tm.getInstance(hills.root), m)
        dome.transform(m)
    }

    /** Builds up the bike's heading and position in the world from the road's bends. */
    private fun follow(sp: Float) {
        if (lastS.isNaN() || sp < lastS) {
            absHeading = 0f; absX = 0f; absY = 0f; lastS = 0f
        }
        if (sp - lastS > 20_000f) lastS = sp - 20_000f
        var h = absHeading
        var x = absX
        var y = absY
        MotoCourse.walk(lastS, sp, 6f, x, y, h) { _, wx, wy, wh -> x = wx; y = wy; h = wh }
        absHeading = h; absX = x; absY = y
        lastS = sp
    }

    /** The land: a wide grid round you, its texture fixed to the world. */
    private fun buildGround() {
        val g = groundMesh
        g.begin()
        g.normal(0f, 0f, 1f)
        if (look.night) g.color(0.55f, 0.55f, 0.6f) else g.color(1f, 1f, 1f)
        val r = 1400f
        val tile = 14f
        val c = cos(absHeading)
        val s = sin(absHeading)
        val baseX = floor(absX / (tile * 16f)) * tile * 16f
        val baseY = floor(absY / (tile * 16f)) * tile * 16f
        fun u(x: Float, y: Float) = (absX - baseX + c * x + s * y) / tile
        fun v(x: Float, y: Float) = (absY - baseY - s * x + c * y) / tile
        val n = GROUND_N
        // Finer near you, coarser far away.
        fun edge(k: Int): Float {
            val t = k.toFloat() / n * 2f - 1f
            return sign(t) * r * t * t
        }
        for (j in 0 until n) for (i in 0 until n) {
            val x0 = edge(i); val x1 = edge(i + 1)
            val y0 = edge(j); val y1 = edge(j + 1)
            g.quad(
                x0, y0, -0.03f, u(x0, y0), v(x0, y0),
                x1, y0, -0.03f, u(x1, y0), v(x1, y0),
                x1, y1, -0.03f, u(x1, y1), v(x1, y1),
                x0, y1, -0.03f, u(x0, y1), v(x0, y1),
            )
        }
        g.end()
    }

    private fun buildRoad(sim: MotoSim) {
        val half = MotoSim.ROAD_HALF
        val edge = half + MotoSim.SHOULDER
        val rail = MotoCourse.RAIL
        val s0 = rs[0]
        val s1 = rs[rn - 1]
        val vBase = floor(sim.s / 64f) * 64f

        road.begin()
        road.normal(0f, 0f, 1f)
        for (i in 0 until rn - 1) {
            road.color(0.86f, 0.86f, 0.86f)
            flat(road, rs[i], rs[i + 1], -edge, -half, 0.01f, 8f, vBase, 8f)
            flat(road, rs[i], rs[i + 1], half, edge, 0.01f, 8f, vBase, 8f)
            road.color(1f, 1f, 1f)
            flat(road, rs[i], rs[i + 1], -half, half, 0.01f, 8f, vBase, 8f)
        }
        road.end()

        // A strip of gravel or pavement under the rails.
        verge.begin()
        verge.normal(0f, 0f, 1f)
        when (course) {
            MotoScene.Countryside -> verge.color(0x8C8778)
            MotoScene.Snow -> verge.color(0xE9EDF2)
            MotoScene.City -> verge.color(0x6B6E74)
            MotoScene.Desert -> verge.color(0xB98E62)
        }
        val wide = if (course == MotoScene.City) 6f else 1.2f
        for (i in 0 until rn - 1) {
            flat(verge, rs[i], rs[i + 1], -rail - wide, -edge, 0.004f)
            flat(verge, rs[i], rs[i + 1], edge, rail + wide, 0.004f)
        }
        verge.end()

        // Lines: solid at the edges, dashed between lanes, yellow down the middle of a two-way road.
        marks.begin()
        marks.normal(0f, 0f, 1f)
        val z = 0.025f
        marks.color(0.92f, 0.92f, 0.9f)
        for (i in 0 until rn - 1) {
            flat(marks, rs[i], rs[i + 1], -half + 0.12f, -half + 0.27f, z)
            flat(marks, rs[i], rs[i + 1], half - 0.27f, half - 0.12f, z)
        }
        val two = sim.mode == MotoMode.TwoWay
        var k = floor(s0 / 12f).toInt()
        while (k * 12f < min(s1, sim.s + 260f)) {
            val a = k * 12f
            for (lane in 1 until MotoSim.LANES) {
                if (two && lane == 2) continue
                val d = -half + lane * MotoSim.LANE
                pieces(a, a + 4f) { pa, pb -> flat(marks, pa, pb, d - 0.07f, d + 0.07f, z) }
            }
            k++
        }
        if (two) {
            marks.color(0.86f, 0.62f, 0.05f)
            for (i in 0 until rn - 1) {
                flat(marks, rs[i], rs[i + 1], -0.2f, -0.08f, z)
                flat(marks, rs[i], rs[i + 1], 0.08f, 0.2f, z)
            }
        }
        if (sim.mode == MotoMode.TimeTrial) {
            val cs = sim.nextCheckpoint.toFloat()
            if (cs < s1) {
                for (q in 0 until 8) {
                    val d0 = -half + q * half / 4
                    if (q % 2 == 0) marks.color(0.92f, 0.92f, 0.9f) else marks.color(0.02f, 0.02f, 0.03f)
                    flat(marks, cs - 0.6f, cs, d0, d0 + half / 4, z + 0.002f)
                    if (q % 2 == 1) marks.color(0.92f, 0.92f, 0.9f) else marks.color(0.02f, 0.02f, 0.03f)
                    flat(marks, cs - 1.2f, cs - 0.6f, d0, d0 + half / 4, z + 0.002f)
                }
            }
        }
        marks.end()
    }

    /** Rails, barriers, snow banks and tunnels. */
    private fun buildSides(sim: MotoSim) {
        val rail = MotoCourse.RAIL
        val s0 = rs[0]
        val s1 = min(rs[rn - 1], sim.s + 300f)
        metal.begin()
        matte.begin()
        glow.begin()
        // The stretches outside tunnels get rails; inside, rock walls and a ceiling.
        val cuts = ArrayList<Float>()
        MotoCourse.tunnelsIn(course, s0, s1) { start ->
            cuts += start
            cuts += start + MotoCourse.TUNNEL_LENGTH
        }
        var a = s0
        var c = 0
        while (a < s1) {
            val tunnel = c < cuts.size && a >= cuts[c]
            val b = if (c < cuts.size) min(s1, if (tunnel) cuts[c + 1] else cuts[c]) else s1
            if (tunnel) {
                tunnelPiece(a, b)
                c += 2
            } else {
                railPiece(a, b, rail)
            }
            if (b <= a) break
            a = b
        }
        metal.end()
        matte.end()
        glow.end()
    }

    private fun railPiece(sa: Float, sb: Float, rail: Float) {
        if (course == MotoScene.City) {
            // A low concrete barrier, its top and its foot.
            matte.color(0x9AA0A8)
            pieces(sa, sb) { a, b ->
                for (side in SIDES) {
                    val d = side * rail
                    wall(matte, a, b, d, 0f, 0.8f, d + side * 0.06f)
                    matte.normal(0f, 0f, 1f)
                    flat(matte, a, b, if (side > 0) d + 0.06f else d - 0.32f, if (side > 0) d + 0.32f else d - 0.06f, 0.8f)
                }
            }
            return
        }
        pieces(sa, sb) { a, b ->
            for (side in SIDES) {
                val d = side * rail
                // The steel band, with a darker groove.
                metal.color(0.75f, 0.78f, 0.82f)
                wall(metal, a, b, d, 0.42f, 0.76f)
                metal.color(0.42f, 0.45f, 0.5f)
                wall(metal, a, b, d - side * 0.01f, 0.57f, 0.61f)
                if (course == MotoScene.Snow) {
                    // Snow piled against it.
                    matte.color(0xF4F7FA)
                    val bump = 0.35f + 0.1f * sin(a * 0.7f)
                    wall(matte, a, b, d + side * 0.25f, 0f, bump, d + side * 1.2f)
                }
            }
        }
        // Posts every four metres.
        metal.color(0.38f, 0.4f, 0.44f)
        var k = ceil(sa / 4f).toInt()
        while (k * 4f < sb) {
            val s = k * 4f
            for (side in SIDES) {
                val d = side * (rail + 0.12f)
                wall(metal, s, s + 0.12f, d, 0f, 0.72f)
                val h = at(s, d); val ax = px; val ay = py
                at(s, d + side * 0.12f)
                metal.normal(-sin(h), -cos(h), 0f)
                metal.quad(ax, ay, 0f, px, py, 0f, px, py, 0.72f, ax, ay, 0.72f)
            }
            k++
        }
    }

    private fun tunnelPiece(sa: Float, sb: Float) {
        val w = MotoCourse.RAIL + 1.5f
        val top = TUNNEL_TOP
        pieces(sa, sb) { a, b ->
            val band = (floor(a / 8f).toInt() % 2 == 0)
            matte.color(0x6E5646, if (band) 0.75f else 0.68f)
            for (side in SIDES) wall(matte, a, b, side * w, 0f, top)
            matte.color(0x6E5646, 0.5f)
            matte.normal(0f, 0f, -1f)
            flat(matte, a, b, -w, w, top)
            // A walkway kerb each side.
            matte.color(0xB8B0A4)
            matte.normal(0f, 0f, 1f)
            flat(matte, a, b, -w, -MotoCourse.RAIL + 0.4f, 0.2f)
            flat(matte, a, b, MotoCourse.RAIL - 0.4f, w, 0.2f)
        }
        // Lamps along the ceiling.
        glow.normal(0f, 0f, -1f)
        glow.color(1f, 1f, 1f)
        var k = ceil(sa / 16f).toInt()
        while (k * 16f + 3.5f < sb) {
            val s = k * 16f
            flat(glow, s + 1f, s + 3.5f, -0.5f, 0.5f, top - 0.05f)
            flat(glow, s + 1f, s + 3.5f, -w + 0.3f, -w + 0.8f, top - 0.45f)
            flat(glow, s + 1f, s + 3.5f, w - 0.8f, w - 0.3f, top - 0.45f)
            k++
        }
    }

    // ---------------------------------------------------------------- models along the road

    private fun put(prop: Prop, s: Float, d: Float, turn: Float, scale: Float = 1f, z: Float = 0f) {
        val h = at(s, d)
        Mat4.place(m, px, py, z, h + turn, scale = scale)
        val tm = engine.transformManager
        tm.setTransform(tm.getInstance(prop.shown.instance.root), m)
        prop.shown.show(true)
    }

    private fun placeThings(sim: MotoSim) {
        propPools.values.forEach { it.used = 0 }
        val sp = sim.s
        val s0 = sp - BEHIND + 4f
        val s1 = sp + FAR
        var tunnelFrom = Float.NaN
        MotoCourse.tunnelsIn(course, s0, s1) { start ->
            tunnelFrom = start
            // The rock face at each end: facing you on the way in, away from you on the way out.
            propPools["portal"]?.take()?.let { put(it, start, 0f, 0f) }
            propPools["portal"]?.take()?.let { put(it, start + MotoCourse.TUNNEL_LENGTH, 0f, PI.toFloat()) }
        }
        MotoCourse.bridgesIn(course, s0, s1) { bs -> propPools["bridge"]?.take()?.let { put(it, bs, 0f, 0f) } }
        if (sim.mode == MotoMode.TimeTrial) {
            val cs = sim.nextCheckpoint.toFloat()
            if (cs in s0..s1) propPools["gantry"]?.take()?.let { put(it, cs, 0f, 0f) }
        }

        var lampCount = 0
        var k = floor(s0 / MotoCourse.SLOT).toInt()
        while (k * MotoCourse.SLOT < s1) {
            if (!MotoCourse.clearedForTunnel(k, tunnelFrom)) {
                for (side in intArrayOf(-1, 1)) {
                    val hsh = MotoCourse.slotHash(course, k, side)
                    var kind = MotoCourse.slotKind(course, k, side, hsh)
                    val r = hsh % 100
                    // Bushes, rocks and dead trees fill some empty slots, in 3D only.
                    if (kind == MotoCourse.NOTHING) {
                        kind = when (course) {
                            MotoScene.Countryside -> if (r in 56..74) K_BUSH else if (r in 75..81) MotoCourse.ROCK else 0
                            MotoScene.Desert -> if (r in 34..39) K_DEAD else 0
                            else -> 0
                        }
                    }
                    if (kind == MotoCourse.NOTHING) continue
                    val s = MotoCourse.slotS(k, hsh)
                    val d = MotoCourse.slotD(kind, side, hsh)
                    val pick = (hsh shr 12)
                    val yaw = ((hsh shr 3) % 628) / 100f
                    val size = 0.8f + ((hsh shr 6) % 45) / 100f
                    when (kind) {
                        MotoCourse.PINE -> prop(pick, "pine_0", "pine_1", "pine_2")?.let { put(it, s, d, yaw, size) }
                        MotoCourse.TREE -> prop(pick, "tree_0", "tree_2", "tree_0", "tree_1")?.let { put(it, s, d, yaw, size) }
                        MotoCourse.HOUSE -> prop(pick, "house_0", "house_1")?.let { put(it, s, d, if (side < 0) 0f else PI.toFloat()) }
                        MotoCourse.POLE -> prop(pick, "pole")?.let { put(it, s, d, 0f) }
                        MotoCourse.SNOWPINE -> prop(pick, "snowpine_0", "snowpine_1")?.let { put(it, s, d, yaw, size) }
                        MotoCourse.ROCK -> when (course) {
                            MotoScene.Snow -> prop(pick, "snowrock_0")
                            MotoScene.Desert -> prop(pick, "redrock_0", "redrock_1")
                            else -> prop(pick, "rock_0", "rock_1")
                        }?.let { put(it, s, d, yaw, size) }
                        MotoCourse.CABIN -> prop(pick, "cabin_0")?.let { put(it, s, d, if (side < 0) 0f else PI.toFloat()) }
                        MotoCourse.TOWER -> prop(pick, "tower_0", "tower_1", "tower_2")?.let {
                            put(it, s, d, (hsh % 4) * PI.toFloat() / 2, 0.7f + ((hsh shr 5) % 60) / 100f)
                        }
                        MotoCourse.LAMP -> prop(pick, "lamp")?.let {
                            put(it, s, d, if (side > 0) 0f else PI.toFloat())
                            // Light the road under the nearest lamps ahead.
                            if (lampCount < lamps.size && look.lampLumens > 0f && s > sp - 10f) {
                                at(s, d - side * 2.5f)
                                val lm = engine.lightManager
                                val li = lm.getInstance(lamps[lampCount])
                                lm.setPosition(li, px, 8.9f, -py)
                                lm.setIntensity(li, look.lampLumens)
                                lampCount++
                            }
                        }
                        MotoCourse.CACTUS -> prop(pick, "cactus_0", "cactus_1")?.let { put(it, s, d, yaw, size) }
                        MotoCourse.PALM -> prop(pick, "palm_0", "palm_1")?.let { put(it, s, d, yaw, size) }
                        K_BUSH -> prop(pick, "bush_0", "bush_1")?.let { put(it, s, d * 0.75f, yaw, size) }
                        K_DEAD -> prop(pick, "deadtree_0")?.let { put(it, s, d, yaw, size) }
                    }
                }
            }
            k++
        }
        if (look.lampLumens > 0f) {
            val lm = engine.lightManager
            for (n in lampCount until lamps.size) lm.setIntensity(lm.getInstance(lamps[n]), 0f)
        }
        propPools.values.forEach { it.hideRest() }
    }

    private fun prop(pick: Int, vararg names: String): Prop? = propPools[names[pick % names.size]]?.take()

    private fun placeTraffic(sim: MotoSim) {
        carPools.values.forEach { it.used = 0 }
        val s0 = sim.s - BEHIND + 4f
        val s1 = sim.s + FAR
        val blinkOn = (clock * 2.8f).toInt() % 2 == 0
        for (c in sim.cars) {
            if (c.s < s0 || c.s > s1) continue
            val prop = carPools[model(c)]?.take() ?: continue
            put(prop, c.s, c.d, if (c.oncoming) PI.toFloat() else 0f)
            val paint = TRAFFIC_PAINT[c.color % TRAFFIC_PAINT.size]
            val k = if (c.kind == MotoVehicle.Van) 0.5f else 0f
            prop.paint?.baseColor(
                floatArrayOf(
                    srgbToLinear(paint.red + (1 - paint.red) * k),
                    srgbToLinear(paint.green + (1 - paint.green) * k),
                    srgbToLinear(paint.blue + (1 - paint.blue) * k),
                ),
            )
            if (c.braking) prop.tail?.emissive(5f, 0.25f, 0.2f) else prop.tail?.emissive(if (look.night) 1.6f else 0.6f, 0.04f, 0.03f)
            val side = if (c.targetLane < 0) 0 else if (c.targetLane > c.lane) 1 else -1
            prop.blink(scene, if (blinkOn) side else 0)
        }
        carPools.values.forEach { it.hideRest() }
    }

    /** Which model a car is drawn with. */
    private fun model(c: MotoCar) = when (c.kind) {
        MotoVehicle.Hatch -> "hatch"
        MotoVehicle.Saloon -> if (c.color % 5 == 0) "taxi" else "saloon"
        MotoVehicle.Coupe -> if (c.color % 2 == 0) "coupe" else "coupe2"
        MotoVehicle.Pickup -> "suv"
        MotoVehicle.Van -> "van"
        MotoVehicle.Lorry -> "lorry"
        MotoVehicle.Bus -> "bus"
    }

    // ---------------------------------------------------------------- the bike, the rider and the camera

    private fun placeBike(sim: MotoSim, viewMode: MotoView) {
        val crashed = sim.status == MotoStatus.Crashed
        val bikeYaw = atan2(sim.sideSpeed, max(sim.speed, 3f))
        val h = at(sim.s, sim.d) + bikeYaw
        val roll: Float
        val turn: Float
        if (crashed) {
            roll = min(sim.crashAge * 5f, 1f) * 1.4f * (if (sim.lean >= 0f) 1f else -1f)
            turn = sim.crashAge * 0.8f
        } else {
            roll = sim.lean
            turn = 0f
        }
        // Lying on its side, the bike rests on its bars and pegs rather than sinking into the road.
        val lift = if (crashed) abs(sin(roll)) * 0.18f else 0f
        Mat4.place(bikeWorld, px, py, lift, h + turn, roll)
        val tm = engine.transformManager
        tm.setTransform(tm.getInstance(bikeAsset.root), bikeWorld)

        for ((e, rest) in wheelRest) {
            Mat4.spinX(m2, -wheelSpin)
            Mat4.multiply(m, rest, m2)
            tm.setTransform(tm.getInstance(e), m)
        }
        // The rider: on the bike, or thrown off and tumbling along behind it.
        val thrown = crashed
        for ((e, rest) in riderRest) {
            if (thrown) {
                at(sim.s - 2.5f - min(sim.crashAge, 1.5f) * 2f, sim.d + 1.2f)
                val tumble = min(sim.crashAge * 6f, PI.toFloat() / 2) * (if (sim.lean >= 0f) -1f else 1f)
                Mat4.place(m2, px, py, 0.32f, h, tumble)
                // Rotate about the hips rather than the feet: drop the seat height first.
                Mat4.place(m3, 0f, 0.18f, -0.9f, 0f)
                Mat4.multiply(m, m2, m3)
                Mat4.invertRigid(m3, bikeWorld)
                Mat4.multiply(m2, m3, m)
                tm.setTransform(tm.getInstance(e), m2)
            } else {
                tm.setTransform(tm.getInstance(e), rest)
            }
        }
        // Over the bars you see the bike, not yourself (seen from the eye, your own shoulders and
        // arms would fill the middle of the view); from behind, all of you.
        val rider = viewMode == MotoView.Rider && !crashed
        for (name in listOf("RiderBody", "RiderHead", "RiderArms")) {
            val e = bikeParts[name] ?: continue
            val hide = rider || (thrown && name == "RiderArms")
            if (hide) scene.remove(e) else if (!scene.hasEntity(e)) scene.addEntity(e)
        }
        tailLamp?.let {
            if (crashed) it.emissive(0f, 0f, 0f) else if (sim.brake) it.emissive(6f, 0.3f, 0.2f) else it.emissive(1.2f, 0.05f, 0.04f)
        }
    }

    private fun placeCamera(sim: MotoSim, viewMode: MotoView) {
        val crashed = sim.status == MotoStatus.Crashed
        val bikeYaw = atan2(sim.sideSpeed, max(sim.speed, 3f))
        val aspect = width.toDouble() / height
        val tm = engine.transformManager
        if (viewMode == MotoView.Rider && !crashed) {
            val eye = bikeParts["Eye"]
            val ex: Float
            val ey: Float
            val ez: Float
            if (eye != null) {
                tm.getWorldTransform(tm.getInstance(eye), m2)
                ex = m2[12]; ey = -m2[14]; ez = m2[13]
            } else {
                at(sim.s - 0.15f, sim.d + sin(sim.lean) * 1.3f)
                ex = px; ey = py; ez = cos(sim.lean) * 1.34f
            }
            val h = at(sim.s, sim.d) + bikeYaw
            val kick = ((sim.kmh - 80f) / 220f).coerceIn(0f, 1f)
            Mat4.place(m, ex, ey, ez, h, sim.lean * 0.7f, -0.16f)
            camera.setModelMatrix(m)
            camera.setProjection(50.0 + 9.0 * kick, aspect, 0.05, 3000.0, Camera.Fov.VERTICAL)
        } else {
            val back = if (crashed) 6.5f + min(sim.crashAge, 2f) * 1.5f else 5.0f + min(sim.kmh, 200f) * 0.004f
            val up = if (crashed) 2.6f + min(sim.crashAge, 2f) * 0.6f else 2.0f
            val h = at(sim.s - back, sim.d * 0.85f)
            Mat4.place(m, px, py, up, h + bikeYaw * 0.4f, if (crashed) 0f else sim.lean * 0.15f, if (crashed) -0.22f else -0.16f)
            camera.setModelMatrix(m)
            camera.setProjection(46.0, aspect, 0.2, 3000.0, Camera.Fov.VERTICAL)
        }
    }

    private fun lights(sim: MotoSim, inTunnel: Boolean) {
        val lm = engine.lightManager
        val li = lm.getInstance(headlight)
        val on = (look.night || inTunnel || shade < 0.9f) && sim.status != MotoStatus.Crashed
        if (!on) {
            lm.setIntensityCandela(li, 0f)
            return
        }
        // At the headlamp, pointing ahead and a little down.
        val h = at(sim.s + 0.9f, sim.d) + atan2(sim.sideSpeed, max(sim.speed, 3f))
        lm.setPosition(li, px, 0.95f, -py)
        lm.setDirection(li, sin(h), -0.09f, -cos(h))
        val candela = if (look.night) look.headlight else 0f
        lm.setIntensityCandela(li, max(candela, (1f - shade) * 300_000f))
    }

    // ---------------------------------------------------------------- tear down

    override fun tearDown() {
        scene.removeEntities(scene.entities)
        meshes.forEach { it.destroy(scene) }
        meshes.clear()
        sky.destroy()
        val em = EntityManager.get()
        engine.destroyEntity(headlight)
        em.destroy(headlight)
        if (look.lampLumens > 0f) for (e in lamps) {
            engine.destroyEntity(e)
            em.destroy(e)
        }
        kit.destroy()
        view.colorGrading = null
        engine.destroyColorGrading(colorGrading)
    }

    // ---------------------------------------------------------------- pools

    /** One copy of a model, and for cars their own paint, tail lights and indicators. */
    private class Prop(
        val shown: Shown,
        val paint: MaterialInstance? = null,
        val tail: MaterialInstance? = null,
        private val left: IntArray = IntArray(0),
        private val right: IntArray = IntArray(0),
    ) {
        private var blinking = 2

        /** Shows the left (-1) or right (1) indicators, or neither (0). */
        fun blink(scene: com.google.android.filament.Scene, side: Int) {
            if (side == blinking) return
            blinking = side
            if (left.isNotEmpty()) if (side == -1) scene.addEntities(left) else scene.removeEntities(left)
            if (right.isNotEmpty()) if (side == 1) scene.addEntities(right) else scene.removeEntities(right)
        }

        fun hide() {
            shown.show(false)
            blinking = 2
        }
    }

    private class Pool(private val items: List<Prop>) {
        var used = 0

        fun take(): Prop? = if (used < items.size) items[used++] else null

        fun hideRest() {
            for (i in used until items.size) items[i].hide()
        }
    }

    companion object {
        private const val MAX_SAMPLES = 260
        private const val BEHIND = 30f
        private const val FAR = 420f
        private const val GROUND_N = 14
        private const val LAMP_LIGHTS = 6
        private const val TUNNEL_TOP = 7.2f
        private const val K_BUSH = 101
        private const val K_DEAD = 102
        private val SIDES = floatArrayOf(-1f, 1f)
    }
}
