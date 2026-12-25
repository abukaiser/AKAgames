package com.akagames.app.games.racer

import com.akagames.app.sound.Sfx
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs
import kotlin.random.Random

class RacerRulesTest {
    private fun running(mode: RoadMode = RoadMode.OneWay) = RacerRules.start(RacerRules.newGame(mode))

    private fun run(s: RacerState, seconds: Float, random: Random = Random(1)): RacerState {
        var state = s
        repeat((seconds / RacerRules.STEP).toInt()) { state = RacerRules.step(state, random) }
        return state
    }

    /** Clear road ahead: no traffic for a while. */
    private fun quiet(s: RacerState = running()) = s.copy(spawnIn = 1e9f)

    @Test fun `nothing moves before start or while paused`() {
        val ready = RacerRules.newGame()
        assertEquals(ready, run(ready, 1f))
        assertEquals(ready, RacerRules.steer(ready, 20f))
        val paused = RacerRules.pause(run(running(), 1f))
        assertEquals(RacerStatus.Paused, paused.status)
        assertEquals(paused, run(paused, 1f))
        assertEquals(RacerStatus.Running, RacerRules.start(paused).status)
    }

    @Test fun `the car speeds up to a top speed that rises over time, the gas pushes past it, and it brakes`() {
        var s = run(quiet(), 2f)
        assertTrue(s.speed > RacerRules.START_SPEED)
        s = run(s, 60f)
        assertEquals(RacerRules.topSpeed(s.time), s.speed, 2f)
        s = run(RacerRules.gas(s, true), 10f)
        assertEquals(RacerRules.boostSpeed(s.time), s.speed, 2f)
        assertTrue(RacerRules.boostSpeed(s.time) > RacerRules.topSpeed(s.time) + 20f)
        assertEquals(RacerRules.BOOST_MAX, RacerRules.boostSpeed(10_000f))
        s = run(RacerRules.gas(s, false), 10f)
        assertEquals(RacerRules.topSpeed(s.time), s.speed, 2f)
        assertTrue(RacerRules.topSpeed(10f) < RacerRules.topSpeed(100f))
        assertEquals(RacerRules.MAX_SPEED, RacerRules.topSpeed(10_000f))
        // Braking slows the car right down, and letting go speeds it up again.
        s = run(RacerRules.brake(s, true), 3f)
        assertEquals(RacerRules.BRAKE_SPEED, s.speed, 0.01f)
        s = run(RacerRules.brake(s, false), 2f)
        assertTrue(s.speed > RacerRules.BRAKE_SPEED + 20f)
        // Pausing lets go of the pedals and the steering.
        assertFalse(RacerRules.pause(RacerRules.brake(s, true)).braking)
        assertFalse(RacerRules.pause(RacerRules.gas(s, true)).gas)
        assertEquals(0f, RacerRules.pause(RacerRules.steering(s, 1f)).steering)
        // The pedals do nothing before the round starts.
        assertFalse(RacerRules.gas(RacerRules.newGame(), true).gas)
    }

    @Test fun `the gas pulls hard, and the engine revs through the gears`() {
        val s = run(quiet(), 40f)
        val cruising = run(s, 1f)
        val gassing = run(RacerRules.gas(s, true), 1f)
        assertTrue(gassing.speed - s.speed > (cruising.speed - s.speed) + 30f)
        // Revs climb within a gear, drop at the change, and the gas adds a little.
        assertTrue(RacerRules.revs(100f, false) > RacerRules.revs(60f, false))
        assertTrue(RacerRules.revs(112f, false) < RacerRules.revs(108f, false))
        assertTrue(RacerRules.revs(100f, true) > RacerRules.revs(100f, false))
        for (v in listOf(0f, 40f, 109f, 200f, 300f)) for (g in listOf(true, false)) {
            assertTrue(RacerRules.revs(v, g) in 0f..1f)
            assertTrue(engineRate(v, g) in 0.5f..2f)
        }
    }

    @Test fun `holding an arrow steers smoothly, and the wheel turns with the car`() {
        val s = quiet()
        val held = run(RacerRules.steering(s, 1f), 0.2f)
        // The car glides into the turn: a little behind full speed at first, then at full speed.
        val moved = held.playerX - s.playerX
        assertTrue("moved $moved", moved > RacerRules.STEER_SPEED * 0.2f * 0.5f && moved < RacerRules.STEER_SPEED * 0.2f)
        assertEquals(RacerRules.STEER_SPEED, run(RacerRules.steering(s, 1f), 0.35f).sideSpeed, 2.5f)
        assertTrue(held.lean > 0.3f)
        val left = run(RacerRules.steering(held, -1f), 0.2f)
        assertTrue(left.playerX < held.playerX)
        assertTrue(left.lean < 0f)
        // Letting go straightens the wheel; the held amount is kept within -1..1.
        // Letting go, the car glides a little further, then holds its line.
        val straight = run(RacerRules.steering(left, 0f), 1f)
        assertEquals(left.playerX, straight.playerX, RacerRules.STEER_SPEED / RacerRules.SIDE_EASE + 0.5f)
        assertEquals(0f, straight.sideSpeed, 0f)
        assertEquals(straight.playerX, run(straight, 1f).playerX, 0f)
        assertEquals(0f, straight.lean, 0.05f)
        assertEquals(1f, RacerRules.steering(s, 5f).steering)
        // Held steering still keeps the car on the road.
        assertEquals(RacerRules.ROAD_RIGHT - RacerRules.PLAYER_WIDTH / 2, run(RacerRules.steering(s, 1f), 3f).playerX, 0.01f)
    }

    @Test fun `the 3D road bends gently and the scenery blends between scenes`() {
        // The run starts on a straight road.
        val start = RoadShape(0f, -8f)
        assertTrue((0 until start.n).all { abs(start.xs[it]) < 0.01f })
        assertEquals(0f, bendAmount(worldAtKm(STRAIGHT_KM - 0.05f)), 0f)
        // Later the curves come in, and stay gentle: a few metres of bend over the visible road.
        assertEquals(1f, bendAmount(worldAtKm(STRAIGHT_KM + BENDS_IN_KM + 0.1f)), 0f)
        var bent = 0f
        for (km in listOf(2.5f, 3.2f, 4.1f, 5.7f)) {
            val road = RoadShape(worldAtKm(km), -8f)
            assertTrue(road.n > 50)
            assertTrue((0 until road.n).all { abs(road.xs[it]) < 80f })
            assertEquals(0f, road.offset(-8f), 0.5f)
            bent = maxOf(bent, (0 until road.n).maxOf { abs(road.xs[it]) })
        }
        assertTrue(bent > 2f)
        // Haze grows with distance.
        assertTrue(fog(10f) < fog(100f) && fog(100f) < fog(250f))
        // Colours blend into the next scene just before it starts, and not before.
        assertEquals(RoadScene.Country.palette, RoadScene.paletteAt(1f))
        assertEquals(RoadScene.Desert.palette, RoadScene.paletteAt(RoadScene.KM_PER_SCENE + 0.01f))
        val mid = RoadScene.paletteAt(RoadScene.KM_PER_SCENE - RoadScene.BLEND_KM / 2)
        assertTrue(mid != RoadScene.Country.palette && mid != RoadScene.Desert.palette)
        assertEquals(RoadScene.City, RoadScene.at(RoadScene.KM_PER_SCENE * 3 + 0.1f))
    }

    @Test fun `steering keeps the car on the road`() {
        val s = running()
        assertEquals(RacerRules.ROAD_LEFT + RacerRules.PLAYER_WIDTH / 2, RacerRules.steer(s, -500f).playerX)
        assertEquals(RacerRules.ROAD_RIGHT - RacerRules.PLAYER_WIDTH / 2, RacerRules.steer(s, 500f).playerX)
        assertEquals(s.playerX + 3f, RacerRules.steer(s, 3f).playerX)
        assertEquals(listOf(0, 1, 2, 3), (0 until 4).map { RacerRules.laneOf(RacerRules.laneCenter(it)) })
    }

    @Test fun `points come faster at speed and double in an oncoming lane`() {
        assertTrue(RacerRules.pointsPerSecond(150f, false) > RacerRules.pointsPerSecond(80f, false) * 1.5f)
        assertEquals(RacerRules.pointsPerSecond(120f, false) * 2, RacerRules.pointsPerSecond(120f, true))
        val one = run(quiet(), 10f)
        val two = run(quiet(running(RoadMode.TwoWay)).copy(playerX = RacerRules.laneCenter(0)), 10f)
        assertTrue(two.inOncoming)
        assertTrue(two.score > one.score * 1.8f)
        assertFalse(one.inOncoming)
    }

    @Test fun `traffic arrives in rows that never close every lane`() {
        var s = running(RoadMode.OneWay).copy(playerX = -100f) // out of the way: no crashes
        val random = Random(7)
        var rows = 0
        repeat((240f / RacerRules.STEP).toInt()) {
            val before = s.lastRow
            s = RacerRules.step(s, random)
            if (s.lastRow !== before) {
                rows++
                assertTrue(s.lastRow.size in 1..2)
                assertTrue((before + s.lastRow).size < RacerRules.LANES)
            }
            // Vehicles in a lane never overlap.
            s.vehicles.groupBy { it.lane }.values.forEach { lane ->
                lane.sortedBy { it.y }.zipWithNext { a, b -> assertTrue("overlap", b.y - a.y > (a.kind.length + b.kind.length) / 2 - 6f || a.targetLane >= 0 || b.targetLane >= 0) }
            }
        }
        assertTrue("rows $rows", rows > 100)
        assertTrue(s.kilometres > 5f)
        assertTrue(RacerRules.rowSpacing(0f) > RacerRules.rowSpacing(5000f))
    }

    @Test fun `two-way roads have oncoming traffic in the left lanes`() {
        var s = running(RoadMode.TwoWay).copy(playerX = -100f)
        val random = Random(3)
        repeat((60f / RacerRules.STEP).toInt()) { s = RacerRules.step(s, random) }
        val all = s.vehicles
        assertTrue(all.any { it.oncoming } && all.any { !it.oncoming })
        assertTrue(all.all { it.oncoming == (it.lane < 2) || it.targetLane >= 0 })
        assertEquals(2 until 4, RacerRules.sameDirectionLanes(RoadMode.TwoWay))
    }

    @Test fun `each knock costs a life and slows the car, and the last life ends the run`() {
        val s = quiet().copy(speed = 120f)
        val car = Vehicle(1, VehicleKind.Car, 2, s.playerX, s.playerY - 10f, 60f, false, 0)
        val knocked = RacerRules.step(s.copy(vehicles = listOf(car)), Random(1))
        assertEquals(RacerStatus.Running, knocked.status)
        assertEquals(RacerRules.LIVES - 1, knocked.lives)
        assertTrue(knocked.shielded)
        assertTrue(knocked.speed < 120f * RacerRules.KNOCK_SLOWDOWN + 1f)
        assertTrue(knocked.vehicles.single().hit)
        // Touching it again, or anything else just after, costs nothing.
        val other = car.copy(id = 2, y = s.playerY - 5f)
        val again = RacerRules.step(knocked.copy(vehicles = knocked.vehicles + other), Random(1))
        assertEquals(RacerRules.LIVES - 1, again.lives)
        // Once the shield is gone, a new touch costs another life.
        val later = RacerRules.step(knocked.copy(hitAge = RacerRules.SAFE_SECONDS, vehicles = listOf(car.copy(id = 3))), Random(1))
        assertEquals(RacerRules.LIVES - 2, later.lives)
        assertFalse(later.isOver)

        // The last life crashes the car and ends the run.
        var crashed = RacerRules.step(s.copy(lives = 1, vehicles = listOf(car)), Random(1))
        assertEquals(RacerStatus.Crashed, crashed.status)
        assertTrue(crashed.isOver)
        assertEquals(0, crashed.lives)
        assertEquals(0f, crashed.speed)
        // Steering and braking do nothing now; the crash plays out and then everything stops.
        assertEquals(crashed, RacerRules.steer(crashed, 10f))
        crashed = run(crashed, 4f)
        assertTrue(crashed.crashAge >= 3f)
        assertEquals(crashed, RacerRules.step(crashed, Random(1)))
        // A car in the next lane is no knock.
        val beside = car.copy(x = s.playerX + RacerRules.LANE_WIDTH)
        assertEquals(RacerRules.LIVES, RacerRules.step(s.copy(vehicles = listOf(beside)), Random(1)).lives)
    }

    @Test fun `every life lost in knocks ends a run driven straight ahead`() {
        var s = running()
        val random = Random(2)
        var lives = s.lives
        var knocks = 0
        repeat((600f / RacerRules.STEP).toInt()) {
            if (!s.isOver) s = RacerRules.step(s, random)
            if (s.lives < lives) { knocks++; lives = s.lives }
        }
        assertTrue(s.isOver)
        assertEquals(RacerRules.LIVES, knocks)
    }

    @Test fun `the traffic is lighter at the start and never packed`() {
        assertTrue(RacerRules.rowSpacing(0f) >= 90f)
        assertTrue(RacerRules.rowSpacing(1e7f) >= 50f)
        assertTrue(RacerRules.pairChance(0f) < 0.2f)
        assertTrue(RacerRules.pairChance(1000f) <= 0.35f)
    }

    @Test fun `a vehicle you hit is no close pass`() {
        val s = quiet().copy(speed = 150f)
        val gapX = (RacerRules.PLAYER_WIDTH + VehicleKind.Car.width) / 2 + 1.5f
        val hit = Vehicle(1, VehicleKind.Car, 1, s.playerX - gapX, s.playerY + RacerRules.PLAYER_LENGTH - 0.5f, 60f, false, 0, hit = true)
        val t = RacerRules.step(s.copy(vehicles = listOf(hit)), Random(1))
        assertEquals(0, t.closePasses)
        assertTrue(t.vehicles.single().passed)
    }

    @Test fun `with both arrows held, letting one go steers the other way`() {
        val arrows = HeldArrows()
        assertEquals(-1f, arrows.press(-1f, true), 0f)
        assertEquals(0f, arrows.press(1f, true), 0f)
        assertEquals(1f, arrows.press(-1f, false), 0f)
        assertEquals(0f, arrows.press(1f, false), 0f)
    }

    @Test fun `close passes score a bonus that builds into a combo`() {
        val s = quiet().copy(speed = 150f)
        // A car just beside the player, about to drop behind it.
        val gapX = (RacerRules.PLAYER_WIDTH + VehicleKind.Car.width) / 2 + 1.5f
        fun passing(id: Int, x: Float) = Vehicle(id, VehicleKind.Car, 1, x, s.playerY + RacerRules.PLAYER_LENGTH - 0.5f, 60f, false, 0)
        var t = RacerRules.step(s.copy(vehicles = listOf(passing(1, s.playerX - gapX))), Random(1))
        assertEquals(1, t.closePasses)
        assertEquals(1, t.combo)
        assertEquals(1, t.popups.size)
        assertTrue(t.score >= RacerRules.CLOSE_PASS_POINTS)
        t = RacerRules.step(t.copy(vehicles = listOf(passing(2, s.playerX + gapX))), Random(1))
        assertEquals(2, t.combo)
        assertEquals(2 * RacerRules.CLOSE_PASS_POINTS, t.popups.last().points)
        // A wide pass is no bonus, and each vehicle counts once.
        val wide = RacerRules.step(t.copy(vehicles = listOf(passing(3, s.playerX + 25f))), Random(1))
        assertEquals(2, wide.closePasses)
        assertTrue(wide.vehicles.single().passed)
        // The combo runs out.
        assertEquals(0, run(t, RacerRules.COMBO_SECONDS + 0.5f).combo)
        // Oncoming close passes are worth double.
        val on = RacerRules.step(s.copy(mode = RoadMode.TwoWay, vehicles = listOf(passing(4, s.playerX - gapX).copy(oncoming = true))), Random(1))
        assertEquals(2 * RacerRules.CLOSE_PASS_POINTS, on.popups.single().points)
    }

    @Test fun `drivers change lane after the first kilometre, blinking first`() {
        var s = running().copy(playerX = -100f, distance = 4000f)
        val random = Random(11)
        var signalled = false
        var moved = false
        repeat((90f / RacerRules.STEP).toInt()) {
            s = RacerRules.step(s, random)
            if (s.vehicles.any { it.targetLane >= 0 && it.signal > 0f }) signalled = true
            if (s.vehicles.any { it.targetLane >= 0 && it.signal == 0f && abs(it.x - RacerRules.laneCenter(it.lane)) > 0.5f }) moved = true
        }
        assertTrue(signalled && moved)
    }

    /** Drives by looking ahead: heads for the lane with the most room, braking when boxed in. */
    private fun autopilot(s: RacerState): RacerState {
        // Anything not yet fully behind the car counts, including vehicles alongside it.
        fun room(lane: Int) = s.vehicles.filter { abs(it.x - RacerRules.laneCenter(lane)) < 12f && it.y - it.kind.length / 2 < s.playerY + RacerRules.PLAYER_LENGTH / 2 + 2f }
            .maxOfOrNull { it.y + it.kind.length / 2 }?.let { s.playerY - RacerRules.PLAYER_LENGTH / 2 - it } ?: 999f
        val here = RacerRules.laneOf(s.playerX)
        val lanes = RacerRules.sameDirectionLanes(s.mode).filter { abs(it - here) <= 1 }
        val best = lanes.maxBy { room(it) * (if (it == here) 1.2f else 1f) }
        val target = RacerRules.laneCenter(best)
        val step = 70f * RacerRules.STEP
        var t = RacerRules.steer(s, (target - s.playerX).coerceIn(-step, step))
        t = RacerRules.brake(t, room(here) < 40f || room(best) < 30f)
        return t
    }

    @Test fun `there is always a way through for a careful driver`() {
        for (seed in 1..4) {
            var s = running()
            val random = Random(seed)
            repeat((120f / RacerRules.STEP).toInt()) {
                if (!s.isOver) s = RacerRules.step(autopilot(s), random)
            }
            assertTrue("seed $seed crashed at ${s.kilometres} km", s.kilometres > 2f)
        }
    }

    @Test fun `traffic never walls off the road for long`() {
        for (mode in RoadMode.entries) for (seed in 1..6) {
            // Out of the way, with lives to spare, so the traffic runs on its own.
            var s = running(mode).copy(playerX = -100f, lives = 1_000_000)
            val random = Random(seed)
            var walled = 0f
            var longest = 0f
            var run = 0f
            repeat((200f / RacerRules.STEP).toInt()) {
                s = RacerRules.step(s, random)
                val wall = RacerRules.wall(s.vehicles, s.mode, s.playerY)
                if (wall != null && wall.last().y > 0f) {
                    walled += RacerRules.STEP
                    run += RacerRules.STEP
                    longest = maxOf(longest, run)
                } else {
                    run = 0f
                }
                // Traffic stays at believable speeds while it sorts itself out.
                s.vehicles.forEach { assertTrue("${it.speed}", it.speed in 40f..RacerRules.WALL_FAST_MAX) }
            }
            assertTrue("$mode seed $seed: a wall lasted ${longest}s", longest < 3f)
            assertTrue("$mode seed $seed: walled ${walled}s", walled < 20f)
        }
    }

    @Test fun `a wall is traffic too close to slip between, right across the road`() {
        fun car(id: Int, lane: Int, y: Float) = Vehicle(id, VehicleKind.Car, lane, RacerRules.laneCenter(lane), y, 70f, false, 0)
        val py = RacerRules.HEIGHT - 20f
        val across = (0 until RacerRules.LANES).map { car(it, it, 40f + it * 10f) }
        assertEquals(4, RacerRules.wall(across, RoadMode.OneWay, py)?.size)
        // A lane left open, a gap big enough to slip through, or a car you've already knocked into: a way through.
        assertEquals(null, RacerRules.wall(across.dropLast(1), RoadMode.OneWay, py))
        assertEquals(null, RacerRules.wall(across.mapIndexed { i, v -> if (i == 3) v.copy(y = v.y + 60f) else v }, RoadMode.OneWay, py))
        assertEquals(null, RacerRules.wall(across.mapIndexed { i, v -> if (i == 2) v.copy(hit = true) else v }, RoadMode.OneWay, py))
        // On a two-way road only your own side counts.
        assertEquals(2, RacerRules.wall(across, RoadMode.TwoWay, py)?.filter { it.lane >= 2 }?.size)
    }

    @Test fun `the same seed drives the same road`() {
        val a = run(running(), 30f, Random(5))
        val b = run(running(), 30f, Random(5))
        assertEquals(a, b)
    }

    @Test fun `the scenery changes every few kilometres`() {
        assertEquals(RoadScene.Country, RoadScene.at(0f))
        assertEquals(RoadScene.Desert, RoadScene.at(RoadScene.KM_PER_SCENE + 0.1f))
        assertEquals(RoadScene.Country, RoadScene.at(RoadScene.KM_PER_SCENE * RoadScene.entries.size))
    }

    @Test fun `sounds follow what happens`() {
        val a = running()
        assertEquals(listOf(Sfx.Wave), racerSounds(RacerRules.newGame(), a))
        assertEquals(listOf(Sfx.CloseCall), racerSounds(a, a.copy(time = 1f, closePasses = 1)))
        assertEquals(listOf(Sfx.PowerUp), racerSounds(a, a.copy(time = 1f, milestones = 1)))
        assertEquals(listOf(Sfx.Crash), racerSounds(a, a.copy(time = 1f, status = RacerStatus.Crashed, lives = 0)))
        assertEquals(listOf(Sfx.PlayerHit), racerSounds(a, a.copy(time = 1f, lives = a.lives - 1)))
        assertTrue(racerSounds(a.copy(time = 5f), RacerRules.newGame()).isEmpty())
    }

    @Test fun `best lines name each road`() {
        assertEquals("racer", HighwayDashGame.recordId(RoadMode.OneWay))
        assertEquals("racer_twoway", HighwayDashGame.recordId(RoadMode.TwoWay))
        assertEquals(null, HighwayDashGame.bestSummary(mapOf("racer" to 10)))
        assertEquals("Best: One-way 10 · Two-way 30", HighwayDashGame.bestSummary(mapOf("racer" to 10, "racer_twoway" to 30)))
        assertEquals("2.5 km", formatKm(2.46f))
    }

    @Test fun `the horn moves the car in front aside, if there is room`() {
        val s0 = quiet()
        val lane = RacerRules.laneOf(s0.playerX)
        val front = Vehicle(1, VehicleKind.Car, lane, RacerRules.laneCenter(lane), s0.playerY - 80f, s0.speed, oncoming = false, color = 0)
        val honked = RacerRules.honk(s0.copy(vehicles = listOf(front)))
        val moving = honked.vehicles.single()
        assertTrue(moving.yielding)
        assertTrue(abs(moving.targetLane - lane) == 1)
        val after = run(honked, 1f).vehicles.single()
        assertEquals(moving.targetLane, after.lane)
        assertTrue(abs(after.x - s0.playerX) >= (VehicleKind.Car.width + RacerRules.PLAYER_WIDTH) / 2)
        assertFalse(after.yielding)

        // Hemmed in on both sides, or too far ahead to hear, it stays put.
        val boxed = s0.copy(vehicles = listOf(front) + listOf(lane - 1, lane + 1).mapIndexed { k, l ->
            Vehicle(2 + k, VehicleKind.Car, l, RacerRules.laneCenter(l), front.y, s0.speed, oncoming = false, color = 0)
        })
        assertEquals(boxed, RacerRules.honk(boxed))
        val far = s0.copy(vehicles = listOf(front.copy(y = s0.playerY - RacerRules.HORN_REACH - 20f)))
        assertEquals(far, RacerRules.honk(far))

        // On a two-way road it never pulls into the oncoming lanes.
        val two = quiet(running(RoadMode.TwoWay))
        val l2 = RacerRules.laneOf(two.playerX)
        val v2 = front.copy(lane = l2, x = RacerRules.laneCenter(l2), y = two.playerY - 80f)
        val target = RacerRules.honk(two.copy(vehicles = listOf(v2))).vehicles.single().targetLane
        assertTrue(target in RacerRules.sameDirectionLanes(RoadMode.TwoWay) || target == -1)
    }
}
