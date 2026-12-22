package com.akagames.app.games.moto

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs

class MotoSimTest {
    private fun sim(mode: MotoMode = MotoMode.Endless, bike: Bike = Bike.Rookie) =
        MotoSim(mode, MotoScene.Countryside, BikeSpec.of(bike), seed = 7)

    private fun MotoSim.run(seconds: Float) {
        var t = 0f
        while (t < seconds) {
            advance(0.05f)
            t += 0.05f
        }
    }

    /** A ride on an empty road, [s] metres in, [d] across, at [speed] m/s. */
    private fun riding(mode: MotoMode = MotoMode.Endless, s: Float = 100f, d: Float = MotoSim.laneCenter(2), speed: Float = 30f) =
        sim(mode).apply {
            teleport(s, d, speed)
            clearRoad()
            start()
        }

    @Test
    fun throttlePullsTowardsTopSpeedAndTheBrakeStops() {
        val m = riding(speed = 0f)
        m.throttle = true
        m.run(3f)
        val after3 = m.speed
        assertTrue("picks up speed: $after3", after3 > 8f)
        m.run(40f)
        assertTrue("never beyond top speed", m.speed <= m.spec.topSpeed + 1e-3f)
        assertTrue("close to top speed", m.speed > m.spec.topSpeed * 0.95f)
        assertEquals(150f, m.topSpeedReached, 3f)

        m.throttle = false
        val before = m.speed
        m.run(1f)
        assertTrue("coasting slows a little", m.speed < before && m.speed > before - 5f)
        m.brake = true
        m.run(8f)
        assertEquals(0f, m.speed, 1e-3f)
    }

    @Test
    fun aFasterBikeWithEngineUpgradesIsQuicker() {
        assertTrue(BikeSpec.of(Bike.Comet).topSpeed > BikeSpec.of(Bike.Rookie).topSpeed)
        val tuned = BikeSpec.of(Bike.Rookie, mapOf(BikeUpgrade.Engine to 3, BikeUpgrade.Brakes to 2, BikeUpgrade.Handling to 1))
        val stock = BikeSpec.of(Bike.Rookie)
        assertTrue(tuned.topSpeed > stock.topSpeed)
        assertTrue(tuned.acceleration > stock.acceleration)
        assertTrue(tuned.braking > stock.braking)
        assertTrue(tuned.handling > stock.handling)
    }

    @Test
    fun aKnockCostsALifeAndTheLastOneEndsTheRide() {
        val m = riding()
        m.throttle = true
        val first = m.place(MotoVehicle.Saloon, lane = 2, s = m.s + 25f, speed = 15f)
        var t = 0f
        while (m.knocks == 0 && t < 4f) { m.advance(0.02f); t += 0.02f }
        // A knock: a life gone, slower, and a moment where nothing can hit you.
        assertEquals(MotoStatus.Running, m.status)
        assertEquals(MotoSim.LIVES - 1, m.lives)
        assertTrue(m.shielded)
        assertTrue(first.hit)
        assertTrue(m.speed < 30f)
        // Riding on into another one straight away costs nothing.
        m.place(MotoVehicle.Hatch, lane = 2, s = m.s + 2f, speed = 5f)
        m.run(0.5f)
        assertEquals(MotoSim.LIVES - 1, m.lives)
        m.run(3f)
        assertFalse(m.shielded)

        // On the last life a knock ends the ride.
        m.setLives(1)
        m.clearRoad()
        val car = m.place(MotoVehicle.Saloon, lane = MotoSim.laneOf(m.d), s = m.s + 20f, speed = 5f)
        m.run(4f)
        assertEquals(MotoStatus.Crashed, m.status)
        assertTrue(m.isOver)
        assertEquals(0, m.lives)
        assertSame(car, m.crashedInto)
        // The bike slides to a stop, and nothing more scores.
        val score = m.score
        m.run(6f)
        assertEquals(0f, m.speed, 1e-3f)
        assertEquals(score, m.score)
    }

    @Test
    fun trafficNeverWallsOffTheRoadForLong() {
        for (mode in listOf(MotoMode.Endless, MotoMode.TwoWay)) for (seed in 1..6) {
            val m = MotoSim(mode, MotoScene.Countryside, BikeSpec.of(Bike.Storm), seed)
            m.start()
            m.throttle = true
            // Out on the hard shoulder, so the traffic runs on its own.
            m.teleport(0f, -100f, 0f)
            var run = 0f
            var longest = 0f
            var walled = 0f
            var t = 0f
            while (t < 200f) {
                m.advance(0.05f)
                t += 0.05f
                if (m.wall()?.any { it.s < m.s + 200f } == true) { run += 0.05f; walled += 0.05f } else run = 0f
                longest = maxOf(longest, run)
                assertTrue(m.cars.all { it.speed in 0f..MotoSim.MAX_TRAFFIC + 0.1f })
            }
            assertTrue("$mode seed $seed: a wall lasted ${longest}s", longest < 3f)
            assertTrue("$mode seed $seed: walled ${walled}s", walled < 20f)
        }
    }

    @Test
    fun squeezingPastScoresANearMissAndOncomingCountsDouble() {
        // Lane 2's centre is 1.75 m right; riding at 0.15 m leaves about a third of a metre.
        val m = riding(d = 0.15f)
        m.place(MotoVehicle.Saloon, lane = 2, s = m.s + 20f, speed = 15f)
        var popup = ""
        repeat(60) {
            m.advance(0.05f)
            m.popups.firstOrNull()?.let { popup = it.text }
        }
        assertEquals(MotoStatus.Running, m.status)
        assertEquals(1, m.nearMisses)
        assertEquals(1, m.combo)
        assertEquals("NEAR MISS +100", popup)
        assertTrue(m.points > 100f)

        // Wide of it is no near miss.
        val wide = riding(d = -3f)
        wide.place(MotoVehicle.Saloon, lane = 2, s = wide.s + 20f, speed = 15f)
        wide.run(3f)
        assertEquals(0, wide.nearMisses)

        // On the two-way road, an oncoming car is worth twice as much.
        val twoWay = riding(MotoMode.TwoWay, d = 0.15f)
        twoWay.place(MotoVehicle.Saloon, lane = 1, s = twoWay.s + 40f, speed = 15f, oncoming = true)
        val before = twoWay.points
        twoWay.run(1f)
        assertEquals(1, twoWay.nearMisses)
        assertTrue(twoWay.popups.any { it.text == "NEAR MISS +200" })
        assertTrue(twoWay.points - before >= 200f)
    }

    @Test
    fun nearMissesInARowBuildACombo() {
        val m = riding(d = 0.15f)
        m.place(MotoVehicle.Hatch, lane = 2, s = m.s + 15f, speed = 15f)
        m.place(MotoVehicle.Hatch, lane = 2, s = m.s + 40f, speed = 15f)
        val seen = HashSet<String>()
        repeat(80) {
            m.advance(0.05f)
            m.popups.forEach { seen += it.text }
        }
        assertEquals(2, m.nearMisses)
        assertTrue(seen.toString(), "NEAR MISS +200  x2" in seen)
        // The combo runs out if nothing follows.
        m.run(4f)
        assertEquals(0, m.combo)
    }

    @Test
    fun theWrongSideOfATwoWayRoadScoresDouble() {
        val right = riding(MotoMode.TwoWay, d = MotoSim.laneCenter(2), speed = 25f)
        val wrong = riding(MotoMode.TwoWay, d = MotoSim.laneCenter(1), speed = 25f)
        assertFalse(right.wrongWay)
        assertTrue(wrong.wrongWay)
        right.run(2f)
        wrong.run(2f)
        assertTrue(right.points > 0f)
        assertEquals(right.points * 2f, wrong.points, right.points * 0.02f)
        // One-way roads have no wrong side.
        assertFalse(riding(d = MotoSim.laneCenter(0)).wrongWay)
    }

    @Test
    fun theRailKeepsTheBikeOnTheRoadAndSlowsIt() {
        val m = riding()
        m.steer = 1f
        m.run(5f)
        val edge = MotoSim.ROAD_HALF + MotoSim.SHOULDER - MotoSim.BIKE_HALF_WIDTH
        assertEquals(edge, m.d, 1e-3f)
        assertTrue("scraping slows the bike", m.speed < 30f - 5f)
        m.steer = -1f
        m.throttle = true
        m.run(8f)
        assertEquals(-edge, m.d, 1e-3f)
        assertEquals(MotoStatus.Running, m.status)
    }

    @Test
    fun theBikeLeansIntoTurns() {
        val m = riding()
        m.steer = 1f
        m.run(0.4f)
        assertTrue("leans right: ${m.lean}", m.lean > 0.1f)
        assertTrue(m.lean <= MotoSim.MAX_LEAN)
        m.steer = 0f
        m.run(2f)
        assertEquals(0f, m.lean, 0.02f)
    }

    @Test
    fun checkpointsAddTimeAndRunningOutEndsTheRide() {
        val m = riding(MotoMode.TimeTrial, s = MotoSim.CHECKPOINT_EVERY - 10f)
        assertEquals(MotoSim.FIRST_TIME, m.timeLeft, 1e-3f)
        m.run(1f)
        assertEquals(1, m.checkpoints)
        assertEquals(MotoSim.FIRST_TIME - 1f + MotoSim.checkpointTime(1), m.timeLeft, 0.1f)
        assertTrue(m.score >= MotoSim.CHECKPOINT_POINTS)
        assertEquals(2 * MotoSim.CHECKPOINT_EVERY, m.nextCheckpoint, 1e-3f)

        val late = riding(MotoMode.TimeTrial)
        late.setClock(0.5f)
        late.throttle = true
        late.run(1f)
        assertEquals(MotoStatus.TimeUp, late.status)
        assertTrue(late.isOver)
        assertFalse(late.throttle)
        // Endless rides have no clock.
        val endless = riding()
        endless.run(5f)
        assertEquals(MotoStatus.Running, endless.status)
    }

    @Test
    fun pausingStopsEverything() {
        val m = riding()
        m.throttle = true
        m.pause()
        assertEquals(MotoStatus.Paused, m.status)
        assertFalse(m.throttle)
        val s = m.s
        m.run(2f)
        assertEquals(s, m.s, 1e-3f)
        m.start()
        m.run(0.5f)
        assertTrue(m.s > s)
    }

    @Test
    fun trafficSpawnsAheadAndNeverFillsEveryLane() {
        val m = sim()
        m.teleport(0f, MotoSim.laneCenter(2), 0f)
        m.start()
        m.run(0.1f)
        assertTrue(m.cars.isNotEmpty())
        assertTrue(m.cars.all { it.s > m.s })
        for (rowCars in m.cars.groupBy { it.s.toInt() / 5 }.values) assertTrue(rowCars.size < MotoSim.LANES)
        // On the two-way road the left lanes come towards you.
        val two = sim(MotoMode.TwoWay)
        two.start()
        two.run(0.1f)
        assertTrue(two.cars.all { it.oncoming == (it.lane < 2) })
    }

    @Test
    fun theRoadStartsStraightAndTrafficThickens() {
        for (s in listOf(0f, 400f, 999f)) assertEquals(0f, MotoSim.curvature(s), 0f)
        assertTrue((1000..6000 step 37).any { abs(MotoSim.curvature(it.toFloat() + 1000f)) > 1e-4f })
        assertTrue(MotoSim.rowSpacing(5f) < MotoSim.rowSpacing(0f))
        assertEquals(40f, MotoSim.rowSpacing(50f), 0f)
        assertTrue(MotoSim.checkpointTime(2) < MotoSim.checkpointTime(1))
        assertEquals(26f, MotoSim.checkpointTime(30), 0f)
        assertEquals(125, MotoSim.coinsFor(1000))
    }

    @Test
    fun theGarageHasTwelveBikesInEveryStyle() {
        assertEquals(12, Bike.entries.size)
        // Listed from cheapest to dearest, with the free starter first.
        assertEquals(Bike.entries.sortedBy { it.price }, Bike.entries)
        assertEquals(0, Bike.Rookie.price)
        assertEquals(Bike.entries.size, Bike.entries.map { it.label }.toSet().size)
        assertEquals(BikeStyle.entries.toSet(), Bike.entries.map { it.style }.toSet())
        // The dearest is the fastest; the garage's stat bars have room for every bike.
        assertEquals(Bike.Apex, Bike.entries.maxBy { it.topSpeed })
        for (b in Bike.entries) {
            assertTrue(b.name, b.topSpeed <= 330f && b.acceleration <= 9f && b.braking <= 12f && b.handling <= 1.4f)
            assertTrue(b.name, b.blurb.isNotBlank())
            assertEquals(b, Bike.named(b.name))
        }
        // Saves from before the new bikes still load.
        assertEquals(Bike.Comet, MotoProgress.from(mapOf(MotoProgress.OWNED to "Rookie,Comet", MotoProgress.BIKE to "Comet")).bike)
    }

    @Test
    fun bikesCostCoinsAndUpgradesStopAtTheTop() {
        val poor = MotoProgress(coins = 300)
        assertFalse(poor.canBuy(Bike.Breeze))
        assertEquals(poor, poor.buy(Bike.Breeze))
        val p = MotoProgress(coins = 2000).buy(Bike.Nomad)
        assertEquals(500, p.coins)
        assertEquals(Bike.Nomad, p.bike)
        assertEquals(Bike.Nomad, p.select(Bike.Comet).bike)
        assertEquals(Bike.Rookie, p.select(Bike.Rookie).bike)

        var r = MotoProgress(coins = 5000)
        assertEquals(300, r.upgradeCost(Bike.Rookie, BikeUpgrade.Engine))
        r = r.upgrade(Bike.Rookie, BikeUpgrade.Engine)
        assertEquals(600, r.upgradeCost(Bike.Rookie, BikeUpgrade.Engine))
        r = r.upgrade(Bike.Rookie, BikeUpgrade.Engine).upgrade(Bike.Rookie, BikeUpgrade.Engine)
        assertNull(r.upgradeCost(Bike.Rookie, BikeUpgrade.Engine))
        assertEquals(5000 - 300 - 600 - 900, r.coins)
        assertEquals(r, r.upgrade(Bike.Rookie, BikeUpgrade.Engine))
        assertTrue(r.spec().topSpeed > BikeSpec.of(Bike.Rookie).topSpeed)
        // Not on a bike you don't own, nor without the coins.
        assertEquals(r, r.upgrade(Bike.Comet, BikeUpgrade.Brakes))
        assertEquals(MotoProgress(coins = 10), MotoProgress(coins = 10).upgrade(Bike.Rookie, BikeUpgrade.Brakes))
        // Dearer bikes cost more to upgrade.
        assertTrue(BikeUpgrade.Engine.cost(Bike.Comet, 0) > BikeUpgrade.Engine.cost(Bike.Rookie, 0))
        assertEquals(15, MotoProgress(coins = 5).earn(10).earn(-3).coins)
    }

    @Test
    fun progressSurvivesTheTripThroughPreferences() {
        val p = MotoProgress(coins = 9000)
            .buy(Bike.Raptor)
            .upgrade(Bike.Raptor, BikeUpgrade.Handling)
            .upgrade(Bike.Rookie, BikeUpgrade.Brakes)
        assertEquals(p, MotoProgress.from(p.toPrefs()))
        val junk = MotoProgress.from(
            mapOf(MotoProgress.COINS to "-9", MotoProgress.BIKE to "Comet", MotoProgress.OWNED to "Tank,Breeze", MotoProgress.UPGRADES to "Breeze:9,x;Nope:1"),
        )
        assertEquals(0, junk.coins)
        assertEquals(setOf(Bike.Rookie, Bike.Breeze), junk.owned)
        assertEquals(Bike.Rookie, junk.bike)
        assertEquals(BikeUpgrade.MAX, junk.levels(Bike.Breeze)[BikeUpgrade.Engine])
        assertNull(junk.levels(Bike.Breeze)[BikeUpgrade.Brakes])
    }

    @Test
    fun recordsAreKeptPerMode() {
        assertEquals("moto", MotoRushGame.recordId(MotoMode.Endless))
        assertEquals(3, MotoMode.entries.map { MotoRushGame.recordId(it) }.toSet().size)
    }

    @Test
    fun theHornMovesTheCarInFrontAside() {
        val m = riding()
        val car = m.place(MotoVehicle.Saloon, lane = 2, s = m.s + 30f, speed = 30f)
        assertSame(car, m.honk())
        assertTrue(car.yielding)
        m.run(1.5f)
        assertTrue(car.lane != 2)
        assertTrue(abs(car.d - m.d) > car.kind.width / 2 + 0.5f)
        assertFalse(car.yielding)
        // Nobody to hear it this far ahead.
        m.clearRoad()
        m.place(MotoVehicle.Saloon, lane = MotoSim.laneOf(m.d), s = m.s + MotoSim.HORN_REACH + 20f, speed = 30f)
        assertNull(m.honk())
    }
}
