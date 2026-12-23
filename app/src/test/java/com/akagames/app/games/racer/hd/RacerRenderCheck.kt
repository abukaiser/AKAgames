package com.akagames.app.games.racer.hd

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.akagames.app.games.hd.RenderCheckKit
import com.akagames.app.games.racer.RacerCar
import com.akagames.app.games.racer.RacerRules
import com.akagames.app.games.racer.RacerState
import com.akagames.app.games.racer.RacerStatus
import com.akagames.app.games.racer.RacerView
import com.akagames.app.games.racer.RoadMode
import com.akagames.app.games.racer.VIEW_FIELD_HEIGHT
import org.junit.Assume.assumeTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import kotlin.math.abs
import kotlin.random.Random

/**
 * Draws Highway Dash's 3D run into images, off the phone, in each place and both views, and where
 * one place turns into the next; see [RenderCheckKit] for how to run it.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35])
class RacerRenderCheck {
    /** How far ahead [lane] is clear, in field units; anything alongside counts as in the way. */
    private fun clear(s: RacerState, lane: Int): Float {
        val x = RacerRules.laneCenter(lane)
        return s.vehicles
            .filter { abs(it.x - x) < RacerRules.LANE_WIDTH * 0.95f && it.y < s.playerY + 26f }
            .minOfOrNull { (s.playerY - it.y).coerceAtLeast(0f) } ?: 1000f
    }

    /** Steers towards whichever lane going your way is clear furthest ahead, braking when boxed in. */
    private fun drive(s: RacerState): RacerState {
        val here = RacerRules.laneOf(s.playerX)
        val best = RacerRules.sameDirectionLanes(s.mode)
            .filter { abs(it - here) <= 1 }
            .filter { it == here || clear(s, it) > 30f }
            .maxBy { clear(s, it) - abs(it - here) * 8f }
        val steered = RacerRules.steering(s, ((RacerRules.laneCenter(best) - s.playerX) * 0.3f).coerceIn(-1f, 1f))
        val blocked = clear(s, here) < 70f
        return RacerRules.gas(RacerRules.brake(steered, blocked), !blocked)
    }

    private class Shot(
        val name: String, val km: Float, val view: RacerView, val car: RacerCar,
        val mode: RoadMode = RoadMode.OneWay, val crashed: Boolean = false,
        /** Held steering, to see the car mid lane change. */
        val steer: Float? = null,
    )

    @Test
    fun runs() {
        assumeTrue(RenderCheckKit.jni != null)
        RenderCheckKit.load()
        val context = ApplicationProvider.getApplicationContext<Context>()
        val shots = listOf(
            Shot("country_cockpit", 2.2f, RacerView.Cockpit, RacerCar.Coupe),
            Shot("country_chase", 1.6f, RacerView.Chase, RacerCar.Rally),
            Shot("into_desert", 2.86f, RacerView.Chase, RacerCar.Coupe),
            Shot("desert_cockpit", 4.4f, RacerView.Cockpit, RacerCar.Muscle),
            Shot("desert_chase", 4.0f, RacerView.Chase, RacerCar.Muscle),
            Shot("snow_cockpit", 7.3f, RacerView.Cockpit, RacerCar.Rally),
            Shot("snow_chase", 7.6f, RacerView.Chase, RacerCar.Rally, RoadMode.TwoWay),
            Shot("city_cockpit", 10.2f, RacerView.Cockpit, RacerCar.Coupe, RoadMode.TwoWay),
            Shot("city_chase", 10.6f, RacerView.Chase, RacerCar.Muscle, RoadMode.TwoWay),
            Shot("crash_chase", 1.2f, RacerView.Chase, RacerCar.Coupe, crashed = true),
            Shot("lane_change_chase", 1.4f, RacerView.Chase, RacerCar.Coupe, steer = 0.7f),
            Shot("lane_change_cockpit", 1.4f, RacerView.Cockpit, RacerCar.Coupe, steer = -0.7f),
        )
        for (shot in shots) {
            if (!RenderCheckKit.wanted(shot.name)) continue
            val random = Random(7)
            var state = RacerRules.start(RacerRules.newGame(shot.mode, VIEW_FIELD_HEIGHT))
            // Drive a while so the traffic fills in, then jump ahead to the place to be seen.
            repeat(900) {
                state = RacerRules.step(drive(state), random)
            }
            // Clear the lane just ahead, so the view down the road shows, and put the speed up.
            val ahead = state.vehicles.filterNot { abs(it.x - state.playerX) < 9f && state.playerY - it.y in -25f..120f }
            state = state.copy(distance = shot.km * 1000f / RacerRules.metres(1f), speed = 150f, vehicles = ahead)
            if (shot.crashed) state = state.copy(status = RacerStatus.Crashed, crashAge = 0.6f, speed = 0f, lean = 0.6f)
            shot.steer?.let { state = state.copy(playerX = RacerRules.CENTER_LINE, steering = it, sideSpeed = it * RacerRules.STEER_SPEED) }
            val stage = RacerRideStage(context, { state }, { shot.view }, shot.car)
            val w = 960
            val h = 432
            val px = stage.renderOffscreen(w, h, RenderCheckKit.frames) {
                state = RacerRules.step(if (shot.steer != null) state else drive(state), random)
            }
            RenderCheckKit.save(shot.name, w, h, px)
            stage.destroy()
        }
    }
}
