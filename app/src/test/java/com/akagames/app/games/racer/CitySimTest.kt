package com.akagames.app.games.racer

import com.akagames.app.games.racer.city.CarSpec
import com.akagames.app.games.racer.city.CityCar
import com.akagames.app.games.racer.city.CityMap
import com.akagames.app.games.racer.city.CityMap.BLOCK
import com.akagames.app.games.racer.city.CityMap.LANE_CENTER
import com.akagames.app.games.racer.city.CityMap.ROAD_HALF
import com.akagames.app.games.racer.city.CityMissions
import com.akagames.app.games.racer.city.CitySim
import com.akagames.app.games.racer.city.CityStatus
import com.akagames.app.games.racer.city.Dir
import com.akagames.app.games.racer.city.Gear
import com.akagames.app.games.racer.city.Goal
import com.akagames.app.games.racer.city.Mission
import com.akagames.app.games.racer.city.PI_F
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.math.sqrt

class CitySimTest {
    private val hatch = CarSpec.of(CityCar.Gt)

    private fun quiet(m: Mission) = CitySim(m.copy(traffic = 0), hatch, seed = 3).also { it.start() }

    @Test
    fun gasMovesTheCarAndBrakeStopsIt() {
        val sim = quiet(CityMissions.get(1))
        val y0 = sim.y
        sim.throttle = 1f
        repeat(120) { sim.step(CitySim.STEP) }
        assertTrue("speed ${sim.speed}", sim.speed > 5f)
        assertTrue(sim.y > y0 + 5f)
        assertTrue(sim.fuel < 100f)
        sim.throttle = 0f
        sim.brake = 1f
        repeat(120) { sim.step(CitySim.STEP) }
        assertEquals(0f, sim.speed, 0.001f)
    }

    @Test
    fun aFullTiltTurnsAtASteadyRateAtAnySpeed() {
        for (car in CityCar.entries) {
            val h = CarSpec.of(car).handling
            for (v in listOf(1f, 3f, 6f, 10f, 15f, 20f, 30f)) {
                val reach = CitySim.tiltReach(v, h)
                val yaw = v / CitySim.WHEELBASE * kotlin.math.tan(reach * CitySim.maxWheel(v)) * h
                assertTrue("$car at $v m/s turns at $yaw", yaw <= CitySim.TILT_YAW + 1e-3f)
            }
            // Slow, for corners and parking, the whole wheel.
            assertEquals(1f, CitySim.tiltReach(2f, h), 0f)
            // At speed it still turns at the steady rate, not less.
            val reach = CitySim.tiltReach(15f, h)
            val yaw = 15f / CitySim.WHEELBASE * kotlin.math.tan(reach * CitySim.maxWheel(15f)) * h
            assertEquals(CitySim.TILT_YAW, yaw, 0.01f)
        }
    }

    @Test
    fun pausedTheLightsAndTrafficWaitToo() {
        val sim = CitySim(CityMissions.all.first(), hatch, seed = 3).also { it.start() }
        repeat(30) { sim.step(1 / 60f) }
        val at = sim.clock
        sim.pause()
        repeat(60) { sim.step(1 / 60f) }
        assertEquals(at, sim.clock, 0f)
    }

    @Test
    fun reverseGearBacksUpSlowly() {
        val sim = quiet(CityMissions.get(1))
        // Mid-block, with a clear street behind.
        sim.teleport(BLOCK + LANE_CENTER, BLOCK + 50f, 0f)
        sim.gear = Gear.Reverse
        sim.throttle = 1f
        repeat(300) { sim.step(CitySim.STEP) }
        assertTrue(sim.speed < -3f)
        assertTrue(sim.speed >= -CitySim.REVERSE_TOP - 0.01f)
    }

    @Test
    fun hittingABuildingCostsDamageAndStopsTheCar() {
        val sim = quiet(CityMissions.get(1))
        // Face east from the street into the built-up block at (1, 1).
        sim.teleport(BLOCK + 2f, BLOCK + 30f, PI_F / 2)
        sim.throttle = 1f
        repeat(180) { sim.step(CitySim.STEP) }
        assertTrue(sim.hits > 0)
        assertTrue(sim.damage > 0f)
        assertTrue(sim.clearOfWalls(sim.x, sim.y, sim.heading))
    }

    @Test
    fun aLightTouchIsFreeAndAKnockNeverEndsTheMission() {
        // Rolling into a wall at walking pace: a bump, no damage.
        val slow = quiet(CityMissions.get(10))
        slow.teleport(BLOCK + 3.5f, 2 * BLOCK + 30f, PI_F / 2, v = 1.5f)
        repeat(120) { slow.step(CitySim.STEP) }
        assertEquals(0f, slow.damage)
        assertEquals(CityStatus.Running, slow.status)
        // Full throttle into it: damage, but the mission carries on.
        val fast = quiet(CityMissions.get(10))
        fast.teleport(BLOCK + 2f, 2 * BLOCK + 30f, PI_F / 2)
        fast.throttle = 1f
        repeat(180) { fast.step(CitySim.STEP) }
        assertTrue(fast.damage > 0f)
        assertEquals(CityStatus.Running, fast.status)
    }

    @Test
    fun runningARedLightIsCountedAndCanFailTheMission() {
        val m = CityMissions.get(4)
        val sim = quiet(m)
        // Wait until the north-south light at crossing (4, 1) is red, then drive through it.
        while (CityMap.light(4, 1, true, sim.clock) != CityMap.Light.Red) sim.step(CitySim.STEP)
        sim.teleport(4 * BLOCK + LANE_CENTER, BLOCK - 10f, 0f, v = 10f)
        sim.throttle = 0.5f
        repeat(60) { sim.step(CitySim.STEP) }
        assertEquals(1, sim.violations)
        assertEquals(CityStatus.Failed, sim.status)
    }

    @Test
    fun parkingInTheBayWinsTheMission() {
        val m = CityMissions.get(3)
        val bay = m.bay!!
        val sim = quiet(m)
        sim.teleport(bay.x, bay.y, 0f)
        assertTrue(sim.parkedWell())
        repeat(90) { sim.step(CitySim.STEP) }
        assertEquals(CityStatus.Won, sim.status)
        assertTrue(sim.result!!.stars >= 2)
        // Crooked doesn't count.
        val crooked = quiet(m)
        crooked.teleport(bay.x, bay.y, 0.6f)
        assertFalse(crooked.parkedWell())
    }

    @Test
    fun runningOutOfTimeFails() {
        val sim = quiet(CityMissions.get(1))
        sim.advance(0.2f)
        repeat((CityMissions.get(1).timeLimit / 0.25f).toInt() + 4) { sim.advance(0.25f) }
        assertEquals(CityStatus.Failed, sim.status)
        assertEquals("Out of time", sim.result?.reason)
    }

    @Test
    fun everyMissionStartsOnTheRoadWithItsTargetOnTheRoad() {
        assertEquals(20, CityMissions.all.size)
        assertEquals((1..20).toList(), CityMissions.all.map { it.number })
        val spec = CarSpec.of(CityCar.Formula)
        for (m in CityMissions.all) {
            val sim = CitySim(m, spec)
            assertTrue("start of ${m.number}", sim.clearOfWalls(m.start.x, m.start.y, m.start.heading))
            for (s in m.spots) assertTrue("spot of ${m.number}", CityMap.onStreet(s.x, s.y))
            m.bay?.let { b ->
                assertFalse("bay of ${m.number} is taken", b in CityMap.parkedCars)
                assertEquals(CityMap.BlockKind.CarPark, CityMap.blockAt(b.x, b.y)?.kind)
            }
            assertTrue(m.rules.isNotEmpty())
        }
    }

    @Test
    fun trafficStaysOnTheStreetsAndKeepsMoving() {
        val sim = CitySim(CityMissions.get(6), hatch, seed = 11)
        sim.start()
        assertEquals(18, sim.traffic.size)
        val start = sim.traffic.map { it.x to it.y }
        var moved = 0f
        repeat(60 * 90) {
            sim.step(CitySim.STEP)
            for (t in sim.traffic) {
                assertFalse(t.x.isNaN() || t.y.isNaN())
                assertTrue("car ${t.id} at ${t.x},${t.y}", CityMap.onStreet(t.x, t.y))
            }
        }
        sim.traffic.forEachIndexed { k, t -> if (k < start.size) moved += hypot(t.x - start[k].first, t.y - start[k].second) }
        assertTrue("traffic moved $moved", moved > 300f)
    }

    @Test
    fun trafficStopsAtRedLights() {
        val sim = CitySim(CityMissions.get(6), hatch, seed = 5)
        sim.start()
        var seenWaiting = false
        repeat(60 * 60) {
            sim.step(CitySim.STEP)
            for (t in sim.traffic) {
                if (t.inJunction) continue
                val stopS = BLOCK - CityMap.STOP_LINE - t.length / 2
                if (t.speed < 0.1f && abs(t.s - stopS) < 1f) seenWaiting = true
                // Nobody starts into the crossing on red.
                val c = CityMap.light(t.ai + t.dir.dx, t.aj + t.dir.dy, t.dir.northSouth, sim.clock)
                if (c == CityMap.Light.Red && t.ghost <= 0f && t.stunned <= 0f) {
                    assertFalse("car ${t.id} past the line on red", t.s > stopS + 2.5f && t.s < BLOCK - ROAD_HALF - 0.5f && t.speed > 4f && t.s - stopS < 3f)
                }
            }
        }
        assertTrue(seenWaiting)
    }

    /** A plain autopilot drives each Reach and Tour mission on empty streets: all must be possible, with time to spare. */
    @Test
    fun everyDrivingMissionCanBeDoneWithTimeToSpare() {
        val bad = ArrayList<String>()
        for (m in CityMissions.all.filter { it.goal != Goal.Park }) {
            val sim = quiet(m)
            val path = Autopilot.route(m)
            val pilot = Autopilot(sim, path, m.speedLimit)
            var steps = 0
            while (!sim.isOver && steps < 60 * 400) {
                pilot.drive()
                sim.step(CitySim.STEP)
                steps++
            }
            val r = sim.result
            println("Mission ${m.number}: ${r?.reason} stars ${r?.stars} time left ${r?.timeLeft?.roundToInt()} of ${m.timeLimit.roundToInt()} fuel ${r?.fuelLeft?.roundToInt()} of ${m.fuel.roundToInt()} hits ${sim.hits} violations ${sim.violations}")
            if (sim.status != CityStatus.Won || r!!.stars < 2) bad += "mission ${m.number}: ${r?.reason} ${r?.stars}"
        }
        assertTrue(bad.joinToString(), bad.isEmpty())
    }

    @Test
    fun theHornMakesTheCarAheadPullOver() {
        val sim = CitySim(CityMissions.get(6), hatch, seed = 5)
        sim.start()
        repeat(60) { sim.step(CitySim.STEP) }
        // Pull up behind a car with plenty of street before its next crossing.
        val t = sim.traffic.first { !it.inJunction && it.s < 24f && it.ghost <= 0f }
        val back = 12f
        sim.teleport(t.x - sin(t.heading) * back, t.y - cos(t.heading) * back, t.heading)
        val heard = sim.honk()
        assertTrue(heard != null && heard.aside > 0f)
        val car = heard!!
        repeat((1.6f / CitySim.STEP).toInt()) { sim.step(CitySim.STEP) }
        // It is on the shoulder, slow, and clear of your lane.
        assertEquals(CityMap.SHOULDER_CENTER - LANE_CENTER, car.shift, 0.05f)
        assertTrue(car.speed <= CitySim.PULL_OVER_SPEED + 0.1f)
        val lateral = abs((car.x - sim.x) * cos(sim.heading) - (car.y - sim.y) * sin(sim.heading))
        assertTrue("lateral $lateral", lateral > (car.width + hatch.width) / 2)
        // Then it goes back into its lane.
        repeat((6f / CitySim.STEP).toInt()) { sim.step(CitySim.STEP) }
        assertEquals(0f, car.shift, 0.01f)
    }
}

/** Drives along the lane centre through a list of points, slowing for turns, stopping for red lights and at the end. */
private class Autopilot(val sim: CitySim, val points: List<Pt>, val limit: Float?) {
    data class Pt(val x: Float, val y: Float, val turn: Boolean = false, val crossing: Pair<Int, Int>? = null, val ns: Boolean = false)

    var k = 0

    fun drive() {
        while (k < points.size - 1) {
            val p = points[k]
            val d = hypot(p.x - sim.x, p.y - sim.y)
            val ahead = (p.x - sim.x) * sin(sim.heading) + (p.y - sim.y) * cos(sim.heading)
            if (d < 3f || ahead < 0f) k++ else break
        }
        val p = points[k]
        // Look a little ahead for smooth steering.
        val look = points.getOrNull(k + 1)?.takeIf { hypot(p.x - sim.x, p.y - sim.y) < 5f } ?: p
        val want = atan2(look.x - sim.x, look.y - sim.y)
        val err = CitySim.wrap(want - sim.heading)
        sim.steer = (err * 2.5f).coerceIn(-1f, 1f)
        var target = 16f
        limit?.let { target = minOf(target, it - 1.2f) }
        // Slow for a turn coming up.
        for (n in k until minOf(points.size, k + 3)) {
            val q = points[n]
            if (q.turn) {
                val dq = hypot(q.x - sim.x, q.y - sim.y)
                target = minOf(target, 6f + dq * 0.35f)
            }
            // Stop for red and late amber.
            val c = q.crossing
            if (c != null) {
                val dq = hypot(c.first * BLOCK - sim.x, c.second * BLOCK - sim.y) - CityMap.STOP_LINE - 2.3f
                val light = CityMap.light(c.first, c.second, q.ns, sim.clock)
                val canStop = sim.speed * sim.speed / (2 * 6f) < dq
                if (dq > -0.5f && (light == CityMap.Light.Red || (light == CityMap.Light.Amber && canStop))) {
                    target = minOf(target, if (dq < 0.4f) 0f else sqrt(2 * 3.5f * dq))
                }
                break
            }
        }
        if (k == points.size - 1) {
            val dEnd = hypot(p.x - sim.x, p.y - sim.y)
            target = minOf(target, if (dEnd < 1.2f) 0f else sqrt(2 * 2.5f * dEnd))
        }
        val v = sim.speed
        sim.throttle = ((target - v) * 0.4f).coerceIn(0f, 1f)
        sim.brake = ((v - target) * 1.5f).coerceIn(0f, 1f)
        if (target == 0f) sim.brake = 1f
    }

    companion object {
        private fun inGrid(i: Int, j: Int) = i in 0 until CityMap.COLS && j in 0 until CityMap.ROWS

        private fun lanePoint(ci: Int, cj: Int, d: Dir, along: Float) =
            (ci * BLOCK + d.dx * along + d.right().dx * LANE_CENTER) to (cj * BLOCK + d.dy * along + d.right().dy * LANE_CENTER)

        /** An edge to drive along: from crossing (i, j) going d. */
        data class Edge(val i: Int, val j: Int, val d: Dir)

        /** The edges a target point could be reached on, in a direction that puts it in reach. */
        private fun edgesFor(x: Float, y: Float, kerb: Boolean): List<Edge> {
            val i = Math.round(x / BLOCK)
            val j = Math.round(y / BLOCK)
            val out = ArrayList<Edge>()
            if (abs(x - i * BLOCK) <= ROAD_HALF) {
                val j0 = kotlin.math.floor(y / BLOCK).toInt()
                val off = x - i * BLOCK
                if (!kerb || off > 0) out += Edge(i, j0, Dir.North)
                if (!kerb || off < 0) out += Edge(i, j0 + 1, Dir.South)
            } else {
                val i0 = kotlin.math.floor(x / BLOCK).toInt()
                val off = y - j * BLOCK
                if (!kerb || off < 0) out += Edge(i0, j, Dir.East)
                if (!kerb || off > 0) out += Edge(i0 + 1, j, Dir.West)
            }
            return out
        }

        /** Shortest list of edges from [from] to any of [to], with no U-turns. */
        private fun bfs(from: Edge, to: List<Edge>): List<Edge> {
            val prev = HashMap<Edge, Edge?>()
            prev[from] = null
            val queue = ArrayDeque(listOf(from))
            while (queue.isNotEmpty()) {
                val e = queue.removeFirst()
                if (e in to) {
                    val out = ArrayList<Edge>()
                    var c: Edge? = e
                    while (c != null) { out += c; c = prev[c] }
                    return out.reversed()
                }
                val bi = e.i + e.d.dx
                val bj = e.j + e.d.dy
                for (n in listOf(e.d, e.d.left(), e.d.right())) {
                    if (!inGrid(bi + n.dx, bj + n.dy)) continue
                    val ne = Edge(bi, bj, n)
                    if (ne !in prev) { prev[ne] = e; queue.addLast(ne) }
                }
            }
            error("no route")
        }

        fun route(m: Mission): List<Pt> {
            val sd = Dir.entries.first { abs(it.heading - m.start.heading) < 0.01f || (it == Dir.South && abs(abs(m.start.heading) - PI_F) < 0.01f) }
            val si = Math.round((m.start.x - sd.right().dx * LANE_CENTER - sd.dx * 14f) / BLOCK)
            val sj = Math.round((m.start.y - sd.right().dy * LANE_CENTER - sd.dy * 14f) / BLOCK)
            var edge = Edge(si, sj, sd)
            val pts = ArrayList<Pt>()
            for (spot in m.spots) {
                val goals = edgesFor(spot.x, spot.y, kerb = spot.stop)
                val path = bfs(edge, goals)
                for (n in 1 until path.size) {
                    val a = path[n - 1]
                    val b = path[n]
                    val (ex, ey) = lanePoint(b.i, b.j, a.d, -ROAD_HALF - 1f)
                    pts += Pt(ex, ey, turn = a.d != b.d, crossing = b.i to b.j, ns = a.d.northSouth)
                    if (a.d != b.d) {
                        val cx = b.i * BLOCK + (a.d.right().dx + b.d.right().dx) * LANE_CENTER
                        val cy = b.j * BLOCK + (a.d.right().dy + b.d.right().dy) * LANE_CENTER
                        pts += Pt((cx + ex) / 2 + a.d.dx * 1.5f, (cy + ey) / 2 + a.d.dy * 1.5f, turn = true)
                    }
                    val (xx, xy) = lanePoint(b.i, b.j, b.d, ROAD_HALF + 1f)
                    pts += Pt(xx, xy)
                }
                edge = path.last()
                // The spot itself, on the lane.
                val r = edge.d.right()
                val along = (spot.x - edge.i * BLOCK) * edge.d.dx + (spot.y - edge.j * BLOCK) * edge.d.dy
                val (lx, ly) = lanePoint(edge.i, edge.j, edge.d, along)
                pts += Pt(lx + r.dx * 0.6f, ly + r.dy * 0.6f)
            }
            return pts
        }
    }
}
