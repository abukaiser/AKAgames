package com.akagames.app.games.moto

import android.graphics.Bitmap
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.CanvasDrawScope
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.LayoutDirection
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File
import kotlin.math.abs

/** Draws the ride and the bikes to pictures in build/screenshots, and checks they are drawn. */
@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35])
class MotoLookTest {
    private fun draw(w: Int, h: Int, name: String, renderer: MotoRenderer = MotoRenderer(), block: DrawScope.(MotoRenderer) -> Unit): Bitmap {
        val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        CanvasDrawScope().draw(Density(2f), LayoutDirection.Ltr, androidx.compose.ui.graphics.Canvas(bmp.asImageBitmap()), Size(w.toFloat(), h.toFloat())) {
            block(renderer)
        }
        val dir = File("build/screenshots").apply { mkdirs() }
        File(dir, "$name.png").outputStream().use { bmp.compress(Bitmap.CompressFormat.PNG, 100, it) }
        return bmp
    }

    /** A ride a little way in, with traffic around you. */
    private fun ride(mode: MotoMode, scene: MotoScene, bike: Bike, at: Float = 2600f, lean: Float = 0f): MotoSim {
        val sim = MotoSim(mode, scene, BikeSpec.of(bike), 7)
        sim.teleport(at, MotoSim.laneCenter(2), 110f / 3.6f)
        sim.clearRoad(130f)
        sim.start()
        sim.throttle = true
        sim.steer = lean
        sim.advance(0.5f)
        // Some traffic ahead.
        val two = mode == MotoMode.TwoWay
        sim.place(MotoVehicle.Saloon, 2, sim.s + 18f, 20f)
        sim.place(MotoVehicle.Lorry, 3, sim.s + 40f, 17f)
        sim.place(MotoVehicle.Hatch, 1, sim.s + 30f, 20f, oncoming = two)
        sim.place(MotoVehicle.Van, 0, sim.s + 70f, 20f, oncoming = two)
        sim.place(MotoVehicle.Bus, 2, sim.s + 95f, 16f)
        sim.place(MotoVehicle.Coupe, 3, sim.s + 12f, 22f)
        return sim
    }

    @Test
    fun everySceneFromTheSaddleAndBehind() {
        val bikes = mapOf(MotoScene.Countryside to Bike.Raptor, MotoScene.Snow to Bike.Rookie, MotoScene.City to Bike.Storm, MotoScene.Desert to Bike.Nomad)
        for ((scene, bike) in bikes) {
            for (view in MotoView.entries) {
                val sim = ride(if (scene == MotoScene.City) MotoMode.TwoWay else MotoMode.Endless, scene, bike, lean = if (view == MotoView.Chase) 0.7f else 0.4f)
                val bmp = draw(960, 440, "moto_${scene.name}_${view.name}") { r -> with(r) { render(sim, view, 1_000_000_000L) } }
                // Not blank: plenty of different colours.
                val seen = HashSet<Int>()
                for (y in 0 until 440 step 8) for (x in 0 until 960 step 8) seen += bmp.getPixel(x, y) and 0xF0F0F0
                assertTrue("$scene $view: ${seen.size} colours", seen.size > 40)
            }
        }
    }

    @Test
    fun everyBikeOverTheBars() {
        for (bike in Bike.entries) {
            val sim = ride(MotoMode.Endless, MotoScene.Countryside, bike, at = 400f)
            draw(960, 440, "bars_${bike.name}") { r -> with(r) { render(sim, MotoView.Rider, 1_000_000_000L) } }
        }
    }

    @Test
    fun tunnelsAndCheckpoints() {
        // Find a tunnel in the desert and ride into it.
        val r = MotoRenderer()
        var start = -1f
        for (k in 1..20) {
            val s = k * 1400f + 300f
            val probe = MotoSim(MotoMode.Endless, MotoScene.Desert, BikeSpec.of(Bike.Comet), 1)
            probe.teleport(s + 60f, 1.75f, 30f)
            probe.clearRoad()
            probe.start()
            val bmp = draw(480, 220, "probe", r) { rr -> with(rr) { render(probe, MotoView.Rider, 1_000_000_000L) } }
            // Inside a tunnel the top of the picture is rock, not sky.
            val c = bmp.getPixel(240, 10)
            if ((c shr 16 and 0xFF) < 120 && (c and 0xFF) < 110) { start = s; break }
        }
        assertTrue("found a tunnel", start > 0f)
        for ((i, off) in listOf(-60f, 40f).withIndex()) {
            val sim = MotoSim(MotoMode.Endless, MotoScene.Desert, BikeSpec.of(Bike.Comet), 2)
            sim.teleport(start + off, 1.75f, 30f)
            sim.clearRoad()
            sim.place(MotoVehicle.Saloon, 2, sim.s + 25f, 20f)
            sim.start()
            draw(960, 440, "moto_tunnel_$i") { rr -> with(rr) { render(sim, if (i == 0) MotoView.Chase else MotoView.Rider, 1_000_000_000L) } }
        }
        val trial = MotoSim(MotoMode.TimeTrial, MotoScene.Countryside, BikeSpec.of(Bike.Raptor), 3)
        trial.teleport(MotoSim.CHECKPOINT_EVERY - 45f, 1.75f, 30f)
        trial.clearRoad()
        trial.start()
        draw(960, 440, "moto_checkpoint") { rr -> with(rr) { render(trial, MotoView.Chase, 1_000_000_000L) } }
    }

    @Test
    fun aCrash() {
        val sim = ride(MotoMode.Endless, MotoScene.Countryside, Bike.Raptor)
        sim.clearRoad()
        sim.setLives(1)
        sim.place(MotoVehicle.Saloon, 2, sim.s + 3f, 5f)
        sim.advance(0.3f)
        assertTrue(sim.status == MotoStatus.Crashed)
        sim.advance(0.6f)
        draw(960, 440, "moto_crash") { r -> with(r) { render(sim, MotoView.Rider, 1_000_000_000L) } }
    }

    @Test
    fun garagePreviews() {
        for (bike in Bike.entries) {
            for ((k, angle) in listOf(2.4f, 1.57f, 0.6f).withIndex()) {
                val bmp = draw(720, 400, "bike_${bike.name}_$k") { r -> with(r) { renderPreview(bike, angle) } }
                var body = 0
                var all = 0
                for (y in 120 until 320 step 4) for (x in 240 until 480 step 4) {
                    val c = bmp.getPixel(x, y)
                    val r = c shr 16 and 0xFF; val g = c shr 8 and 0xFF; val b = c and 0xFF
                    if (abs(r - 0x38) + abs(g - 0x3F) + abs(b - 0x4E) > 40 && abs(r - 0x2A) + abs(g - 0x31) + abs(b - 0x40) > 40) body++
                    all++
                }
                assertTrue("$bike at $angle: $body of $all", body > all / 12)
            }
            draw(160, 90, "bike_icon_${bike.name}") { r -> with(r) { renderPreview(bike, 2.2f, stand = false) } }
        }
    }
}
