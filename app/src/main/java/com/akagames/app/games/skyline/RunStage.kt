package com.akagames.app.games.skyline

import android.content.Context
import com.akagames.app.games.hd.DynamicMesh
import com.akagames.app.games.hd.FilamentStage
import com.akagames.app.games.hd.GltfKit
import com.akagames.app.games.hd.Mat4
import com.akagames.app.games.hd.SceneLook
import com.akagames.app.games.hd.SkyRig
import com.akagames.app.games.hd.emissive
import com.akagames.app.games.hd.srgbToLinear
import com.akagames.app.games.hd.tangentFrame
import com.google.android.filament.Box
import com.google.android.filament.Camera
import com.google.android.filament.ColorGrading
import com.google.android.filament.Engine
import com.google.android.filament.EntityManager
import com.google.android.filament.IndexBuffer
import com.google.android.filament.MaterialInstance
import com.google.android.filament.RenderableManager
import com.google.android.filament.Scene
import com.google.android.filament.ToneMapper
import com.google.android.filament.VertexBuffer
import com.google.android.filament.View
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.IdentityHashMap
import kotlin.math.pow

/**
 * [Shape]s on the graphics chip. Each is sent there once, however many copies are seen, and the
 * copies are kept from frame to frame: a frame only says where they are.
 */
private class ShapeKit(private val engine: Engine, private val scene: Scene, private val material: (Stuff) -> MaterialInstance) : Placer {
    private inner class Model(val shape: Shape) {
        private val vb: VertexBuffer
        private val ib: IndexBuffer
        private var copies = IntArray(8)
        private var made = 0
        private var shown = 0
        private val casts = Thing.entries.none { it.shape === shape && !it.casts }
        var used = 0

        init {
            val n = shape.corners
            val data = ByteBuffer.allocateDirect(n * STRIDE * 4).order(ByteOrder.nativeOrder()).asFloatBuffer()
            val q = FloatArray(4)
            for (i in 0 until n) {
                val o = i * Shape.STRIDE
                val v = shape.v
                data.put(v[o]).put(v[o + 2]).put(-v[o + 1])
                tangentFrame(v[o + 3], v[o + 5], -v[o + 4], q)
                data.put(q)
                data.put(srgbToLinear(v[o + 6])).put(srgbToLinear(v[o + 7])).put(srgbToLinear(v[o + 8])).put(1f)
                data.put(0f).put(0f)
            }
            data.flip()
            vb = VertexBuffer.Builder().bufferCount(1).vertexCount(n)
                .attribute(VertexBuffer.VertexAttribute.POSITION, 0, VertexBuffer.AttributeType.FLOAT3, 0, STRIDE * 4)
                .attribute(VertexBuffer.VertexAttribute.TANGENTS, 0, VertexBuffer.AttributeType.FLOAT4, 12, STRIDE * 4)
                .attribute(VertexBuffer.VertexAttribute.COLOR, 0, VertexBuffer.AttributeType.FLOAT4, 28, STRIDE * 4)
                .attribute(VertexBuffer.VertexAttribute.UV0, 0, VertexBuffer.AttributeType.FLOAT2, 44, STRIDE * 4)
                .build(engine)
            vb.setBufferAt(engine, 0, data)
            ib = IndexBuffer.Builder().indexCount(shape.ix.size).bufferType(IndexBuffer.Builder.IndexType.USHORT).build(engine)
            val ix = ByteBuffer.allocateDirect(shape.ix.size * 2).order(ByteOrder.nativeOrder()).asShortBuffer()
            for (k in shape.ix) ix.put(k.toShort())
            ix.flip()
            ib.setBuffer(engine, ix)
        }

        private fun copy(): Int {
            val e = EntityManager.get().create()
            val lo = shape.low
            val hi = shape.high
            val b = RenderableManager.Builder(shape.parts.size)
                .boundingBox(Box((lo[0] + hi[0]) / 2, (lo[2] + hi[2]) / 2, -(lo[1] + hi[1]) / 2, (hi[0] - lo[0]) / 2 + 0.01f, (hi[2] - lo[2]) / 2 + 0.01f, (hi[1] - lo[1]) / 2 + 0.01f))
                .castShadows(casts)
                .receiveShadows(true)
            shape.parts.forEachIndexed { i, p ->
                b.geometry(i, RenderableManager.PrimitiveType.TRIANGLES, vb, ib, p.from, p.count).material(i, material(p.stuff))
            }
            b.build(engine, e)
            engine.transformManager.create(e)
            return e
        }

        /** Has [n] copies waiting. */
        fun stock(n: Int) {
            if (n > copies.size) copies = copies.copyOf(n)
            while (made < n) copies[made++] = copy()
        }

        fun put(m: FloatArray) {
            if (used == made) stock(made + 1)
            val tm = engine.transformManager
            tm.setTransform(tm.getInstance(copies[used]), m)
            used++
        }

        /** Shows the copies used this frame and no others. */
        fun settle() {
            while (shown < used) scene.addEntity(copies[shown++])
            while (shown > used) scene.remove(copies[--shown])
            used = 0
        }

        fun destroy() {
            for (i in 0 until made) {
                if (i < shown) scene.remove(copies[i])
                engine.destroyEntity(copies[i])
                EntityManager.get().destroy(copies[i])
            }
            engine.destroyVertexBuffer(vb)
            engine.destroyIndexBuffer(ib)
        }
    }

    private val models = IdentityHashMap<Shape, Model>()
    private val list = ArrayList<Model>()
    private val m = FloatArray(16)

    private fun model(shape: Shape) = models[shape] ?: Model(shape).also { models[shape] = it; list += it }

    /** Makes [n] copies of [shape] now, for a run to use. */
    fun stock(shape: Shape, n: Int) = model(shape).stock(n)

    /** Sends [shapes] to the chip now, so that the first one seen doesn't cost a frame. */
    fun ready(shapes: List<Shape>) = shapes.forEach { model(it) }

    override fun put(shape: Shape, pose: Pose) {
        // From x right, y ahead, z up to Filament's x right, y up, z towards you.
        val p = pose.m
        m[0] = p[0]; m[1] = p[8]; m[2] = -p[4]
        m[4] = p[2]; m[5] = p[10]; m[6] = -p[6]
        m[8] = -p[1]; m[9] = -p[9]; m[10] = p[5]
        m[12] = p[3]; m[13] = p[11]; m[14] = -p[7]; m[15] = 1f
        model(shape).put(m)
    }

    fun settle() { for (i in list.indices) list[i].settle() }

    fun forget(shapes: List<Shape>) = shapes.forEach { s -> models.remove(s)?.let { it.destroy(); list.remove(it) } }

    fun destroy() { list.forEach { it.destroy() }; list.clear(); models.clear() }

    private companion object {
        const val STRIDE = DynamicMesh.STRIDE
    }
}

/** What the run and the menu's turntable share: the materials, the light and the picture settings. */
internal abstract class ShapeStage(context: Context, private val first: SceneLook, private val background: Int?) : FilamentStage(context) {
    private lateinit var gltf: GltfKit
    private lateinit var shapes: ShapeKit
    protected lateinit var sky: SkyRig
    private lateinit var grading: ColorGrading
    private lateinit var lamp: MaterialInstance
    private lateinit var unlit: MaterialInstance
    protected val out: Placer get() = shapes
    private var last = 0L
    protected var dt = 0f
        private set

    override fun setUp() {
        gltf = GltfKit(context, engine)
        // Only the materials are read from a file, a very small one: every model is made in code.
        val donor = gltf.load("materials.glb")
        val rm = engine.renderableManager
        fun lend(name: String) = rm.getMaterialInstanceAt(rm.getInstance(donor.getFirstEntityByName(name)), 0)
        lamp = gltf.copy(lend("Matte"), "Lamp")
        unlit = lend("Unlit")
        val stuff = mapOf(Stuff.Matte to lend("Matte"), Stuff.Gloss to gltf.copy(lend("Paint"), "Gloss"), Stuff.Metal to gltf.copy(lend("Matte"), "Gold").apply {
            setParameter("metallicFactor", 0.55f); setParameter("roughnessFactor", 0.32f)
        }, Stuff.Gold to gltf.copy(lend("Matte"), "Coin").apply {
            // A little light of its own, so that coins are gold in any light.
            setParameter("metallicFactor", 0.25f); setParameter("roughnessFactor", 0.35f); emissive(0.34f, 0.2f, 0.01f)
        }, Stuff.Glow to lend("Glow"), Stuff.Lamp to lamp)
        shapes = ShapeKit(engine, scene) { stuff.getValue(it) }
        sky = SkyRig(engine, scene, first, background)
        grading = ColorGrading.Builder().toneMapper(ToneMapper.Filmic()).saturation(1.12f).build(engine)
        view.colorGrading = grading
        view.antiAliasing = View.AntiAliasing.FXAA
        view.dynamicResolutionOptions = View.DynamicResolutionOptions().apply {
            enabled = true
            minScale = 0.55f
            maxScale = 1f
            quality = View.QualityLevel.MEDIUM
        }
        dome = DynamicMesh(engine, 4000, unlit, scene, receiveShadows = false, fog = false, priority = 0)
        shapes.ready(shapesNeeded())
        stock { shape, n -> shapes.stock(shape, n) }
    }

    protected lateinit var dome: DynamicMesh
        private set

    protected abstract fun shapesNeeded(): List<Shape>

    /** Says how many copies of a shape to have ready before the first frame. */
    protected open fun stock(have: (Shape, Int) -> Unit) = Unit

    // Frames that came late, out of the last hundred or so; and how much has been given up for speed.
    private var counted = 0
    private var slow = 0f
    protected var eased = 0
        private set

    /**
     * Keeps it smooth on a slower phone: if frames keep coming late, the glow goes first, then the
     * finest dots, and last the shadows. Each is hard to miss at speed; a jerk is not.
     */
    private fun keepUp() {
        if (dt <= 0f || dt >= 0.1f || eased == EASES) return
        slow += dt
        if (++counted < 90) return
        val mean = slow / counted
        counted = 0; slow = 0f
        if (mean < LATE) return
        eased++
        when (eased) {
            1 -> glow(0f)
            2 -> view.dynamicResolutionOptions = view.dynamicResolutionOptions.apply { minScale = 0.4f; maxScale = 0.7f }
            3 -> view.setShadowingEnabled(false)
        }
    }

    private fun glow(strength: Float) {
        view.bloomOptions = View.BloomOptions().apply {
            enabled = strength > 0f && eased == 0
            this.strength = strength
            threshold = true
            resolution = 256
            levels = 5
        }
    }
    protected fun swap(old: List<Shape>, new: List<Shape>) { shapes.forget(old); shapes.ready(new) }

    /** Lays out this frame. */
    protected abstract fun draw()

    protected fun expose(look: SceneLook) {
        camera.setExposure(1f, 2f.pow(-look.ev100), 100f)
        if (look.night) lamp.emissive(0.62f, 0.36f, 0.1f) else lamp.emissive(0f, 0f, 0f)
        glow(look.bloom)
    }

    private companion object {
        const val EASES = 3
        /** Seconds a frame when it can be seen to jerk: under 50 a second. */
        const val LATE = 1f / 50f
    }

    override fun update(frameTimeNanos: Long) {
        dt = if (last == 0L) 0.016f else ((frameTimeNanos - last) / 1e9f).coerceIn(0f, 0.1f)
        last = frameTimeNanos
        keepUp()
        draw()
        shapes.settle()
    }

    override fun tearDown() {
        shapes.destroy()
        dome.destroy(scene)
        sky.destroy()
        gltf.destroy()
        view.colorGrading = null
        engine.destroyColorGrading(grading)
    }
}

/** A run over the roofs in full 3D. */
internal class RunStage(context: Context, private val simNow: () -> RunSim?, look: RunnerLook) : ShapeStage(context, RunSky.Morning.look, null) {
    override val still: Any? get() = simNow()?.takeIf { it.status == RunStatus.Paused || it.status == RunStatus.Over && it.overAge > RunViewModel.SETTLED }?.let { it to it.status }

    private val layout = RunScene(look)
    private val eye = RunCamera()
    private val m = FloatArray(16)
    private var painted = -1
    private var following: RunSim? = null

    override fun shapesNeeded() = layout.body.shapes + Thing.entries.filter { it != Thing.Stand && it != Thing.Shade }.map { it.shape }

    override fun stock(have: (Shape, Int) -> Unit) {
        // Made before the run, not in it: the light of each sky, and as many of each thing as a run ever shows.
        sky.ready(RunSky.entries.map { it.look })
        STOCK.forEach { (thing, n) -> have(thing.shape, n) }
    }

    override fun draw() {
        val sim = simNow() ?: return
        if (sim !== following) { following = sim; eye.reset(); layout.body.rest() }
        RunSky.at(sim.atS) { a, b, t -> sky.set(a.look, b.look, t) }
        if (painted != sky.version) {
            painted = sky.version
            expose(sky.look)
            sky.fog(view)
            sky.turn(0f, 1f)
            sky.paintDome(dome, 900f)
        }
        eye.follow(sim, dt)
        layout.calm = eased >= 2
        layout.lay(sim, dt, FAR, light = false, out)
        Mat4.place(m, eye.x, eye.y, -40f, 0f)
        dome.transform(m)
        Mat4.place(m, eye.x, eye.y, eye.z, 0f, 0f, -eye.down)
        camera.setModelMatrix(m)
        val aspect = width.toDouble() / height
        camera.setProjection(RunCamera.fov(aspect), aspect, 0.3, 1200.0, Camera.Fov.VERTICAL)
    }

    companion object {
        const val FAR = 155f
        /** The most of each thing at once on many runs. [RunRulesTest] counts them. */
        val STOCK: Map<Thing, Int> = mapOf(
            Thing.Vent to 12, Thing.Pipes to 12, Thing.Washing to 18, Thing.Drone to 3, Thing.Tank to 11, Thing.Stairs to 7,
            Thing.Coin to 28, Thing.CoinFar to 41, Thing.Magnet to 1, Thing.Star to 1, Thing.Shield to 1, Thing.Halo to 1, Thing.Spark to 28,
            Thing.ShieldOrb to 6, Thing.RoofA to 17, Thing.RoofB to 18, Thing.RoofC to 18, Thing.RoofD to 17, Thing.Edge to 3,
            Thing.BackEdge to 3, Thing.Chimney to 11, Thing.Plant to 11, Thing.Dish to 9, Thing.TowerA to 12, Thing.TowerB to 14,
            Thing.TowerC to 12, Thing.TowerD to 13, Thing.TowerE to 13, Thing.Street to 1,
            Thing.Wings to 1, Thing.WingLeft to 1, Thing.WingRight to 1, Thing.Barrel to 7,
            Thing.Gull to 12, Thing.GullLeft to 12, Thing.GullRight to 12, Thing.Dove to 3, Thing.DoveLeft to 3, Thing.DoveRight to 3,
            Thing.Pigeon to 6, Thing.Eagle to 3, Thing.EagleLeft to 3, Thing.EagleRight to 3, Thing.Bat to 12, Thing.BatLeft to 12,
            Thing.BatRight to 12, Thing.BalloonRed to 2, Thing.BalloonTeal to 2, Thing.Airship to 1,
        )
    }
}

/** The character on a turntable, in the menu. */
internal class RunnerStage(context: Context, private val lookNow: () -> RunnerLook) : ShapeStage(context, STUDIO, BACKDROP) {
    private var shown = lookNow()
    private var body = RunBody(shown)
    private val pose = Pose()
    private var t = 0f
    private var bright = false

    override fun shapesNeeded() = body.shapes + Thing.Stand.shape

    override fun draw() {
        if (!bright) { bright = true; expose(STUDIO); view.fogOptions = View.FogOptions().apply { enabled = false }; sky.turn(0f, 1f) }
        val look = lookNow()
        if (look != shown) {
            shown = look
            val new = RunBody(look)
            swap(body.shapes, new.shapes)
            body = new
            t = 0f
        }
        t += dt
        body.stand(t, out, turn(t))
        out.put(Thing.Stand.shape, pose.clear())
        camera.lookAt(0.0, 1.25, 4.3, 0.0, 0.84, 0.0, 0.0, 1.0, 0.0)
        val aspect = width.toDouble() / height
        if (aspect < 0.9) camera.setProjection(29.0, aspect, 0.1, 50.0, Camera.Fov.HORIZONTAL) else camera.setProjection(32.0, aspect, 0.1, 50.0, Camera.Fov.VERTICAL)
    }

    companion object {
        const val BACKDROP = 0x1B1E4B
        /** Faces you, looking a little to each side. */
        fun turn(t: Float) = 3.1416f + kotlin.math.sin(t * 0.55f) * 0.75f

        private val STUDIO = SceneLook(0xCFE0FF, 0xA9A4E0, 0x3A3768, 42f, 205f, 0xFFF3E2, 90_000f, 36_000f, 15f, 0f, 0.06f, false, "", 0f, 0f)
    }
}
