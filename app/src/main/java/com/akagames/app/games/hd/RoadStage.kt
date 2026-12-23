package com.akagames.app.games.hd

import android.content.Context
import androidx.compose.ui.graphics.Color
import com.akagames.app.games.moto.MotoCourse
import com.akagames.app.games.moto.MotoScene
import com.google.android.filament.ColorGrading
import com.google.android.filament.EntityManager
import com.google.android.filament.LightManager
import com.google.android.filament.MaterialInstance
import com.google.android.filament.Scene
import com.google.android.filament.ToneMapper
import com.google.android.filament.View
import com.google.android.filament.gltfio.FilamentAsset
import kotlin.math.PI
import kotlin.math.ceil
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.sign
import kotlin.math.sin

/**
 * A highway in 3D with Filament, shared by Moto Rush and Highway Dash: the road laid out from the
 * player forwards and backwards along its bends (so the world turns round the player, as in the
 * classic renderers), the land, rails, roadside models and traffic from glTF files, a sky, sun,
 * shadows and haze. A road can pass from one place into another ([sceneryAt], [nextChange]): the
 * light blends between them and the scenery changes where the next place begins.
 *
 * A game adds its own vehicle, its camera and its traffic through the abstract members.
 *
 * Positions along the road are `s` metres from the start; across it, `d` metres from the centre
 * line, right positive. The vehicle's frame has x right, y ahead, z up; Filament's is (x, z, -y).
 */
internal abstract class RoadStage(context: Context) : FilamentStage(context) {
    // ---------------------------------------------------------------- what a game supplies

    /** Every place this road can pass through; their models are loaded up front. */
    protected abstract val sceneries: List<Scenery>

    /** The place at [s]. */
    protected abstract fun sceneryAt(s: Float): Scenery

    /** Where the place next changes after [s], or infinity if it never does. */
    protected open fun nextChange(s: Float): Float = Float.POSITIVE_INFINITY

    /** The light starts turning into the next place this many metres before it. */
    protected open val blendLength = 250f

    /** The road's bend at [s], in 1/m. */
    protected abstract fun curvature(s: Float): Float

    protected open val lanes = 4
    protected open val laneWidth = 3.5f
    protected val roadHalf get() = lanes * laneWidth / 2
    protected open val shoulder = 1.4f
    protected open val rail get() = roadHalf + shoulder + 0.4f

    /** The start of each tunnel overlapping [s0]..[s1]; none unless a game has them. */
    protected open fun tunnels(s0: Float, s1: Float, out: MutableList<Float>) = Unit
    protected open val tunnelLength = MotoCourse.TUNNEL_LENGTH
    protected fun inTunnel(s: Float): Boolean {
        cutsTmp.clear()
        tunnels(s - tunnelLength, s, cutsTmp)
        return cutsTmp.any { s >= it && s <= it + tunnelLength }
    }

    /** Where bridges cross the road in [s0]..[s1]. */
    protected open fun bridges(s0: Float, s1: Float, out: MutableList<Float>) = Unit

    /** Models a game draws beyond the roadside ones, with how many copies of each. */
    protected open val extraProps: List<Pair<String, Int>> = emptyList()

    /** Reads this frame's game state into [sp], [twoWay] and [crashed]; false if there is none. */
    protected abstract fun readFrame(): Boolean

    /** Loads the player's vehicle. */
    protected abstract fun setUpPlayer()

    /** Calls [vehicle] for each car, van, lorry and bus on the road. */
    protected abstract fun placeVehicles()

    /** Moves the player's vehicle for this frame. */
    protected abstract fun placePlayer(dt: Float)

    /** Points the camera for this frame. */
    protected abstract fun placeCamera()

    /** Where the player's headlamps are and which way they point: sets [px], [py] and returns the heading. */
    protected abstract fun headlamp(): Float
    protected open val headlampHeight = 0.95f

    /** Called when the place turns dark enough for lamps, or light again. */
    protected open fun nightChanged(night: Boolean) = Unit

    /** Draws a game's own road markings into [marks] (between begin and end). */
    protected open fun extraMarks(marks: DynamicMesh) = Unit

    /** Places a game's own models along the road. */
    protected open fun extraThings() = Unit

    /** How far behind the player the road is laid and vehicles are drawn, in metres: further for mirrors. */
    protected open val behind: Float get() = BEHIND

    /** How far behind the player the roadside is filled in. */
    protected open val propsBehind: Float get() = BEHIND

    /** Called when the sky and the fog change, after the main view's fog is set. */
    protected open fun skyChanged() = Unit

    // ---------------------------------------------------------------- this frame

    /** The player's distance along the road, set by [readFrame]. */
    protected var sp = 0f
    protected var twoWay = false
    protected var crashed = false

    protected lateinit var kit: GltfKit
    protected lateinit var sky: SkyRig
    private lateinit var colorGrading: ColorGrading

    /** The light now, blended between places. */
    protected val look: SceneLook get() = sky.look
    private var night: Boolean? = null
    private var skyVersion = -1
    private var bloom = -1f

    private lateinit var road: DynamicMesh
    private lateinit var verge: DynamicMesh
    private lateinit var marks: DynamicMesh
    private lateinit var metal: DynamicMesh
    private lateinit var matte: DynamicMesh
    private lateinit var glow: DynamicMesh
    private lateinit var groundHere: DynamicMesh
    private lateinit var groundNext: DynamicMesh
    private lateinit var dome: DynamicMesh
    private val meshes = ArrayList<DynamicMesh>()
    private val groundMats = HashMap<String, MaterialInstance>()
    protected val rm get() = engine.renderableManager

    private val hills = HashMap<String, FilamentAsset>()
    private var hillsShown: FilamentAsset? = null

    protected val propPools = HashMap<String, Pool>()
    private val carPools = HashMap<String, Pool>()
    /** How far round every vehicle's wheels are, by its number; your own is [WheelRolls.OWN]. */
    protected val wheelRolls = WheelRolls()
    /** Seconds since the last frame. */
    protected var frameTime = 0f
        private set
    private val carHeads = HashSet<MaterialInstance>()
    private var headlight = 0
    private val lamps = IntArray(LAMP_LIGHTS)
    private var hasLamps = false

    // The road's centre line for this frame, in the player's frame.
    private val rs = FloatArray(MAX_SAMPLES)
    private val rxs = FloatArray(MAX_SAMPLES)
    private val rys = FloatArray(MAX_SAMPLES)
    private val rhs = FloatArray(MAX_SAMPLES)
    private var rn = 0
    protected var px = 0f
    protected var py = 0f

    // Where the player is in the world, built up as they go, to keep the ground and sky still.
    private var absHeading = 0f
    private var absX = 0f
    private var absY = 0f
    private var lastS = Float.NaN

    private var lastNanos = 0L
    protected var clock = 0f
        private set
    /** 1 in the open, falling towards 0 inside a tunnel. */
    protected var shade = 1f
        private set

    protected val m = FloatArray(16)
    protected val m2 = FloatArray(16)
    protected val m3 = FloatArray(16)
    private val cutsTmp = ArrayList<Float>()
    private val cuts = ArrayList<Float>()

    // ---------------------------------------------------------------- set up

    override fun setUp() {
        kit = GltfKit(context, engine)
        sky = SkyRig(engine, scene, SceneLook.of(sceneryAt(0f)))
        colorGrading = ColorGrading.Builder().toneMapper(ToneMapper.Filmic()).build(engine)
        view.colorGrading = colorGrading
        view.dynamicResolutionOptions = View.DynamicResolutionOptions().apply {
            enabled = true
            minScale = 0.6f
            maxScale = 1f
            quality = View.QualityLevel.MEDIUM
        }
        view.antiAliasing = View.AntiAliasing.FXAA

        // Materials lent by a small file, for the meshes built here.
        val donor = kit.load("materials.glb")
        fun lend(name: String): MaterialInstance {
            val e = donor.getFirstEntityByName(name)
            return rm.getMaterialInstanceAt(rm.getInstance(e), 0)
        }
        val asphalt = lend("Asphalt")
        asphalt.setParameter("baseColorMap", kit.texture("asphalt.jpg"), GltfKit.repeating())
        val groundMat = lend("Ground")
        for (texture in sceneries.map { SceneLook.of(it).groundTexture }.distinct()) {
            val mi = kit.copy(groundMat, "Ground_$texture")
            mi.setParameter("baseColorMap", kit.texture(texture), GltfKit.repeating())
            groundMats[texture] = mi
        }
        val firstGround = groundMats.getValue(SceneLook.of(sceneryAt(0f)).groundTexture)
        // Room for the road from well behind (for mirrors) to the far distance.
        road = mesh(1600, asphalt, castShadows = false)
        verge = mesh(1100, lend("Matte"), castShadows = false)
        marks = mesh(7000, lend("Paint"), castShadows = false)
        metal = mesh(16000, lend("Metal"), castShadows = true)
        matte = mesh(10000, kit.copy(lend("Matte"), "Walls"), castShadows = true)
        glow = mesh(1200, lend("Glow"), castShadows = false, receiveShadows = false)
        groundHere = mesh(GROUND_N * GROUND_N * 8, firstGround, castShadows = false, priority = 2)
        groundNext = mesh(GROUND_N * GROUND_N * 8, firstGround, castShadows = false, priority = 2)
        dome = mesh(4000, lend("Unlit"), castShadows = false, receiveShadows = false, fog = false, priority = 0)

        // The far hills of each place, shown one at a time.
        for (name in sceneries.map { it.hills }.distinct()) {
            val asset = kit.load(name)
            for (e in asset.renderableEntities) {
                val ri = rm.getInstance(e)
                rm.setFogEnabled(ri, false)
                rm.setCastShadows(ri, false)
            }
            hills[name] = asset
        }

        setUpPlayer()
        setUpTraffic()
        setUpProps()
        setUpLights()
    }

    protected fun mesh(capacity: Int, mat: MaterialInstance, castShadows: Boolean, receiveShadows: Boolean = true, fog: Boolean = true, priority: Int = 4) =
        DynamicMesh(engine, capacity, mat, scene, castShadows, receiveShadows, fog, priority).also { meshes += it }

    private fun exposure(ev: Float) {
        camera.setExposure(1f, 2f.pow(-ev), 100f)
    }

    /** Calls [f] with each renderable, primitive and material of [entities]. */
    protected inline fun forEachMaterial(entities: IntArray, f: (Int, Int, MaterialInstance) -> Unit) {
        for (e in entities) {
            if (!rm.hasComponent(e)) continue
            val ri = rm.getInstance(e)
            for (p in 0 until rm.getPrimitiveCount(ri)) f(ri, p, rm.getMaterialInstanceAt(ri, p))
        }
    }

    private fun setUpTraffic() {
        for ((name, n) in TRAFFIC) {
            val list = kit.loadMany("car_$name.glb", n)
            carPools[name] = Pool(list.mapIndexed { k, inst -> carProp(engine, kit, scene, inst, "$name$k", carHeads) })
        }
    }

    /** The roadside models of every place on this road, a pool of copies each. */
    private fun setUpProps() {
        val wanted = LinkedHashMap<String, Int>()
        for (scenery in sceneries) {
            val list = when (scenery.slots) {
                MotoScene.Countryside -> listOf(
                    "pine_0" to 9, "pine_1" to 9, "pine_2" to 9, "tree_0" to 9, "tree_1" to 6, "tree_2" to 9,
                    "house_0" to 5, "house_1" to 5, "pole" to 8, "bush_0" to 10, "bush_1" to 10, "rock_0" to 5, "rock_1" to 5,
                )
                MotoScene.Snow -> listOf("snowpine_0" to 16, "snowpine_1" to 16, "snowrock_0" to 12, "cabin_0" to 7)
                MotoScene.City -> listOf("tower_0" to 18, "tower_1" to 18, "tower_2" to 18, "lamp" to 16)
                MotoScene.Desert -> listOf(
                    "cactus_0" to 8, "cactus_1" to 8, "redrock_0" to 9, "redrock_1" to 9, "palm_0" to 4, "palm_1" to 4,
                    "deadtree_0" to 6,
                )
            }
            for ((name, n) in list) wanted[name] = max(wanted[name] ?: 0, n)
        }
        for ((name, n) in extraProps) wanted[name] = max(wanted[name] ?: 0, n)
        for ((name, n) in wanted) {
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
        hasLamps = sceneries.any { SceneLook.of(it).lampLumens > 0f }
        if (hasLamps) {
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

    // ---------------------------------------------------------------- the road's shape

    /** Lays out the road from just behind [sp] to the far distance, with the player at the origin facing +y. */
    private fun layRoad(sp: Float) {
        var s = sp - behind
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
                ahead < -40f -> 8f
                ahead < 40f -> 3f
                ahead < 120f -> 5f
                else -> 8f
            }
            h += curvature(s + step / 2) * step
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
    protected fun at(s: Float, d: Float): Float {
        val i = index(s)
        val t = ((s - rs[i]) / (rs[i + 1] - rs[i])).coerceIn(-2f, 2f)
        val h = rhs[i] + (rhs[i + 1] - rhs[i]) * t
        px = rxs[i] + (rxs[i + 1] - rxs[i]) * t + cos(h) * d
        py = rys[i] + (rys[i + 1] - rys[i]) * t - sin(h) * d
        return h
    }

    /** The first and last positions along the road laid out this frame. */
    protected val roadStart get() = rs[0]
    protected val roadEnd get() = rs[rn - 1]

    /** Calls [f] for each piece of road between [sa] and [sb], split where the road's samples are. */
    protected inline fun pieces(sa: Float, sb: Float, f: (Float, Float) -> Unit) {
        if (sb <= sa) return
        var a = max(sa, roadStart)
        val end = min(sb, roadEnd)
        var i = sampleIndex(a)
        while (a < end - 0.01f) {
            val b = min(end, if (i + 1 < sampleCount) sampleAt(i + 1) else end)
            if (b > a + 0.01f) f(a, b)
            a = b
            i++
            if (i >= sampleCount - 1) {
                if (a < end - 0.01f) f(a, end)
                break
            }
        }
    }

    protected fun sampleIndex(s: Float) = index(s)
    protected fun sampleAt(i: Int) = rs[i]
    protected val sampleCount get() = rn

    /** A flat strip on the road between [sa] and [sb], [d0] to [d1] across, at height [z]. */
    protected fun flat(mesh: DynamicMesh, sa: Float, sb: Float, d0: Float, d1: Float, z: Float, uScale: Float = 0f, vBase: Float = 0f, vScale: Float = 1f) {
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

    /** An upright wall along the road at [d] between [sa] and [sb], from [z0] to [z1], facing the road. */
    protected fun wall(mesh: DynamicMesh, sa: Float, sb: Float, d: Float, z0: Float, z1: Float, dOut: Float = d) {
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
        if (!readFrame()) return
        val dt = if (lastNanos == 0L) 0f else ((frameTimeNanos - lastNanos) / 1e9f).coerceIn(0f, 0.1f)
        lastNanos = frameTimeNanos
        clock += dt
        frameTime = dt
        follow(sp)
        layRoad(sp)

        // The light, blending into the next place over the road just before it.
        val here = sceneryAt(sp)
        val change = nextChange(sp)
        val next = if (change.isFinite()) sceneryAt(change + 1f) else here
        val t = if (next == here) 0f else ((sp - (change - blendLength)) / blendLength).coerceIn(0f, 1f)
        sky.set(SceneLook.of(here), SceneLook.of(next), t)
        val look = look
        if (sky.version != skyVersion) {
            skyVersion = sky.version
            sky.fog(view)
            sky.paintDome(dome, 1500f)
            skyChanged()
        }
        if (look.bloom != bloom) {
            bloom = look.bloom
            view.bloomOptions = View.BloomOptions().apply {
                enabled = true
                strength = look.bloom
                threshold = true
                levels = 6
            }
        }
        if (night != look.night) {
            night = look.night
            for (mi in carHeads) if (look.night) mi.emissive(7f, 6.5f, 5f) else mi.emissive(0f, 0f, 0f)
            nightChanged(look.night)
        }
        val tunnel = inTunnel(sp)
        shade += ((if (tunnel) 0f else 1f) - shade) * min(1f, dt * 2.5f)
        sky.turn(absHeading, shade)
        exposure(look.ev100 - (1f - shade) * max(0f, look.ev100 - 10.5f))
        showHills((if (t < 0.5f) here else next).hills)

        buildGround(here, next, change)
        buildRoad()
        buildSides()
        placeThings()
        carPools.values.forEach { it.used = 0 }
        placeVehicles()
        carPools.values.forEach { it.hideRest() }
        placePlayer(dt)
        wheelRolls.endFrame()
        placeCamera()
        lights(tunnel)

        // The far hills and the sky stay put in the world as the road turns.
        val tm = engine.transformManager
        Mat4.turnY(m, absHeading)
        hillsShown?.let { tm.setTransform(tm.getInstance(it.root), m) }
        dome.transform(m)
    }

    private fun showHills(name: String) {
        val want = hills[name] ?: return
        if (want === hillsShown) return
        hillsShown?.let { scene.removeEntities(it.entities) }
        scene.addEntities(want.entities)
        hillsShown = want
    }

    /** Builds up the player's heading and position in the world from the road's bends. */
    private fun follow(sp: Float) {
        if (lastS.isNaN() || sp < lastS) {
            absHeading = 0f; absX = 0f; absY = 0f; lastS = 0f
        }
        if (sp - lastS > 20_000f) lastS = sp - 20_000f
        var h = absHeading
        var x = absX
        var y = absY
        var s = lastS
        while (s < sp) {
            val d = min(6f, sp - s)
            h += curvature(s + d / 2) * d
            x += sin(h) * d
            y += cos(h) * d
            s += d
        }
        absHeading = h; absX = x; absY = y
        lastS = sp
    }

    /**
     * The land: a wide grid round the player, its texture fixed to the world. Past [change] (where
     * the next place begins) it is drawn with the next place's ground.
     */
    private fun buildGround(here: Scenery, next: Scenery, change: Float) {
        val hereTex = SceneLook.of(here).groundTexture
        val nextTex = SceneLook.of(next).groundTexture
        groundHere.material(groundMats.getValue(hereTex))
        groundNext.material(groundMats.getValue(nextTex))
        // The line across the road where the next place starts: points beyond it (along the road's
        // direction there) get the next ground.
        val split = nextTex != hereTex && change - sp < 1400f
        var lx = 0f
        var ly = 0f
        var dirX = 0f
        var dirY = 1f
        if (split) {
            val h = at(min(change, roadEnd), 0f)
            dirX = sin(h)
            dirY = cos(h)
            val beyond = max(0f, change - roadEnd)
            lx = px + dirX * beyond
            ly = py + dirY * beyond
        }
        val dim = if (SceneLook.of(here).night) 0.55f else 1f
        groundHere.begin()
        groundNext.begin()
        for (g in arrayOf(groundHere, groundNext)) {
            g.normal(0f, 0f, 1f)
            if (dim < 1f) g.color(dim, dim, dim + 0.05f) else g.color(1f, 1f, 1f)
        }
        val r = 1400f
        val tile = 14f
        val c = cos(absHeading)
        val s = sin(absHeading)
        val baseX = floor(absX / (tile * 16f)) * tile * 16f
        val baseY = floor(absY / (tile * 16f)) * tile * 16f
        fun u(x: Float, y: Float) = (absX - baseX + c * x + s * y) / tile
        fun v(x: Float, y: Float) = (absY - baseY - s * x + c * y) / tile
        val n = GROUND_N
        // Finer near the player, coarser far away.
        fun edge(k: Int): Float {
            val t = k.toFloat() / n * 2f - 1f
            return sign(t) * r * t * t
        }
        val xs = FloatArray(4)
        val ys = FloatArray(4)
        val ds = FloatArray(4)
        for (j in 0 until n) for (i in 0 until n) {
            xs[0] = edge(i); ys[0] = edge(j)
            xs[1] = edge(i + 1); ys[1] = edge(j)
            xs[2] = edge(i + 1); ys[2] = edge(j + 1)
            xs[3] = edge(i); ys[3] = edge(j + 1)
            var ahead = 0
            for (k in 0 until 4) {
                ds[k] = if (split) (xs[k] - lx) * dirX + (ys[k] - ly) * dirY else -1f
                if (ds[k] > 0f) ahead++
            }
            when (ahead) {
                0 -> groundQuad(groundHere, xs, ys, ::u, ::v)
                4 -> groundQuad(groundNext, xs, ys, ::u, ::v)
                else -> {
                    clipped(groundHere, xs, ys, ds, -1f, ::u, ::v)
                    clipped(groundNext, xs, ys, ds, 1f, ::u, ::v)
                }
            }
        }
        groundHere.end()
        groundNext.end()
    }

    private inline fun groundQuad(g: DynamicMesh, xs: FloatArray, ys: FloatArray, u: (Float, Float) -> Float, v: (Float, Float) -> Float) {
        g.quad(
            xs[0], ys[0], -0.03f, u(xs[0], ys[0]), v(xs[0], ys[0]),
            xs[1], ys[1], -0.03f, u(xs[1], ys[1]), v(xs[1], ys[1]),
            xs[2], ys[2], -0.03f, u(xs[2], ys[2]), v(xs[2], ys[2]),
            xs[3], ys[3], -0.03f, u(xs[3], ys[3]), v(xs[3], ys[3]),
        )
    }

    /** The part of a ground quad on one side of the line ([keep] -1 behind it, 1 beyond), as a fan. */
    private inline fun clipped(g: DynamicMesh, xs: FloatArray, ys: FloatArray, ds: FloatArray, keep: Float, u: (Float, Float) -> Float, v: (Float, Float) -> Float) {
        val ox = FloatArray(6)
        val oy = FloatArray(6)
        var n = 0
        for (k in 0 until 4) {
            val k2 = (k + 1) % 4
            val a = ds[k] * keep
            val b = ds[k2] * keep
            if (a >= 0f) { ox[n] = xs[k]; oy[n] = ys[k]; n++ }
            if ((a >= 0f) != (b >= 0f)) {
                val t = a / (a - b)
                ox[n] = xs[k] + (xs[k2] - xs[k]) * t
                oy[n] = ys[k] + (ys[k2] - ys[k]) * t
                n++
            }
        }
        var k = 1
        while (k + 1 < n) {
            // Quads of the fan; the last may fold its fourth corner onto its third.
            val k3 = min(k + 2, n - 1)
            g.quad(
                ox[0], oy[0], -0.03f, u(ox[0], oy[0]), v(ox[0], oy[0]),
                ox[k], oy[k], -0.03f, u(ox[k], oy[k]), v(ox[k], oy[k]),
                ox[k + 1], oy[k + 1], -0.03f, u(ox[k + 1], oy[k + 1]), v(ox[k + 1], oy[k + 1]),
                ox[k3], oy[k3], -0.03f, u(ox[k3], oy[k3]), v(ox[k3], oy[k3]),
            )
            k += 2
        }
    }

    private fun buildRoad() {
        val half = roadHalf
        val edge = half + shoulder
        val rail = rail
        val s0 = rs[0]
        val s1 = rs[rn - 1]
        val vBase = floor(sp / 64f) * 64f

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
        for (i in 0 until rn - 1) {
            val scenery = sceneryAt(rs[i])
            when (scenery.slots) {
                MotoScene.Countryside -> verge.color(0x8C8778)
                MotoScene.Snow -> verge.color(0xE9EDF2)
                MotoScene.City -> verge.color(0x6B6E74)
                MotoScene.Desert -> verge.color(0xB98E62)
            }
            val wide = if (scenery.isCity) 6f else 1.2f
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
        val middle = lanes / 2
        var k = floor(s0 / 12f).toInt()
        while (k * 12f < min(s1, sp + 260f)) {
            val a = k * 12f
            for (lane in 1 until lanes) {
                if (twoWay && lane == middle) continue
                val d = -half + lane * laneWidth
                pieces(a, a + 4f) { pa, pb -> flat(marks, pa, pb, d - 0.07f, d + 0.07f, z) }
            }
            k++
        }
        if (twoWay) {
            marks.color(0.86f, 0.62f, 0.05f)
            for (i in 0 until rn - 1) {
                flat(marks, rs[i], rs[i + 1], -0.2f, -0.08f, z)
                flat(marks, rs[i], rs[i + 1], 0.08f, 0.2f, z)
            }
        }
        extraMarks(marks)
        marks.end()
    }

    /** Rails, barriers, snow banks and tunnels. */
    private fun buildSides() {
        val s0 = rs[0]
        val s1 = min(rs[rn - 1], sp + 300f)
        metal.begin()
        matte.begin()
        glow.begin()
        // The stretches outside tunnels get rails; inside, rock walls and a ceiling.
        cuts.clear()
        cutsTmp.clear()
        tunnels(s0, s1, cutsTmp)
        for (start in cutsTmp) {
            cuts += start
            cuts += start + tunnelLength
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
                railPiece(a, b)
            }
            if (b <= a) break
            a = b
        }
        metal.end()
        matte.end()
        glow.end()
    }

    private fun railPiece(sa: Float, sb: Float) {
        val rail = rail
        pieces(sa, sb) { a, b ->
            val scenery = sceneryAt(a)
            if (scenery.isCity) {
                // A low concrete barrier, its top and its foot.
                matte.color(0x9AA0A8)
                for (side in SIDES) {
                    val d = side * rail
                    wall(matte, a, b, d, 0f, 0.8f, d + side * 0.06f)
                    matte.normal(0f, 0f, 1f)
                    flat(matte, a, b, if (side > 0) d + 0.06f else d - 0.32f, if (side > 0) d + 0.32f else d - 0.06f, 0.8f)
                }
            } else {
                for (side in SIDES) {
                    val d = side * rail
                    // The steel band, with a darker groove.
                    metal.color(0.75f, 0.78f, 0.82f)
                    wall(metal, a, b, d, 0.42f, 0.76f)
                    metal.color(0.42f, 0.45f, 0.5f)
                    wall(metal, a, b, d - side * 0.01f, 0.57f, 0.61f)
                    if (scenery == Scenery.Snow) {
                        // Snow piled against it.
                        matte.color(0xF4F7FA)
                        val bump = 0.35f + 0.1f * sin(a * 0.7f)
                        wall(matte, a, b, d + side * 0.25f, 0f, bump, d + side * 1.2f)
                    }
                }
            }
        }
        // Posts every four metres.
        metal.color(0.38f, 0.4f, 0.44f)
        var k = ceil(sa / 4f).toInt()
        while (k * 4f < sb) {
            val s = k * 4f
            k++
            if (sceneryAt(s).isCity) continue
            for (side in SIDES) {
                val d = side * (rail + 0.12f)
                wall(metal, s, s + 0.12f, d, 0f, 0.72f)
                val h = at(s, d); val ax = px; val ay = py
                at(s, d + side * 0.12f)
                metal.normal(-sin(h), -cos(h), 0f)
                metal.quad(ax, ay, 0f, px, py, 0f, px, py, 0.72f, ax, ay, 0.72f)
            }
        }
    }

    private fun tunnelPiece(sa: Float, sb: Float) {
        val w = rail + 1.5f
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
            flat(matte, a, b, -w, -rail + 0.4f, 0.2f)
            flat(matte, a, b, rail - 0.4f, w, 0.2f)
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

    /** Stands [prop] at [s], [d], turned [turn] from the road's direction there. */
    protected fun put(prop: Prop, s: Float, d: Float, turn: Float, scale: Float = 1f, z: Float = 0f) {
        val h = at(s, d)
        Mat4.place(m, px, py, z, h + turn, scale = scale)
        val tm = engine.transformManager
        tm.setTransform(tm.getInstance(prop.shown.instance.root), m)
        prop.shown.show(true)
    }

    private fun placeThings() {
        propPools.values.forEach { it.used = 0 }
        val s0 = sp - propsBehind + 4f
        val s1 = sp + FAR
        var tunnelFrom = Float.NaN
        cutsTmp.clear()
        tunnels(s0, s1, cutsTmp)
        for (start in cutsTmp) {
            tunnelFrom = start
            // The rock face at each end: facing the player on the way in, away on the way out.
            propPools["portal"]?.take()?.let { put(it, start, 0f, 0f) }
            propPools["portal"]?.take()?.let { put(it, start + tunnelLength, 0f, PI.toFloat()) }
        }
        cutsTmp.clear()
        bridges(s0, s1, cutsTmp)
        for (bs in cutsTmp) propPools["bridge"]?.take()?.let { put(it, bs, 0f, 0f) }
        extraThings()

        var lampCount = 0
        var k = floor(s0 / MotoCourse.SLOT).toInt()
        while (k * MotoCourse.SLOT < s1) {
            if (!MotoCourse.clearedForTunnel(k, tunnelFrom)) {
                val course = sceneryAt(k * MotoCourse.SLOT).slots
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
                    val d = MotoCourse.slotD(kind, side, hsh) - side * (MotoCourse.RAIL - rail)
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
                            if (hasLamps && lampCount < lamps.size && look.lampLumens > 0f && s > sp - 10f) {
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
        if (hasLamps) {
            val lm = engine.lightManager
            for (n in lampCount until lamps.size) lm.setIntensity(lm.getInstance(lamps[n]), 0f)
        }
        propPools.values.forEach { it.hideRest() }
    }

    private fun prop(pick: Int, vararg names: String): Prop? = propPools[names[pick % names.size]]?.take()

    /** True if [s] is on the stretch of road where vehicles are drawn. */
    protected fun drawn(s: Float) = s >= sp - behind + 4f && s <= sp + FAR

    /**
     * Draws one vehicle of [model] (hatch, saloon, taxi, coupe, coupe2, suv, van, lorry or bus) at
     * [s], [d], in [paint] lightened by [lighten], with its brake lights and an indicator (-1 left, 1 right).
     * If every [model] is already on the road, [fallback] is used instead.
     */
    protected fun vehicle(
        id: Int, model: String, s: Float, d: Float, oncoming: Boolean, paint: Color, lighten: Float, braking: Boolean, blink: Int,
        yaw: Float = 0f, scale: Float = 1f, fallback: String? = null, rolled: Float? = null,
    ) {
        if (!drawn(s)) return
        val prop = carPools[model]?.take() ?: fallback?.let { carPools[it]?.take() } ?: return
        put(prop, s, d, (if (oncoming) PI.toFloat() else 0f) + yaw, scale)
        prop.axles.firstOrNull()?.let {
            prop.axles.roll(engine, if (rolled != null) wheelRolls.by(id, rolled, it.radius) else wheelRolls.at(id, s, 0f, it.radius))
        }
        val k = lighten
        prop.paint?.baseColor(
            floatArrayOf(
                srgbToLinear(paint.red + (1 - paint.red) * k),
                srgbToLinear(paint.green + (1 - paint.green) * k),
                srgbToLinear(paint.blue + (1 - paint.blue) * k),
            ),
        )
        if (braking) prop.tail?.emissive(5f, 0.25f, 0.2f) else prop.tail?.emissive(if (look.night) 1.6f else 0.6f, 0.04f, 0.03f)
        val blinkOn = (clock * 2.8f).toInt() % 2 == 0
        prop.blink(scene, if (blinkOn) blink else 0)
    }

    private fun lights(tunnel: Boolean) {
        val lm = engine.lightManager
        val li = lm.getInstance(headlight)
        val on = (look.night || tunnel || shade < 0.9f) && !crashed
        if (!on) {
            lm.setIntensityCandela(li, 0f)
            return
        }
        // At the headlamp, pointing ahead and a little down.
        val h = headlamp()
        lm.setPosition(li, px, headlampHeight, -py)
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
        if (hasLamps) for (e in lamps) {
            engine.destroyEntity(e)
            em.destroy(e)
        }
        kit.destroy()
        view.colorGrading = null
        engine.destroyColorGrading(colorGrading)
    }

    // ---------------------------------------------------------------- pools

    // ---------------------------------------------------------------- the highway's roadside

    /** Each wind turbine's rotor and where it rests, found the first time it is placed. */
    private val rotors = HashMap<Prop, Pair<Int, FloatArray>>()

    /** Takes a copy of [name] and stands it at [s], [d], turned [turn] from the road. */
    private fun stand(name: String, s: Float, d: Float, turn: Float, scale: Float = 1f): Prop? {
        val prop = propPools[name]?.take() ?: return null
        put(prop, s, d, turn, scale)
        return prop
    }

    /**
     * A highway's roadside beyond the shared slots: rows of trees further back, fences and hay in
     * the fields, barns, wind turbines on the skyline, billboards, highway signs and street lights,
     * and big red rocks out in the desert. All decided by the place and a hash of where they stand,
     * so they are the same each time you pass.
     */
    protected fun highwayRoadside() {
        val s0 = sp - propsBehind + 4f
        val s1 = sp + RoadStage.FAR
        val pi = PI.toFloat()
        var k = floor(s0 / ROADSIDE_STEP).toInt()
        while (k * ROADSIDE_STEP < s1) {
            val s = k * ROADSIDE_STEP
            val near = s < sp + ROADSIDE_NEAR
            val scene = sceneryAt(s).slots
            for (side in intArrayOf(-1, 1)) {
                val h = MotoCourse.hash(k, 911 + side)
                val r = h % 100
                when (scene) {
                    MotoScene.Countryside -> {
                        // Fields fenced off in long runs, with hay bales here and there.
                        if (near && MotoCourse.hash(k / 6, 313 + side) % 3 != 0) stand("fence", s, side * (rail + 2.3f), 0f)
                        if (r < 7) stand("hay", s + 5f, side * (rail + 9f + (h shr 7) % 14), (h shr 3) % 628 / 100f)
                        if (r in 7..8 && k % 3 == 0) stand("barn", s, side * (rail + 30f + (h shr 7) % 20), if (side < 0) pi / 2 else -pi / 2)
                        if (r in 20..69) tree(s + 8f, side * (rail + 22f + (h shr 7) % 26), h, "pine_0", "tree_0", "pine_1", "tree_2", "bush_0", "bush_1")
                    }
                    MotoScene.Snow -> {
                        if (r < 70) tree(s + 6f, side * (rail + 20f + (h shr 7) % 28), h, "snowpine_0", "snowpine_1")
                    }
                    MotoScene.Desert -> {
                        if (r < 22 && k % 2 == 0) stand(if (h % 2 == 0) "redrock_0" else "redrock_1", s, side * (rail + 45f + (h shr 7) % 70), (h shr 3) % 628 / 100f, 3.5f + (h shr 5) % 30 / 10f)
                        if (r in 40..47) stand(if (h % 2 == 0) "palm_0" else "palm_1", s + 4f, side * (rail + 6f + (h shr 7) % 6), (h shr 3) % 628 / 100f)
                    }
                    MotoScene.City -> Unit
                }
                // Street lights along the highway out of town, staggered side to side.
                if (scene != MotoScene.City && near && (k + (if (side > 0) 0 else 2)) % 4 == 0) {
                    stand("hlamp", s, side * (rail + 1.1f), if (side > 0) 0f else pi)
                }
            }
            // Wind turbines on the skyline, in the country and the snow.
            if ((scene == MotoScene.Countryside || scene == MotoScene.Snow) && k % 5 == 0) {
                val h = MotoCourse.hash(k, 977)
                if (h % 100 < 55) {
                    val side = if (h % 2 == 0) -1 else 1
                    stand("turbine", s, side * (90f + (h shr 7) % 120), 0f)?.let { spin(it, k) }
                }
            }
            // A billboard every so often, angled towards you; signs at each kilometre and half.
            if (k % 30 == 12) {
                val h = MotoCourse.hash(k, 733)
                val side = if (h % 2 == 0) -1 else 1
                stand("billboard_${(k / 30) % 3}", s, side * (rail + 7f), side * 0.35f)
            }
            if (k % 50 == 25) stand("roadsign", s, rail + 2.6f, 0f)
            if (k % 25 == 0) stand("limit", s, rail + 1.3f, 0f)
            k++
        }
    }

    /** One of [names] (chosen by [h]) at [s], [d], turned and sized by the hash. */
    private fun tree(s: Float, d: Float, h: Int, vararg names: String) {
        stand(names[(h shr 9) % names.size], s, d, (h shr 3) % 628 / 100f, 0.9f + (h shr 6) % 50 / 100f)
    }

    /** Turns a wind turbine's rotor, each at its own angle. */
    private fun spin(prop: Prop, k: Int) {
        val (rotor, rest) = rotors.getOrPut(prop) {
            val inst = prop.shown.instance
            val e = inst.entities.firstOrNull { inst.asset.getName(it) == "Rotor" } ?: return
            val tm = engine.transformManager
            e to tm.getTransform(tm.getInstance(e), FloatArray(16))
        }
        Mat4.spinZ(m2, clock * 1.3f + k * 0.7f)
        Mat4.multiply(m3, rest, m2)
        val tm = engine.transformManager
        tm.setTransform(tm.getInstance(rotor), m3)
    }

    companion object {
        /** The roadside's extra things stand on a grid of this many metres. */
        const val ROADSIDE_STEP = 20f
        /** Fences and street lights are only placed this far ahead: beyond, they are lost in the haze. */
        const val ROADSIDE_NEAR = 300f

        /** The props [highwayRoadside] stands, and how many of each. */
        val HIGHWAY_PROPS = listOf(
            "turbine" to 8, "billboard_0" to 2, "billboard_1" to 2, "billboard_2" to 2, "fence" to 30, "hay" to 8,
            "barn" to 3, "roadsign" to 2, "limit" to 2, "hlamp" to 18,
            // More of the shared trees and rocks, for the rows further back.
            "pine_0" to 18, "pine_1" to 18, "tree_0" to 18, "tree_2" to 16, "bush_0" to 16, "bush_1" to 16,
            "snowpine_0" to 34, "snowpine_1" to 34, "redrock_0" to 16, "redrock_1" to 16, "palm_0" to 8, "palm_1" to 8,
        )
        private const val MAX_SAMPLES = 260
        const val BEHIND = 30f
        const val FAR = 420f
        private const val GROUND_N = 14
        private const val LAMP_LIGHTS = 6
        private const val TUNNEL_TOP = 7.2f
        private const val K_BUSH = 101
        private const val K_DEAD = 102
        private val SIDES = floatArrayOf(-1f, 1f)

        /** The traffic's models and how many of each can be on screen at once. */
        val TRAFFIC = listOf(
            "hatch" to 10, "saloon" to 10, "taxi" to 5, "coupe" to 6, "coupe2" to 6, "suv" to 8, "van" to 8, "lorry" to 7, "bus" to 6,
        )
    }
}
