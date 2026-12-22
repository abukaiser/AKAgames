package com.akagames.app.games.moto.hd

import com.akagames.app.games.hd.*
import android.content.Context
import com.akagames.app.games.moto.Bike
import com.google.android.filament.Camera
import com.google.android.filament.ColorGrading
import com.google.android.filament.MaterialInstance
import com.google.android.filament.ToneMapper
import com.google.android.filament.View
import com.google.android.filament.gltfio.FilamentAsset
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.pow
import kotlin.math.sin

/** The garage: the chosen bike and its rider turning slowly on a lit turntable. */
internal class GarageStage(context: Context, private val bikeNow: () -> Bike) : FilamentStage(context) {
    private lateinit var kit: GltfKit
    private lateinit var sky: SkyRig
    private lateinit var colorGrading: ColorGrading
    private lateinit var floor: DynamicMesh
    private var asset: FilamentAsset? = null
    private var shownBike: Bike? = null
    private var start = 0L
    private val m = FloatArray(16)

    override fun setUp() {
        kit = GltfKit(context, engine)
        sky = SkyRig(engine, scene, STUDIO, background = 0x0F131A)
        view.fogOptions = View.FogOptions().apply { enabled = false }
        colorGrading = ColorGrading.Builder().toneMapper(ToneMapper.Filmic()).build(engine)
        view.colorGrading = colorGrading
        view.bloomOptions = View.BloomOptions().apply {
            enabled = true
            strength = 0.05f
            threshold = true
        }
        view.antiAliasing = View.AntiAliasing.FXAA
        camera.setExposure(1f, 2f.pow(-STUDIO.ev100), 100f)

        val donor = kit.load("materials.glb")
        val rm = engine.renderableManager
        val e = donor.getFirstEntityByName("Matte")
        val matte: MaterialInstance = kit.copy(rm.getMaterialInstanceAt(rm.getInstance(e), 0), "Turntable")
        floor = DynamicMesh(engine, 400, matte, scene, castShadows = false)
        // A round turntable with a lighter rim.
        floor.begin()
        floor.normal(0f, 0f, 1f)
        val n = 48
        for (k in 0 until n) {
            val a0 = 2 * PI.toFloat() * k / n
            val a1 = 2 * PI.toFloat() * (k + 1) / n
            floor.color(0x2A3038)
            floor.quad(0f, 0f, 0.01f, sin(a0) * 2.2f, cos(a0) * 2.2f, 0.01f, sin(a1) * 2.2f, cos(a1) * 2.2f, 0.01f, 0f, 0f, 0.01f)
            floor.color(0x58606C)
            floor.quad(
                sin(a0) * 2.2f, cos(a0) * 2.2f, 0.01f, sin(a0) * 2.4f, cos(a0) * 2.4f, 0.01f,
                sin(a1) * 2.4f, cos(a1) * 2.4f, 0.01f, sin(a1) * 2.2f, cos(a1) * 2.2f, 0.01f,
            )
        }
        floor.end()
    }

    private fun show(bike: Bike) {
        val old = asset
        if (old != null && shownBike?.style == bike.style) {
            paint(old, bike)
            shownBike = bike
            return
        }
        if (old != null) {
            scene.removeEntities(old.entities)
            kit.unload(old)
        }
        val a = kit.load("bike_${bike.style.name.lowercase()}.glb")
        // The rider sits on the bike here; the hands seen only over the bars stay out.
        scene.addEntities(a.entities.filter { a.getName(it) != "Hands" }.toIntArray())
        paint(a, bike)
        asset = a
        shownBike = bike
    }

    private fun paint(a: FilamentAsset, bike: Bike) {
        val rm = engine.renderableManager
        val paint = linear(bike.paint)
        val accent = linear(bike.accent)
        for (e in a.renderableEntities) {
            val ri = rm.getInstance(e)
            for (p in 0 until rm.getPrimitiveCount(ri)) {
                val mi = rm.getMaterialInstanceAt(ri, p)
                when (mi.name) {
                    "Paint" -> mi.baseColor(paint)
                    "Trim" -> mi.baseColor(accent)
                }
            }
        }
    }

    override fun update(frameTimeNanos: Long) {
        if (start == 0L) start = frameTimeNanos
        val bike = bikeNow()
        if (bike != shownBike) show(bike)
        val a = asset ?: return
        val angle = ((frameTimeNanos - start) / 1e9f) * 0.5f + 2.3f
        Mat4.place(m, 0f, 0f, 0f, angle)
        val tm = engine.transformManager
        tm.setTransform(tm.getInstance(a.root), m)
        sky.turn(0f, 1f)

        val aspect = width.toDouble() / height
        camera.lookAt(0.0, 1.45, 5.2, 0.0, 0.62, 0.0, 0.0, 1.0, 0.0)
        if (aspect < 1.5) {
            camera.setProjection(33.0, aspect, 0.1, 100.0, Camera.Fov.HORIZONTAL)
        } else {
            camera.setProjection(22.0, aspect, 0.1, 100.0, Camera.Fov.VERTICAL)
        }
    }

    override fun tearDown() {
        scene.removeEntities(scene.entities)
        floor.destroy(scene)
        sky.destroy()
        kit.destroy()
        view.colorGrading = null
        engine.destroyColorGrading(colorGrading)
    }

    companion object {
        /** A soft studio light: a pale sky above, a dark floor, a key light from the front left. */
        private val STUDIO = SceneLook(
            0xC9D6E3, 0x8E9AA8, 0x1C2026, 55f, 215f, 0xFFF6EC, 80_000f, 28_000f, 15f,
            0f, 0.05f, false, "", 0f, 0f,
        )
    }
}
