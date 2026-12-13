package com.akagames.app.games.racer

import android.graphics.Bitmap
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.CanvasDrawScope
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.LayoutDirection
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.akagames.app.games.racer.city.CarSkins
import com.akagames.app.games.racer.city.CarSpec
import com.akagames.app.games.racer.city.CityCar
import com.akagames.app.games.racer.city.CityMissions
import com.akagames.app.games.racer.city.CityRenderer
import com.akagames.app.games.racer.city.CitySim
import com.akagames.app.games.racer.city.CityView
import com.akagames.app.games.racer.city.PI_F
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File
import kotlin.math.abs

/** Draws the cars and a street to pictures, and checks the cars come out as solid, coloured shapes. */
@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35])
class CityCarLookTest {
    private val skins = CarSkins.get(ApplicationProvider.getApplicationContext())

    private fun draw(w: Int, h: Int, name: String, block: androidx.compose.ui.graphics.drawscope.DrawScope.(CityRenderer) -> Unit): Bitmap {
        val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        val renderer = CityRenderer(skins)
        CanvasDrawScope().draw(Density(2f), LayoutDirection.Ltr, androidx.compose.ui.graphics.Canvas(bmp.asImageBitmap()), Size(w.toFloat(), h.toFloat())) {
            block(renderer)
        }
        val dir = File("build/screenshots").apply { mkdirs() }
        File(dir, "$name.png").outputStream().use { bmp.compress(Bitmap.CompressFormat.PNG, 100, it) }
        return bmp
    }

    @Test
    fun everyCarIsASolid3dBody() {
        for (car in CityCar.entries) {
            if (car.fromPicture) {
                val skin = skins.of(car)
                assertNotNull("$car picture", skin)
                assertTrue(skin!!.fine.faces > 300)
            }
            draw(160, 76, "icon_${car.name}") { r -> with(r) { renderCarPreview(car, 2.35f, stand = false) } }
            for ((k, angle) in listOf(2.6f, 1.6f, 0.5f).withIndex()) {
                val bmp = draw(720, 400, "car_${car.name}_$k") { r -> with(r) { renderCarPreview(car, angle) } }
                // The middle of the picture is mostly car, not the stand.
                var car3d = 0
                var all = 0
                for (y in 150 until 300 step 4) for (x in 260 until 460 step 4) {
                    val c = bmp.getPixel(x, y)
                    val r = c shr 16 and 0xFF; val g = c shr 8 and 0xFF; val b = c and 0xFF
                    // The stand is a dull blue-grey.
                    if (abs(r - 0x38) + abs(g - 0x3F) + abs(b - 0x4E) > 40) car3d++
                    all++
                }
                assertTrue("$car at $angle: $car3d of $all", car3d > all / 5)
            }
        }
    }

    @Test
    fun townCars() {
        val paints = listOf(0xFFDC2626, 0xFF2563EB, 0xFFF5F5F4, 0xFF27272A, 0xFF0D9488, 0xFFF59E0B)
        for ((i, shape) in listOf(0, 1, 2, 3, 4, 5).withIndex()) {
            for ((k, angle) in listOf(2.5f, 0.6f).withIndex()) {
                draw(720, 400, "town_${shape}_$k") { r -> with(r) { renderTownCarPreview(shape, androidx.compose.ui.graphics.Color(paints[i]), angle) } }
            }
        }
    }

    @Test
    fun streetsInChaseView() {
        for ((name, mission) in listOf("day" to 1, "dusk" to 14, "night" to 11)) {
            for (car in listOf(CityCar.Gt, CityCar.Formula)) {
                val m = CityMissions.get(mission).copy(traffic = 22)
                val sim = CitySim(m, CarSpec.of(car), seed = 5)
                sim.start()
                repeat(300) { sim.step(CitySim.STEP) }
                // Some traffic just ahead, in both lanes.
                sim.traffic.take(3).forEachIndexed { k, t ->
                    t.heading = sim.heading + if (k == 1) PI_F else 0f
                    t.x = sim.x + kotlin.math.sin(sim.heading) * (9f + 7f * k) + kotlin.math.cos(sim.heading) * (if (k == 1) -3.6f else 0f)
                    t.y = sim.y + kotlin.math.cos(sim.heading) * (9f + 7f * k) - kotlin.math.sin(sim.heading) * (if (k == 1) -3.6f else 0f)
                }
                draw(1280, 600, "street_${name}_${car.name}") { r -> with(r) { render(sim, CityView.Chase, m.time, 1_000_000_000L) } }
                draw(1280, 600, "cockpit_${name}_${car.name}") { r -> with(r) { render(sim, CityView.Cockpit, m.time, 1_000_000_000L) } }
            }
        }
        val m = CityMissions.get(1).copy(traffic = 22)
        val sim = CitySim(m, CarSpec.of(CityCar.Volt), seed = 5).also { it.start() }
        repeat(300) { sim.step(CitySim.STEP) }
        draw(1280, 600, "street_flat") { r -> r.forceFlatFaces = true; with(r) { render(sim, CityView.Chase, m.time, 1_000_000_000L) } }
        // The car park, full of town cars, and the town from above.
        val park = CityMissions.get(3)
        val ps = CitySim(park.copy(traffic = 22), CarSpec.of(CityCar.Phantom), seed = 5).also { it.start() }
        repeat(400) { ps.step(CitySim.STEP) }
        draw(1280, 600, "street_park") { r -> with(r) { render(ps, CityView.Chase, park.time, 1_000_000_000L) } }
        draw(1280, 600, "street_park_flat") { r -> r.forceFlatFaces = true; with(r) { render(ps, CityView.Chase, park.time, 1_000_000_000L) } }
        draw(1280, 600, "street_showcase") { r -> with(r) { renderShowcase(ps, 0.8f, 1_000_000_000L) } }
    }
}
