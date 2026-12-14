package com.akagames.app.games.racer.city.hd

import android.content.Context
import com.akagames.app.games.hd.DynamicMesh
import com.akagames.app.games.hd.FilamentStage
import com.akagames.app.games.hd.GltfKit
import com.akagames.app.games.hd.SceneLook
import com.akagames.app.games.hd.SkyRig
import com.akagames.app.games.racer.city.CarSkins
import com.akagames.app.games.racer.city.CityCar
import com.google.android.filament.Camera
import com.google.android.filament.ColorGrading
import com.google.android.filament.MaterialInstance
import com.google.android.filament.ToneMapper
import com.google.android.filament.View
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.pow
import kotlin.math.sin

/**
 * City Missions' garage: the chosen car turning slowly on a lit turntable, drawn as in the drive.
 * Each car is built the first time it is shown and kept, so flicking through the garage is quick.
 */
internal class CityGarageStage(
    context: Context,
    private val skins: CarSkins?,
    private val carNow: () -> CityCar,
) : FilamentStage(context) {
    private lateinit var kit: GltfKit
    private lateinit var sky: SkyRig
    private lateinit var colorGrading: ColorGrading
    private lateinit var floor: DynamicMesh
    private lateinit var paint: MaterialInstance
    private lateinit var ground: MaterialInstance
    private val models = HashMap<CityCar, CityCarModel>()
    private val heads = HashSet<MaterialInstance>()
    private var shown: CityCarModel? = null
    private var start = 0L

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
        fun lend(name: String): MaterialInstance = rm.getMaterialInstanceAt(rm.getInstance(donor.getFirstEntityByName(name)), 0)
        paint = lend("Paint")
        ground = lend("Ground")
        floor = DynamicMesh(engine, 400, kit.copy(lend("Matte"), "Turntable"), scene, castShadows = false)
        // A round turntable, in two shades like a stage, with a lighter rim.
        floor.begin()
        floor.normal(0f, 0f, 1f)
        val n = 48
        for (k in 0 until n) {
            val a0 = 2 * PI.toFloat() * k / n
            val a1 = 2 * PI.toFloat() * (k + 1) / n
            floor.color(if (k % 2 == 0) 0x2E3440 else 0x2A3039)
            floor.quad(0f, 0f, 0.01f, sin(a0) * R, cos(a0) * R, 0.01f, sin(a1) * R, cos(a1) * R, 0.01f, 0f, 0f, 0.01f)
            floor.color(0x58606C)
            floor.quad(
                sin(a0) * R, cos(a0) * R, 0.01f, sin(a0) * (R + 0.2f), cos(a0) * (R + 0.2f), 0.01f,
                sin(a1) * (R + 0.2f), cos(a1) * (R + 0.2f), 0.01f, sin(a1) * R, cos(a1) * R, 0.01f,
            )
        }
        floor.end()
    }

    override fun update(frameTimeNanos: Long) {
        if (start == 0L) start = frameTimeNanos
        val car = carNow()
        val model = models.getOrPut(car) { CityCarModel(engine, kit, scene, car, skins, paint, ground, heads) }
        if (model !== shown) {
            shown?.hide()
            shown = model
        }
        val angle = ((frameTimeNanos - start) / 1e9f) * 0.5f + 2.3f
        model.place(0f, 0f, angle, 0.25f, 0f, cockpit = false, tail = TAIL)
        sky.turn(0f, 1f)

        // Tall cars are seen from a little further back.
        val back = 7.4 + (car.length - 4.4f) * 0.8 + (model.eye - 1.2f) * 1.6
        val aspect = width.toDouble() / height
        camera.lookAt(0.0, 1.9 + (model.eye - 1.2f), back, 0.0, 0.55, 0.0, 0.0, 1.0, 0.0)
        if (aspect < 1.2) {
            camera.setProjection(42.0, aspect, 0.1, 100.0, Camera.Fov.HORIZONTAL)
        } else {
            camera.setProjection(30.0, aspect, 0.1, 100.0, Camera.Fov.VERTICAL)
        }
    }

    override fun tearDown() {
        scene.removeEntities(scene.entities)
        models.values.forEach { it.destroy() }
        models.clear()
        floor.destroy(scene)
        sky.destroy()
        kit.destroy()
        view.colorGrading = null
        engine.destroyColorGrading(colorGrading)
    }

    companion object {
        private const val R = 3.3f
        private val TAIL = floatArrayOf(0.5f, 0.04f, 0.03f)

        /** A soft studio light: a pale sky above, a dark floor, a key light from the front left. */
        private val STUDIO = SceneLook(
            0xC9D6E3, 0x8E9AA8, 0x1C2026, 55f, 215f, 0xFFF6EC, 80_000f, 32_000f, 15f,
            0f, 0.05f, false, "", 0f, 0f,
        )
    }
}
