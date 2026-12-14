package com.akagames.app.games.moto.hd

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.akagames.app.games.moto.Bike
import com.akagames.app.games.moto.BikeSpec
import com.akagames.app.games.moto.MotoMode
import com.akagames.app.games.moto.MotoScene
import com.akagames.app.games.moto.MotoSim
import com.akagames.app.games.moto.MotoView
import com.google.android.filament.Engine
import org.junit.Assume.assumeTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File
import kotlin.math.abs

/**
 * Draws the 3D ride and garage into images, off the phone, with Filament built for this computer
 * and a software Vulkan driver. Skipped unless `-Pmoto3d.jni=<folder with libfilament-jni.so and
 * libgltfio-jni.so>` is given; the images go to `-Pmoto3d.out` (default build/moto3d).
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35])
class MotoRenderCheck {
    private val jni = System.getProperty("moto3d.jni")?.takeIf { it.isNotBlank() }
    private val out = File(System.getProperty("moto3d.out")?.takeIf { it.isNotBlank() } ?: "build/moto3d").also { it.mkdirs() }

    private fun load() {
        System.load("$jni/libfilament-jni.so")
        System.load("$jni/libgltfio-jni.so")
        Filament3D.backend = Engine.Backend.VULKAN
    }

    /** Writes a plain PPM picture. (Read back through Vulkan, the rows already run top-down.) */
    private fun save(name: String, w: Int, h: Int, rgba: java.nio.ByteBuffer) {
        val px = ByteArray(w * h * 3)
        for (y in 0 until h) for (x in 0 until w) {
            val o = (y * w + x) * 4
            val p = (y * w + x) * 3
            px[p] = rgba.get(o)
            px[p + 1] = rgba.get(o + 1)
            px[p + 2] = rgba.get(o + 2)
        }
        File(out, "$name.ppm").outputStream().use {
            it.write("P6\n$w $h\n255\n".toByteArray())
            it.write(px)
        }
    }

    /** Steers towards whichever lane is clear furthest ahead. */
    private fun autopilot(sim: MotoSim): Float {
        fun clear(lane: Int): Float {
            val d = MotoSim.laneCenter(lane)
            return sim.cars
                .filter { abs(it.d - d) < MotoSim.LANE * 0.9f && it.s > sim.s - 6f }
                .minOfOrNull { it.s - sim.s } ?: 1000f
        }
        val here = (0 until MotoSim.LANES).minBy { abs(MotoSim.laneCenter(it) - sim.d) }
        val best = (0 until MotoSim.LANES)
            .filter { abs(it - here) <= 1 }
            .maxBy { clear(it) - abs(it - here) * 5f }
        return ((MotoSim.laneCenter(best) - sim.d) * 0.5f).coerceIn(-1f, 1f)
    }

    @Test
    fun rides() {
        assumeTrue(jni != null)
        load()
        val context = ApplicationProvider.getApplicationContext<Context>()
        val shots = (System.getProperty("moto3d.shots") ?: "all").split(",")
        val cases = listOf(
            Triple(MotoScene.Countryside, MotoView.Rider, Bike.Rookie),
            Triple(MotoScene.Countryside, MotoView.Chase, Bike.Raptor),
            Triple(MotoScene.Snow, MotoView.Chase, Bike.Ranger),
            Triple(MotoScene.City, MotoView.Rider, Bike.Storm),
            Triple(MotoScene.City, MotoView.Chase, Bike.Nomad),
            Triple(MotoScene.Desert, MotoView.Chase, Bike.Dart),
            Triple(MotoScene.Desert, MotoView.Rider, Bike.Classic),
        )
        for ((scene, view, bike) in cases) {
            val name = "${scene.name.lowercase()}_${view.name.lowercase()}"
            if ("all" !in shots && name !in shots) continue
            val mode = if (scene == MotoScene.City) MotoMode.TwoWay else MotoMode.Endless
            val sim = MotoSim(mode, scene, BikeSpec.of(bike), 5)
            sim.start()
            sim.throttle = true
            // Ride a little way, picking the clearest lane, so the traffic and bends show.
            val ride = (System.getProperty("moto3d.metres")?.toFloatOrNull() ?: 600f)
            var t = 0
            while (sim.s < ride && t < 4000) {
                sim.steer = autopilot(sim)
                sim.advance(1 / 30f)
                t++
                if (sim.isOver) break
            }
            val stage = MotoRideStage(context, { sim }, { view }, scene, bike)
            val w = 960
            val h = 432
            val px = stage.renderOffscreen(w, h, 3) { sim.advance(1 / 60f) }
            save(name, w, h, px)
            stage.destroy()
        }
    }

    @Test
    fun garage() {
        assumeTrue(jni != null)
        load()
        val context = ApplicationProvider.getApplicationContext<Context>()
        var bike = Bike.Raptor
        val stage = GarageStage(context) { bike }
        val px = stage.renderOffscreen(480, 480, 3)
        save("garage_raptor", 480, 480, px)
        bike = Bike.Nomad
        save("garage_nomad", 480, 480, stage.renderOffscreen(480, 480, 3))
        stage.destroy()
    }
}
