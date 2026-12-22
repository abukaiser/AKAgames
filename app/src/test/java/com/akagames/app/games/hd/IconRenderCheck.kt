package com.akagames.app.games.hd

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.akagames.app.games.moto.Bike
import com.akagames.app.games.racer.RacerCar
import com.akagames.app.games.racer.city.CarSkins
import com.akagames.app.games.racer.city.CityCar
import com.akagames.app.games.racer.city.hd.CityCarModel
import com.google.android.filament.Camera
import com.google.android.filament.ColorGrading
import com.google.android.filament.MaterialInstance
import com.google.android.filament.Renderer
import com.google.android.filament.ToneMapper
import com.google.android.filament.View
import org.junit.Assume.assumeTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File
import java.nio.ByteBuffer
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.pow
import kotlin.math.sin
import kotlin.math.tan

/**
 * Draws the small pictures of every car and bike for the garages' lists, in 3D on a clear
 * background, off the phone; see [RenderCheckKit] for how to run it. Each is written as
 * `<name>.rgba` (a line "w h", then the pixels); `art/moto3d/icons.py` turns them into the WebP
 * pictures in `res/drawable-nodpi`.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35])
class IconRenderCheck {
    /** One model to draw: [build] puts it in the scene, facing north with its middle on the ground at the origin. */
    private class IconStage(
        context: Context,
        /** Seen from this bearing (clockwise from straight ahead of it) and height, in radians. */
        private val bearing: Float,
        private val rise: Float,
        private val build: IconStage.(GltfKit, MaterialInstance, MaterialInstance) -> FloatArray,
    ) : FilamentStage(context) {
        lateinit var kit: GltfKit
        private lateinit var sky: SkyRig
        private lateinit var colorGrading: ColorGrading
        private var box = floatArrayOf(1f, 2f, 1.4f)
        val sceneRef get() = scene
        /** Run before the kit goes, to free what [build] made. */
        val cleanup = ArrayList<() -> Unit>()
        val engineRef get() = engine

        override fun setUp() {
            kit = GltfKit(context, engine)
            sky = SkyRig(engine, scene, STUDIO)
            // A clear background, so the picture sits on any card.
            scene.skybox = null
            renderer.clearOptions = Renderer.ClearOptions().apply {
                clear = true
                clearColor = doubleArrayOf(0.0, 0.0, 0.0, 0.0)
            }
            view.blendMode = View.BlendMode.TRANSLUCENT
            view.fogOptions = View.FogOptions().apply { enabled = false }
            colorGrading = ColorGrading.Builder().toneMapper(ToneMapper.Filmic()).build(engine)
            view.colorGrading = colorGrading
            view.antiAliasing = View.AntiAliasing.FXAA
            view.multiSampleAntiAliasingOptions = View.MultiSampleAntiAliasingOptions().apply {
                enabled = true
                sampleCount = 4
            }
            camera.setExposure(1f, 2f.pow(-STUDIO.ev100), 100f)
            sky.turn(0f, 1f)
            val donor = kit.load("materials.glb")
            val rm = engine.renderableManager
            fun lend(name: String) = rm.getMaterialInstanceAt(rm.getInstance(donor.getFirstEntityByName(name)), 0)
            box = build(kit, lend("Paint"), lend("Ground"))
        }

        override fun update(frameTimeNanos: Long) {
            // Half sizes across (x), along (y) and the full height (z), in metres.
            val (hx, hy, hz) = box
            val radius = kotlin.math.sqrt(hx * hx + hy * hy + (hz / 2) * (hz / 2))
            val aspect = width.toDouble() / height
            val fov = 24.0
            // Far enough back that the whole model fits across the picture's height.
            val d = radius / tan(Math.toRadians(fov / 2)).toFloat() * 1.0f / max(1f, (aspect / 2.2).toFloat())
            val ex = sin(bearing) * cos(rise) * d
            val ey = cos(bearing) * cos(rise) * d
            val ez = hz / 2 + sin(rise) * d
            camera.lookAt(ex.toDouble(), ez.toDouble(), -ey.toDouble(), 0.0, (hz * 0.45f).toDouble(), 0.0, 0.0, 1.0, 0.0)
            camera.setProjection(fov, aspect, 0.1, 200.0, Camera.Fov.VERTICAL)
        }

        override fun tearDown() {
            scene.removeEntities(scene.entities)
            cleanup.forEach { it() }
            sky.destroy()
            kit.destroy()
            view.colorGrading = null
            engine.destroyColorGrading(colorGrading)
        }
    }

    private fun shoot(name: String, w: Int, h: Int, bearing: Float, rise: Float, build: IconStage.(GltfKit, MaterialInstance, MaterialInstance) -> FloatArray) {
        if (!RenderCheckKit.wanted(name) && !RenderCheckKit.wanted("icons")) return
        val context = ApplicationProvider.getApplicationContext<Context>()
        val stage = IconStage(context, bearing, rise, build)
        val px = stage.renderOffscreen(w, h, 3)
        val out = File(RenderCheckKit.out, "$name.rgba")
        out.outputStream().use {
            it.write("$w $h\n".toByteArray())
            val bytes = ByteArray(w * h * 4)
            px.rewind()
            px.get(bytes)
            it.write(bytes)
        }
        stage.destroy()
    }

    @Test
    fun icons() {
        assumeTrue(RenderCheckKit.jni != null)
        RenderCheckKit.load()
        val context = ApplicationProvider.getApplicationContext<Context>()
        val skins = CarSkins(context)
        val m = FloatArray(16)
        // City Missions' cars, from the front left.
        for (car in CityCar.entries) {
            shoot("car3d_city_${car.name.lowercase()}", 420, 200, -0.85f, 0.3f) { _, paint, ground ->
                val model = CityCarModel(engineRef, kit, sceneRef, car, skins, paint, ground, HashSet())
                cleanup += { model.destroy() }
                model.place(0f, 0f, 0f, 0.3f, 0f, cockpit = false, tail = floatArrayOf(0.5f, 0.04f, 0.03f))
                val tall = if (car.fromPicture) model.eye + 0.1f else model.eye + 0.35f
                floatArrayOf(car.width / 2, car.length / 2, tall)
            }
        }
        // Highway Run's cars, likewise.
        for (car in RacerCar.entries) {
            shoot("car3d_highway_${car.name.lowercase()}", 420, 200, -0.85f, 0.3f) { kit, _, _ ->
                val a = kit.load("player_${car.name.lowercase()}.glb")
                val inside = setOf("Dash", "Wheel", "NeedleSpeed", "NeedleRev", "BlinkL", "BlinkR")
                sceneRef.addEntities(a.entities.filter { a.getName(it) !in inside }.toIntArray())
                Mat4.place(m, 0f, 0f, 0f, 0f)
                engineRef.transformManager.let { tm -> tm.setTransform(tm.getInstance(a.root), m) }
                val b = a.boundingBox
                floatArrayOf(b.halfExtent[0], b.halfExtent[2], b.center[1] + b.halfExtent[1])
            }
        }
        // Moto Rush's bikes, from the left side, a little ahead.
        for (bike in Bike.entries) {
            shoot("bike3d_${bike.name.lowercase()}", 400, 220, -1.25f, 0.22f) { kit, _, _ ->
                val a = kit.load("bike_${bike.style.name.lowercase()}.glb")
                // Just the bike: the rider stays in the garage.
                sceneRef.addEntities(a.entities.filter { (a.getName(it) ?: "").let { n -> !n.startsWith("Rider") && n != "Hands" } }.toIntArray())
                val rm = engineRef.renderableManager
                for (e in a.renderableEntities) {
                    val ri = rm.getInstance(e)
                    for (p in 0 until rm.getPrimitiveCount(ri)) {
                        val mi = rm.getMaterialInstanceAt(ri, p)
                        when (mi.name) {
                            "Paint" -> mi.baseColor(linear(bike.paint))
                            "Trim" -> mi.baseColor(linear(bike.accent))
                        }
                    }
                }
                Mat4.place(m, 0f, 0f, 0f, 0f)
                engineRef.transformManager.let { tm -> tm.setTransform(tm.getInstance(a.root), m) }
                val b = a.boundingBox
                floatArrayOf(b.halfExtent[0], b.halfExtent[2], 1.25f)
            }
        }
    }

    private companion object {
        /** A soft studio light: a pale sky above, a key light from the front left. */
        val STUDIO = SceneLook(
            0xC9D6E3, 0x8E9AA8, 0x1C2026, 50f, 300f, 0xFFF6EC, 80_000f, 34_000f, 15f,
            0f, 0f, false, "", 0f, 0f,
        )
    }
}
