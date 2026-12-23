package com.akagames.app.games.moto.hd

import com.akagames.app.games.hd.*
import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.akagames.app.games.moto.Bike
import com.akagames.app.games.moto.BikeSpec
import com.akagames.app.games.moto.MotoMode
import com.akagames.app.games.moto.MotoScene
import com.akagames.app.games.moto.MotoSim
import com.akagames.app.games.moto.MotoView
import org.junit.Assume.assumeTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import kotlin.math.abs

/**
 * Draws the 3D ride and garage into images, off the phone, with Filament built for this computer
 * and a software Vulkan driver; see [RenderCheckKit] for how to run it.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35])
class MotoRenderCheck {
    private val jni = RenderCheckKit.jni

    private fun load() = RenderCheckKit.load()

    private fun save(name: String, w: Int, h: Int, rgba: java.nio.ByteBuffer) = RenderCheckKit.save(name, w, h, rgba)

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
        val cases = listOf(
            Triple(MotoScene.Countryside, MotoView.Rider, Bike.Rookie),
            Triple(MotoScene.Countryside, MotoView.Chase, Bike.Raptor),
            Triple(MotoScene.Snow, MotoView.Chase, Bike.Ranger),
            Triple(MotoScene.City, MotoView.Rider, Bike.Storm),
            Triple(MotoScene.City, MotoView.Chase, Bike.Nomad),
            Triple(MotoScene.Desert, MotoView.Chase, Bike.Dart),
            Triple(MotoScene.Desert, MotoView.Rider, Bike.Classic),
        ).map { (scene, view, bike) -> listOf(scene, view, bike, "${scene.name.lowercase()}_${view.name.lowercase()}") } +
            // Over the bars on every style: the dashboard and mirrors.
            listOf(
                MotoScene.Countryside to Bike.Rookie, MotoScene.City to Bike.Breeze, MotoScene.Desert to Bike.Dart,
                MotoScene.Countryside to Bike.Nomad, MotoScene.Snow to Bike.Classic, MotoScene.Desert to Bike.Ranger,
                MotoScene.City to Bike.Raptor, MotoScene.Countryside to Bike.Voyager,
            ).map { (scene, bike) -> listOf(scene, MotoView.Rider, bike, "rider_${bike.style.name.lowercase()}") }
        for ((scene, view, bike, name) in cases.map { Quad(it[0] as MotoScene, it[1] as MotoView, it[2] as Bike, it[3] as String) }) {
            if (!RenderCheckKit.wanted(name)) continue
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
            val px = stage.renderOffscreen(w, h, RenderCheckKit.frames) { sim.advance(1 / 60f) }
            save(name, w, h, px)
            stage.destroy()
        }
    }

    private data class Quad(val scene: MotoScene, val view: MotoView, val bike: Bike, val name: String)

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
        // Every style, when asked for.
        if (System.getProperty("moto3d.shots")?.contains("garage_all") == true) {
            for (b in listOf(Bike.Rookie, Bike.Breeze, Bike.Dart, Bike.Classic, Bike.Ranger, Bike.Voyager, Bike.Storm)) {
                bike = b
                save("garage_${b.style.name.lowercase()}", 480, 480, stage.renderOffscreen(480, 480, 3))
            }
        }
        stage.destroy()
    }
}
