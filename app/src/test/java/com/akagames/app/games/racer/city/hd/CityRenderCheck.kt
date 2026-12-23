package com.akagames.app.games.racer.city.hd

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.akagames.app.games.hd.FilamentStage
import com.akagames.app.games.hd.RenderCheckKit
import com.akagames.app.games.racer.RacerCar
import com.akagames.app.games.racer.RacerRules
import com.akagames.app.games.racer.RacerView
import com.akagames.app.games.racer.RoadMode
import com.akagames.app.games.racer.VIEW_FIELD_HEIGHT
import com.akagames.app.games.racer.city.CarSkins
import com.akagames.app.games.racer.city.CarSpec
import com.akagames.app.games.racer.city.CityCar
import com.akagames.app.games.racer.city.CityMap
import com.akagames.app.games.racer.city.CityMissions
import com.akagames.app.games.racer.city.CitySim
import com.akagames.app.games.racer.city.CityView
import com.akagames.app.games.racer.city.TimeOfDay
import com.akagames.app.games.racer.hd.RacerRideStage
import org.junit.Assert.assertFalse
import org.junit.Assert.assertSame
import org.junit.Assume.assumeTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.nio.ByteBuffer

/**
 * Draws City Missions' 3D town into images, off the phone: by day, at dusk and at night, from
 * behind and from the driver's seat, with a car drawn from its picture and town cars, and with the
 * bay and gate markers, the menus' town from above, and the garage's turntable; see [RenderCheckKit] for how to run it.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35])
class CityRenderCheck {
    private class Shot(
        val name: String, val mission: Int, val view: CityView, val car: CityCar,
        /** Where to put the car first (x, y, heading), or null to start where the mission does. */
        val at: Triple<Float, Float, Float>? = null,
        val speed: Float = 9f,
    )

    @Test
    fun drives() {
        assumeTrue(RenderCheckKit.jni != null)
        RenderCheckKit.load()
        val context = ApplicationProvider.getApplicationContext<Context>()
        val skins = CarSkins(context)
        val lane = CityMap.LANE_CENTER
        val park = CityMissions.get(3).bay!!
        val nightBay = CityMissions.get(19).bay!!
        val shots = listOf(
            Shot("day_chase", 1, CityView.Chase, CityCar.Gt),
            Shot("day_cockpit", 1, CityView.Cockpit, CityCar.Gt),
            Shot("town_chase", 6, CityView.Chase, CityCar.Taxi),
            Shot("town_cockpit", 6, CityView.Cockpit, CityCar.Compact),
            Shot("park_chase", 3, CityView.Chase, CityCar.Sedan, Triple(park.x, park.y - 14f, 0f), speed = 3f),
            Shot("tour_chase", 9, CityView.Chase, CityCar.Volt, Triple(3 * CityMap.BLOCK + lane, 10f, 0f)),
            Shot("dusk_chase", 12, CityView.Chase, CityCar.Phantom),
            Shot("dusk_cockpit", 12, CityView.Cockpit, CityCar.Coupe),
            Shot("night_chase", 11, CityView.Chase, CityCar.Formula),
            Shot("night_cockpit", 11, CityView.Cockpit, CityCar.Ranger),
            Shot("night_park", 19, CityView.Chase, CityCar.Courier, Triple(nightBay.x, nightBay.y - 14f, 0f), speed = 3f),
        )
        for (shot in shots) {
            if (!RenderCheckKit.wanted(shot.name)) continue
            val mission = CityMissions.get(shot.mission)
            val sim = CitySim(mission, CarSpec.of(shot.car), seed = 5)
            // Let the traffic move off a little before the car is placed.
            repeat(60) { sim.advance(1f / 30f) }
            sim.start()
            val p = shot.at ?: Triple(mission.start.x, mission.start.y, mission.start.heading)
            sim.teleport(p.first, p.second, p.third, shot.speed)
            sim.throttle = 0.25f
            val stage = CityDriveStage(context, { sim }, { shot.view }, mission.time, shot.car, skins)
            val w = 960
            val h = 432
            val px = stage.renderOffscreen(w, h, RenderCheckKit.frames) { sim.advance(1f / 30f) }
            RenderCheckKit.save(shot.name, w, h, px)
            stage.destroy()
        }
    }

    @Test
    fun showcase() {
        assumeTrue(RenderCheckKit.jni != null && RenderCheckKit.wanted("showcase"))
        RenderCheckKit.load()
        val context = ApplicationProvider.getApplicationContext<Context>()
        val sim = CitySim(CityMissions.get(1).copy(traffic = 22), CarSpec.of(CityCar.Gt), seed = 9)
        sim.teleport(CityMap.width / 2, CityMap.height / 2, 0f)
        repeat(90) { sim.advance(1f / 30f) }
        val stage = CityDriveStage(context, { sim }, { CityView.Chase }, TimeOfDay.Dusk, CityCar.Gt, null, showcase = true)
        val w = 960
        val h = 432
        val px = stage.renderOffscreen(w, h, RenderCheckKit.frames) { sim.advance(1f / 30f) }
        RenderCheckKit.save("showcase", w, h, px)
        stage.destroy()
    }

    /**
     * Leaving the hub for the highway: the run opens while the hub's town is still up, then the hub
     * closes. Both draw with the one engine, and the run still draws after the hub has gone.
     */
    @Test
    fun hubThenRun() {
        assumeTrue(RenderCheckKit.jni != null && RenderCheckKit.wanted("hub_then_run"))
        RenderCheckKit.load()
        val context = ApplicationProvider.getApplicationContext<Context>()
        val sim = CitySim(CityMissions.get(1).copy(traffic = 12), CarSpec.of(CityCar.Gt), seed = 9)
        val hub = CityDriveStage(context, { sim }, { CityView.Chase }, TimeOfDay.Dusk, CityCar.Gt, null, showcase = true)
        val w = 480
        val h = 216
        hub.renderOffscreen(w, h, 2) { sim.advance(1f / 30f) }
        val state = RacerRules.start(RacerRules.newGame(RoadMode.OneWay, VIEW_FIELD_HEIGHT))
        val run = RacerRideStage(context, { state }, { RacerView.Chase }, RacerCar.Coupe)
        assertSame(hub.engine, run.engine)
        run.renderOffscreen(w, h, 2)
        hub.destroy()
        val px = run.renderOffscreen(w, h, 2)
        RenderCheckKit.save("hub_then_run", w, h, px)
        val row = ByteBuffer.allocateDirect(w * 4)
        for (i in 0 until w * 4) row.put(px.get(h / 2 * w * 4 + i))
        assertFalse(FilamentStage.isBlack(row, w))
        run.destroy()
    }

    @Test
    fun garage() {
        assumeTrue(RenderCheckKit.jni != null)
        RenderCheckKit.load()
        val context = ApplicationProvider.getApplicationContext<Context>()
        val skins = CarSkins(context)
        for (car in listOf(CityCar.Gt, CityCar.Formula, CityCar.Taxi, CityCar.Courier, CityCar.Coupe)) {
            val name = "garage_${car.name.lowercase()}"
            if (!RenderCheckKit.wanted(name)) continue
            val stage = CityGarageStage(context, skins) { car }
            val w = 640
            val h = 480
            val px = stage.renderOffscreen(w, h, 3)
            RenderCheckKit.save(name, w, h, px)
            stage.destroy()
        }
    }
}
