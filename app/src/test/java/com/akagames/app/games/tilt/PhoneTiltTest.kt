package com.akagames.app.games.tilt

import com.akagames.app.games.racer.RacerRules
import com.akagames.app.games.skypatrol.TiltSpeed
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs
import kotlin.random.Random

/** Tilt steering for Highway Run, City Missions and Moto Rush: steady, gentle, and the right way round. */
class PhoneTiltTest {
    private val g = 9.81f
    private val step = 20_000_000L // 50 readings a second, as SENSOR_DELAY_GAME gives

    @Test
    fun loweringTheRightEdgeSteersRight() {
        // Lowering the right edge makes gravity across the screen fall, so the lean is positive.
        val f = TiltFilter(fused = true)
        var t = 0L
        repeat(25) { f.feed(0f, g, t); t += step }
        var lean = 0f
        repeat(50) { lean = f.feed(-3f, g, t); t += step }
        assertTrue(lean > 2.9f)
        assertTrue(TiltRules.steer(lean, TiltSpeed.Medium) > 0f)
        assertTrue(TiltRules.steer(-lean, TiltSpeed.Medium) < 0f)
    }

    @Test
    fun aDeadZoneThenGentleThenFullLock() {
        assertEquals(0f, TiltRules.steer(0.4f, TiltSpeed.Medium), 0f)
        assertEquals(0f, TiltRules.steer(-0.4f, TiltSpeed.Medium), 0f)
        assertEquals(1f, TiltRules.steer(9f, TiltSpeed.Medium), 0f)
        assertEquals(-1f, TiltRules.steer(-9f, TiltSpeed.Medium), 0f)
        // Halfway between the dead zone and full lock steers well under half: small leans are gentle.
        val full = TiltRules.fullLean(TiltSpeed.Medium)
        val mid = TiltRules.steer((TiltRules.DEAD + full) / 2, TiltSpeed.Medium)
        assertTrue(mid in 0.3f..0.45f)
        // A higher sensitivity needs less lean.
        assertTrue(TiltRules.steer(2f, TiltSpeed.High) > TiltRules.steer(2f, TiltSpeed.Low))
    }

    @Test
    fun straightIsHowThePhoneWasHeldAtTheStart() {
        val f = TiltFilter(fused = true)
        var t = 0L
        // Held a little crooked: that counts as straight ahead.
        // 0.4 seconds of readings finds the level.
        repeat(21) { assertEquals(0f, f.feed(1.5f, g, t), 0f); t += step }
        assertEquals(1.5f, f.level, 1e-4f)
        var lean = 0f
        repeat(50) { lean = f.feed(1.5f, g, t); t += step }
        assertEquals(0f, TiltRules.steer(lean, TiltSpeed.High), 0f)
    }

    /** The worst and the average steering from the bare accelerometer, held still but jiggled by up to [by] m/s². */
    private fun jiggled(by: Float): Pair<Float, Float> {
        val f = TiltFilter(fused = false)
        val random = Random(3)
        var t = 0L
        var sum = 0f
        var worst = 0f
        repeat(1000) {
            val jiggle = (random.nextFloat() * 2f - 1f) * by
            val s = TiltRules.steer(f.feed(jiggle, g + jiggle * 0.3f, t), TiltSpeed.High)
            sum += abs(s)
            worst = maxOf(worst, abs(s))
            t += step
        }
        return worst to sum / 1000
    }

    @Test
    fun shakyHandsDoNotSteer() {
        // Ordinary unsteady hands: no steering at all.
        val (worst, _) = jiggled(0.6f)
        assertEquals(0f, worst, 0f)
        // Shaken hard on every reading: now and then a touch of steering, too little to see.
        val (rough, average) = jiggled(1.2f)
        assertTrue("worst $rough", rough < 0.12f)
        assertTrue("average $average", average < 0.01f)
    }

    @Test
    fun aJoltIsLeftOut() {
        val f = TiltFilter(fused = false)
        var t = 0L
        repeat(25) { f.feed(0f, g, t); t += step }
        // Moving the phone sharply: the reading is far from plain gravity.
        var lean = 0f
        repeat(10) { lean = f.feed(-6f, 16f, t); t += step }
        assertEquals(0f, lean, 1e-4f)
    }

    @Test
    fun aRealLeanStillGetsThrough() {
        // The bare accelerometer is smoothed, but a held lean still steers within a fraction of a second.
        val f = TiltFilter(fused = false)
        var t = 0L
        repeat(25) { f.feed(0f, g, t); t += step }
        var lean = 0f
        repeat(25) { lean = f.feed(-3f, g, t); t += step } // half a second
        assertTrue("lean $lean", lean > 2.7f) // 90% of the way in half a second
    }

    /**
     * Smooth as butter: the phone is leaned into a turn and back over a second, with hands that are
     * not quite still, and Highway Run's car glides across with no jumps in its sideways speed.
     */
    @Test
    fun aLeanGivesAGlideWithNoJumps() {
        val f = TiltFilter(fused = true)
        val random = Random(5)
        var state = RacerRules.start(RacerRules.newGame()).copy(spawnIn = 1e9f)
        val dt = RacerRules.STEP
        var t = 0L
        var worstJump = 0f
        var fastest = 0f
        repeat((3f / dt).toInt()) { i ->
            val time = i * dt
            // Held straight for half a second, leaned in over half a second, held, then back.
            val lean = when {
                time < 0.5f -> 0f
                time < 1f -> (time - 0.5f) / 0.5f * 2.5f
                time < 2f -> 2.5f
                time < 2.5f -> (2.5f - time) / 0.5f * 2.5f
                else -> 0f
            }
            val wobble = (random.nextFloat() * 2f - 1f) * 0.15f
            val steer = TiltRules.steer(f.feed(-(lean + wobble), g, t), TiltSpeed.Medium)
            val before = state.sideSpeed
            state = RacerRules.step(RacerRules.steering(state, steer), random)
            worstJump = maxOf(worstJump, abs(state.sideSpeed - before))
            fastest = maxOf(fastest, state.sideSpeed)
            t += (dt * 1e9f).toLong()
        }
        // It really turns...
        assertTrue("fastest $fastest", fastest > RacerRules.STEER_SPEED * 0.3f)
        // ...but the sideways speed never changes by more than a little from one frame to the next.
        assertTrue("worst jump $worstJump", worstJump < 1.5f)
        // And it ends up holding its line again.
        assertEquals(0f, state.sideSpeed, 0.5f)
    }
}
