package com.akagames.app.games.racer

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs
import kotlin.random.Random

/**
 * The game moves in steps of a sixtieth of a second, but phones show 60, 90 or 120 frames a
 * second. Each frame must move the road and the car on by an even amount, or the picture shudders.
 */
class RacerFramesTest {
    /** A run on a clear road, gliding gently right at a steady sideways speed. */
    private fun cruising(): RacerState {
        var s = RacerRules.start(RacerRules.newGame()).copy(spawnIn = 1e9f, playerX = 22f)
        val random = Random(3)
        repeat(240) { s = RacerRules.step(s, random) }
        s = RacerRules.steering(s, 0.3f)
        repeat(60) { s = RacerRules.step(s, random) }
        return s
    }

    /** Plays [seconds] at [hz] frames a second: what each frame shows, and the game itself. */
    private fun play(hz: Int, seconds: Float = 1f): Pair<List<RacerState>, List<RacerState>> {
        val random = Random(4)
        var game = cruising()
        val frames = RacerFrames(game)
        val shown = ArrayList<RacerState>()
        val raw = ArrayList<RacerState>()
        val period = 1_000_000_000L / hz
        for (i in 0..(seconds * hz).toInt()) {
            val (next, drawn) = frames.frame(1_000_000_000L + i * period, game) { RacerRules.step(it, random) }
            game = next
            shown += drawn
            raw += next
        }
        return shown.drop(2) to raw.drop(2)
    }

    /** How uneven the moves from frame to frame are: the biggest difference between two moves, over the average move. */
    private fun unevenness(values: List<Float>): Float {
        val moves = values.zipWithNext { a, b -> b - a }
        val average = moves.average().toFloat()
        val worst = moves.zipWithNext { a, b -> abs(b - a) }.max()
        return worst / average
    }

    /** What is around the road is only built again when it changes, not for every frame. */
    @Test fun panelsAndDialsStayTheSameBetweenFrames() {
        val (shown, _) = play(120)
        assertTrue(shown.distinct().size > 100)
        assertEquals("panels", 1, shown.map { it.stand() }.distinct().size)
        assertTrue("dials", shown.map { it.dials() }.distinct().size < shown.size / 2)
    }

    @Test fun everyFrameMovesOnEvenlyAt60_90And120Hz() {
        for (hz in listOf(60, 90, 120)) {
            val (shown, raw) = play(hz)
            val road = unevenness(shown.map { it.distance })
            val car = unevenness(shown.map { it.playerX })
            assertTrue("$hz Hz: the road moves unevenly ($road)", road < 0.05f)
            assertTrue("$hz Hz: the car moves unevenly ($car)", car < 0.05f)
            // Without the blending, a 90 or 120 Hz screen shows some steps twice: the old shudder.
            if (hz != 60) assertTrue("$hz Hz: raw steps should be uneven", unevenness(raw.map { it.distance }) > 0.5f)
        }
    }

    @Test fun theGameStillRunsAtItsOwnPace() {
        for (hz in listOf(60, 90, 120)) {
            val (_, raw) = play(hz, seconds = 2f)
            val start = raw.first().time
            assertEquals("$hz Hz", 2f, raw.last().time - start, 0.04f)
        }
    }

    @Test fun drawnBetweenTwoSteps() {
        val a = cruising()
        val b = RacerRules.step(a, Random(1))
        val half = RacerRules.between(a, b, 0.5f)
        assertEquals((a.distance + b.distance) / 2, half.distance, 1e-4f)
        assertEquals((a.playerX + b.playerX) / 2, half.playerX, 1e-4f)
        assertEquals(b, RacerRules.between(a, b, 1f))
        assertEquals(a.distance, RacerRules.between(a, b, 0f).distance, 1e-4f)
        // Traffic moves smoothly too.
        val withCar = a.copy(vehicles = listOf(Vehicle(1, VehicleKind.Car, 1, RacerRules.laneCenter(1), 100f, 60f, false, 0)))
        val next = RacerRules.step(withCar, Random(1))
        val y = RacerRules.between(withCar, next, 0.5f).vehicles.single().y
        assertEquals((100f + next.vehicles.single().y) / 2, y, 1e-4f)
        // A crash is shown as it is, not blended.
        val crashed = b.copy(status = RacerStatus.Crashed)
        assertEquals(crashed, RacerRules.between(a, crashed, 0.5f))
    }
}
