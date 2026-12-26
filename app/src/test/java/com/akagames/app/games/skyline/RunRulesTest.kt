package com.akagames.app.games.skyline

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs

/**
 * A careful player: looks at the next row, goes to the nearest lane that can be passed, jumps gaps
 * and low things and slides under high ones.
 */
internal class AutoRunner(private val sim: RunSim) {
    private var handled: Obstacle? = null

    fun think() {
        val v = RunCourse.speedAt(sim.s)
        val roof = sim.course.roofs.firstOrNull { sim.s <= it.end } ?: return
        val next = sim.course.obstacles.firstOrNull { it.end > sim.s - 0.3f }
        if (roof.end < (next?.s ?: Float.MAX_VALUE)) {
            if (sim.grounded && roof.end - sim.s < v * 0.13f) sim.jump()
            return
        }
        next ?: return
        val row = sim.course.obstacles.filter { it.s == next.s }
        fun at(lane: Int) = row.firstOrNull { it.lane == lane }
        if (sim.s < next.s) {
            val to = (0 until RunCourse.LANES).filter { at(it)?.kind?.wall != true }
                .minWith(compareBy({ abs(it - sim.lane) }, { if (at(it) == null) 0 else 1 }))
            if (to != sim.lane && next.s - sim.s < v * 0.8f) sim.swerve(to - sim.lane)
        }
        val o = at(sim.lane) ?: return
        if (handled === o) return
        val time = (o.s + o.kind.length / 2 - sim.s) / v
        if (o.kind.jump && time < RunSim.AIR_TIME / 2) { sim.jump(); handled = o }
        if (o.kind.slide && time < 0.3f) { sim.slide(); handled = o }
    }

    /** Runs until [metres] or the end; returns true if it got there. */
    fun run(metres: Float, dt: Float = 1 / 60f): Boolean {
        sim.start()
        while (sim.s < metres && sim.status == RunStatus.Running) {
            think()
            sim.advance(dt)
        }
        return sim.s >= metres
    }
}

class RunRulesTest {
    private fun RunSim.go(seconds: Float) = repeat((seconds * 120).toInt()) { advance(RunSim.STEP) }

    @Test fun `every course can be run`() {
        val fell = (1..60).filterNot { seed -> AutoRunner(RunSim(seed)).run(5000f) }
        assertEquals("seeds nobody could finish", emptyList<Int>(), fell)
    }

    @Test fun `every row leaves a way through and room to reach it`() {
        for (seed in 1..80) {
            val c = RunCourse(seed)
            c.extend(6000f)
            val rows = c.obstacles.groupBy { it.s }.toSortedMap()
            for ((s, row) in rows) {
                assertTrue("seed $seed at $s", row.count { it.kind.wall } < RunCourse.LANES)
                val roof = c.roofs.single { s >= it.start && s <= it.end }
                assertTrue("on the roof", row.all { it.end < roof.end - RunCourse.speedAt(s) * 0.5f })
                assertTrue("seen after landing", s - roof.start > RunCourse.speedAt(s) * 0.9f)
            }
            rows.keys.zipWithNext { a, b ->
                val clear = b - rows[a]!!.maxOf { it.end }
                assertTrue("seed $seed: $clear m at $a", clear >= RunCourse.speedAt(a) * 0.8f)
            }
            c.roofs.zipWithNext { a, b -> assertTrue("a jump clears it", b.start - a.end < RunCourse.speedAt(a.end) * RunSim.AIR_TIME * 0.7f) }
            for (list in listOf(c.obstacles.map { it.s }, c.powers.map { it.s })) assertEquals("in order", list.sorted(), list)
        }
    }

    @Test fun `the same seed and moves give the same run at any frame rate`() {
        val runs = listOf(1 / 60f, 1 / 120f).map { dt -> RunSim(7).also { AutoRunner(it).run(300f, dt) } }
        // The moves themselves come a frame apart, so compare the course and a run without moves.
        assertEquals(runs[0].course.roofs.last().end, runs[1].course.roofs.last().end, 0f)
        val a = RunSim(3).apply { start(); repeat(120) { advance(1 / 30f) } }
        val b = RunSim(3).apply { start(); repeat(480) { advance(1 / 120f) } }
        assertEquals(a.s, b.s, 0.2f)
        assertEquals(a.status, b.status)
    }

    @Test fun `nothing moves before the start or while paused`() {
        val sim = RunSim(1)
        sim.go(1f); assertEquals(0f, sim.s, 0f)
        sim.jump(); sim.swerve(1); assertEquals(1, sim.lane)
        sim.start(); sim.go(0.5f)
        val s = sim.s
        assertTrue(s > 4f)
        sim.pause(); sim.go(1f); sim.swerve(1)
        assertEquals(s, sim.s, 0f); assertEquals(1, sim.lane)
        sim.start(); sim.go(0.1f); assertTrue(sim.s > s)
    }

    @Test fun `what is drawn moves evenly on any screen`() {
        for (rate in listOf(60f, 90f, 120f, 144f)) {
            val sim = RunSim(3)
            sim.start()
            val at = ArrayList<Float>()
            // Frames are never timed quite evenly: up to a hundredth out.
            repeat(100) { i -> sim.advance((1f + 0.01f * (i % 3 - 1)) / rate); at += sim.atS }
            val moves = at.zipWithNext { a, b -> b - a }.drop(3)
            val middle = moves.average().toFloat()
            assertTrue("$rate: ${moves.min()} to ${moves.max()}", moves.all { abs(it - middle) < middle * 0.04f })
        }
    }

    @Test fun `a change of lane sets off and arrives gently, and is quick`() {
        val sim = RunSim(3)
        sim.start()
        sim.swerve(1)
        val x = ArrayList<Float>()
        repeat(40) { sim.advance(1 / 60f); x += sim.atX }
        val moves = x.zipWithNext { a, b -> b - a }
        assertTrue("never back", moves.all { it >= -1e-4f })
        assertTrue("no jerk: $moves", moves.zipWithNext { a, b -> abs(b - a) }.all { it < RunCourse.LANE * 0.06f })
        assertTrue("clear of its old lane in a fifth of a second: ${x[11]}", x[11] > RunCourse.LANE * 0.9f)
    }

    @Test fun `enough of everything is made before a run`() {
        val most = HashMap<Shape, Int>()
        for (seed in 1..12) {
            val sim = RunSim(seed)
            val player = AutoRunner(sim)
            val scene = RunScene(RunnerLook.Rafi)
            sim.start()
            while (sim.s < 3_000f && sim.status == RunStatus.Running) {
                repeat(6) { player.think(); sim.advance(1 / 60f) }
                val now = HashMap<Shape, Int>()
                scene.lay(sim, 0.1f, RunStage.FAR, light = false, { s, _ -> now.merge(s, 1, Int::plus) })
                now.forEach { (s, n) -> most.merge(s, n, ::maxOf) }
            }
        }
        println("Skyline most: " + Thing.entries.filter { it.shape in most }.joinToString { "Thing.${it.name} to ${most[it.shape]}" })
        for (t in Thing.entries) assertTrue("${t.name}: ${most[t.shape]}", (most[t.shape] ?: 0) <= (RunStage.STOCK[t] ?: 1) + 2)
    }

    @Test fun `jumping, dropping and sliding`() {
        val sim = RunSim(1).apply { start() }
        sim.jump(); sim.go(RunSim.AIR_TIME / 2)
        assertEquals(RunSim.JUMP_HEIGHT, sim.z, 0.1f)
        assertFalse(sim.grounded)
        // Down in the air drops to the roof and rolls straight into a slide.
        sim.slide(); sim.go(0.15f)
        assertTrue(sim.grounded); assertTrue(sim.sliding > 0f)
        // Jumping ends a slide.
        sim.jump(); sim.go(0.05f)
        assertEquals(0f, sim.sliding, 0f); assertTrue(sim.z > 0f)
        // Asked for just before landing, the next jump comes on landing.
        sim.go(RunSim.AIR_TIME - 0.15f); assertFalse(sim.grounded)
        sim.jump(); sim.go(0.25f)
        assertFalse(sim.grounded); assertEquals(3, sim.tally.jumps); assertEquals(1, sim.tally.slides)
    }

    @Test fun `three lanes and no more`() {
        val sim = RunSim(1).apply { start() }
        sim.swerve(-1); sim.swerve(-1); sim.go(0.3f)
        assertEquals(0, sim.lane); assertEquals(-RunCourse.LANE, sim.x, 0.05f)
        sim.swerve(1); sim.swerve(1); sim.swerve(1); sim.go(0.5f)
        assertEquals(2, sim.lane); assertEquals(RunCourse.LANE, sim.x, 0.05f)
    }

    /** A run that goes straight ahead from the start until something happens. */
    private fun straight(seed: Int): Pair<RunSim, List<RunEvent>> {
        val events = ArrayList<RunEvent>()
        val sim = RunSim(seed).apply { onEvent = { events += it }; start() }
        while (sim.status == RunStatus.Running) sim.go(0.1f)
        return sim to events
    }

    @Test fun `running into things or off the edge ends the run, and it can go on three times`() {
        val ends = (1..40).map { straight(it) }
        assertTrue(ends.all { (_, e) -> e.last() == RunEvent.Crash || e.last() == RunEvent.Fall })
        val (sim, _) = ends.first { it.second.last() == RunEvent.Crash }
        val s = sim.s
        assertTrue(sim.carryOn()); assertEquals(RunStatus.Running, sim.status); assertTrue(sim.ghost > 0f)
        sim.go(0.5f); assertTrue("through what it hit", sim.s > s && sim.status == RunStatus.Running)
        while (sim.status == RunStatus.Running) sim.go(0.1f)
        repeat(2) {
            assertTrue(sim.carryOn())
            while (sim.status == RunStatus.Running) sim.go(0.1f)
        }
        assertFalse("no more than three times", sim.carryOn())
    }

    @Test fun `a fall starts again on the next roof`() {
        // Jump everything low and never the gap: found by letting the careful player stop thinking near an edge.
        val sim = RunSim(5).apply { start() }
        val player = AutoRunner(sim)
        while (sim.s < sim.course.roofs[0].end - 3f) { player.think(); sim.advance(1 / 60f) }
        val edge = sim.course.roofs[0].end
        while (sim.status == RunStatus.Running) sim.go(0.02f)
        assertTrue(sim.fell); assertTrue(sim.s >= edge)
        sim.go(0.5f); assertTrue("falling", sim.z < -1f)
        assertTrue(sim.carryOn())
        assertTrue(sim.course.roofAt(sim.s)); assertEquals(0f, sim.z, 0f)
    }

    @Test fun `however long the fall, no roof is skipped`() {
        val sim = RunSim(5).apply { start() }
        val player = AutoRunner(sim)
        while (sim.s < sim.course.roofs[0].end - 3f) { player.think(); sim.advance(1 / 60f) }
        while (sim.status == RunStatus.Running) sim.go(0.02f)
        val next = sim.course.roofs.first { it.start > sim.s - 1f }
        repeat(20) { sim.go(0.1f) }
        assertTrue(sim.carryOn())
        assertTrue("on the very next roof", sim.s >= next.start && sim.s <= next.end)
    }

    @Test fun `clipping the side of something is a stumble, twice is a crash`() {
        var tried = 0
        for (seed in 1..200) {
            val sim = RunSim(seed)
            val stairs = sim.course.obstacles.firstOrNull { it.kind == Hurdle.Stairs } ?: continue
            if (sim.course.obstacles.first().s != stairs.s) continue
            val beside = listOf(stairs.lane - 1, stairs.lane + 1).firstOrNull { l -> l in 0..2 && sim.course.obstacles.none { it.s == stairs.s && it.lane == l } } ?: continue
            val events = ArrayList<RunEvent>()
            sim.onEvent = { events += it }
            sim.start()
            while (sim.lane != beside) { sim.swerve(beside - sim.lane); sim.go(0.2f) }
            while (sim.s < stairs.s + 1.5f) sim.go(1 / 120f)
            sim.swerve(stairs.lane - beside); sim.go(0.2f)
            assertTrue(RunEvent.Stumble in events); assertEquals(RunStatus.Running, sim.status); assertEquals(beside, sim.lane)
            sim.swerve(stairs.lane - beside); sim.go(0.2f)
            assertEquals(RunStatus.Over, sim.status)
            if (++tried == 5) return
        }
        throw AssertionError("only $tried courses to try")
    }

    @Test fun `power-ups work and wear off`() {
        val seen = HashSet<Power>()
        for (seed in 1..40) {
            val sim = RunSim(seed)
            val player = AutoRunner(sim)
            sim.start()
            var saved = false
            sim.onEvent = {
                if (it == RunEvent.Power) {
                    if (sim.magnet > 8.9f) seen += Power.Magnet
                    if (sim.double > 11.9f) seen += Power.Double
                    if (sim.shield) seen += Power.Shield
                    if (sim.wings > 5.9f) seen += Power.Wings
                }
                if (it == RunEvent.Saved) saved = true
            }
            while (sim.s < 3000f && sim.status == RunStatus.Running && !sim.shield) { player.think(); sim.advance(1 / 60f) }
            if (!sim.shield) continue
            // Now run on without looking: the shield takes the first knock and is gone.
            while (!saved && sim.status == RunStatus.Running) sim.go(0.05f)
            assertTrue(saved); assertFalse(sim.shield); assertEquals(RunStatus.Running, sim.status)
        }
        assertEquals(Power.entries.toSet(), seen)
    }

    @Test fun `wings carry the runner over everything, along coins, and down safely`() {
        var flights = 0
        for (seed in 1..60) {
            val sim = RunSim(seed)
            val player = AutoRunner(sim)
            sim.start()
            while (sim.s < 4000f && sim.status == RunStatus.Running && sim.wings <= 0f) { player.think(); sim.advance(1 / 60f) }
            if (sim.wings <= 0f) continue
            flights++
            val coins = sim.course.coins.map { it.s }
            assertEquals("in order", coins.sorted(), coins)
            sim.go(1f)
            assertEquals(RunSim.FLY_HEIGHT, sim.z, 0.3f)
            assertTrue(sim.course.coins.count { it.z > 4f } > 20)
            // Hands off for the rest of the flight: nothing can happen, and it is over before the coins are forgotten.
            sim.go(4.9f)
            assertEquals("seed $seed", RunStatus.Running, sim.status); assertTrue(sim.wings > 0f)
            sim.go(1.2f)
            assertEquals(0f, sim.wings, 0f); assertTrue("down again", sim.z < 1.7f); assertTrue("safe for a moment", sim.ghost > 0f)
            assertEquals(RunStatus.Running, sim.status)
            if (flights == 12) return
        }
        throw AssertionError("only $flights flights")
    }

    @Test fun `barrels and divers are in their lane in good time`() {
        for (kind in listOf(Hurdle.Barrel, Hurdle.Diver)) for (side in listOf(-1, 1)) {
            val o = Obstacle(kind, 1, 1000f, side)
            assertTrue("seen to come", abs(o.xAt(960f)) > 1f)
            val settled = 1000f - RunCourse.TOP_SPEED * 0.65f
            assertEquals(0f, o.xAt(settled), 1e-3f); assertEquals(0f, o.liftAt(settled), 1e-3f)
        }
        for (seed in 1..60) {
            val c = RunCourse(seed)
            c.extend(5000f)
            val barrels = c.obstacles.filter { it.kind == Hurdle.Barrel }
            assertTrue(barrels.isNotEmpty() && barrels.all { it.s > RunCourse.BARRELS_FROM && it.lane + it.side in 0 until RunCourse.LANES })
            assertTrue(c.obstacles.any { it.kind == Hurdle.Diver })
        }
    }

    @Test fun `wings come often, and the other power-ups still do`() {
        val courses = List(60) { RunCourse(it).apply { extend(5000f) } }
        for (c in courses) assertTrue(c.powers.windowed(3).all { w -> w.any { it.power == Power.Wings } })
        fun metres(p: Power) = 60 * 5000 / courses.sumOf { c -> c.powers.count { it.power == p } }
        assertTrue("${metres(Power.Wings)}", metres(Power.Wings) in 400..700)
        for (p in Power.entries - Power.Wings) assertTrue("$p ${metres(p)}", metres(p) < 2000)
    }

    @Test fun `every five hundred metres there is a roof of coins`() {
        val c = RunCourse(4)
        c.extend(4000f)
        for (k in 1..7) {
            val roof = c.roofs.first { it.start >= k * RunCourse.BONUS_EVERY }
            assertTrue(c.obstacles.none { it.s in roof.start..roof.end })
            assertTrue(c.coins.count { it.s in roof.start..roof.end } > 20)
        }
    }

    @Test fun `what lives round the roofs stays little and moves smoothly`() {
        // Where each piece is, frame by frame: nothing in sight may jump.
        val sim = RunSim(9)
        val player = AutoRunner(sim)
        sim.start()
        val life = RunLife()
        val seen = HashSet<Shape>()
        var most = 0
        while (sim.s < 2_200f && sim.status == RunStatus.Running) {
            player.think(); sim.advance(1 / 60f)
            var n = 0
            life.lay(sim, RunStage.FAR, false) { s, p ->
                n++; seen += s
                assertTrue("clear of the runner", abs(p.m[3]) > 3.3f || p.m[11] > 6.5f)
            }
            most = maxOf(most, n)
        }
        println("Skyline life: at most $most pieces")
        assertTrue("$most pieces", most <= 55)
        for (t in listOf(Thing.Gull, Thing.Bat, Thing.Pigeon, Thing.Dove, Thing.Airship)) assertTrue(t.name, t.shape in seen)
    }

    @Test fun `the journey goes on and on, and keeps what is done`() {
        val stages = List(200) { Mission.stage(it) }
        assertTrue(stages.zipWithNext().all { (a, b) -> a.kind != b.kind && b.reward >= a.reward })
        assertTrue(stages.filter { it.kind.single }.all { it.goal <= 6000 })
        var p = RunProgress().on(20_000)
        p = p.after(RunTally(metres = 399)).progress
        assertEquals(0, p.stages); assertEquals(399, p.stage.done); assertEquals(p, RunProgress.from(p.toPrefs()))
        val r = p.after(RunTally(metres = 400))
        assertEquals(MissionKind.Distance, r.stage!!.kind); assertEquals(1, r.progress.stages); assertEquals(0, r.progress.stage.done)
        assertTrue(r.progress.coins >= r.stage!!.reward)
        val half = r.progress.after(RunTally(coins = 50)).progress
        assertEquals(50, half.stage.done); assertEquals("another day", 50, half.on(20_001).stage.done)
        assertEquals(2, half.after(RunTally(coins = 30)).progress.stages)
    }

    @Test fun `it gets quicker, never too quick`() {
        assertEquals(RunCourse.START_SPEED, RunCourse.speedAt(0f), 0.01f)
        assertTrue((0..100).map { RunCourse.speedAt(it * 100f) }.zipWithNext().all { (a, b) -> b > a && b < RunCourse.TOP_SPEED })
    }

    // ----- Coins, characters and missions -----

    @Test fun `characters cost coins and stay yours`() {
        val p = RunProgress(coins = 350)
        assertEquals(p, p.buy(RunnerLook.Bolt)); assertEquals(p, p.choose(RunnerLook.Tara))
        val q = p.buy(RunnerLook.Tara)
        assertEquals(50, q.coins); assertEquals(RunnerLook.Tara, q.runner); assertEquals(q, q.buy(RunnerLook.Tara))
        assertEquals(RunnerLook.Rafi, q.choose(RunnerLook.Rafi).runner)
        assertEquals(q.on(20_000), RunProgress.from(q.on(20_000).toPrefs()))
        assertNull(q.spend(51)); assertEquals(0, q.spend(50)!!.coins)
    }

    @Test fun `three different missions a day, the same for everyone`() {
        for (day in 20_000L..20_400L) {
            val m = Mission.of(day)
            assertEquals(3, m.map { it.kind }.toSet().size); assertEquals(m, Mission.of(day))
        }
        assertTrue((20_000L..20_030L).map { d -> Mission.of(d).map { it.kind } }.toSet().size > 15)
    }

    @Test fun `missions add up over the day and pay once`() {
        val day = (20_000L..21_000L).first { d -> Mission.of(d).map { it.kind }.toSet() == setOf(MissionKind.Coins, MissionKind.Distance, MissionKind.Jumps) }
        var p = RunProgress().on(day)
        val one = RunTally(metres = 100, coins = 10, jumps = 5)
        var r = p.after(one)
        assertEquals(10, r.progress.coins); assertEquals(0, r.reward)
        r = r.progress.after(one)
        assertEquals(20, r.progress.missions.first { it.kind == MissionKind.Coins }.done)
        assertEquals("the best run, not the sum", 100, r.progress.missions.first { it.kind == MissionKind.Distance }.done)
        r = r.progress.after(RunTally(metres = 5000, coins = 500, jumps = 100))
        assertEquals(3, r.finished.size); assertTrue(r.allThree)
        assertEquals(40 + 70 + 120 + RunProgress.ALL_THREE, r.reward)
        p = r.progress
        assertEquals("paid once", 0, p.after(RunTally(metres = 5000, coins = 500, jumps = 100)).reward)
        assertEquals("the same day keeps them", p, p.on(day)); assertEquals("a clock set back too", p, p.on(day - 1))
        assertTrue(p.on(day + 1).missions.none { it.done > 0 }); assertEquals(p.coins, p.on(day + 1).coins)
    }

    @Test fun `damaged saves are mended`() {
        val p = RunProgress.from(mapOf("coins" to "-5", "owned" to "Zed,Tara", "runner" to "Bolt", "day" to "x", "done" to "9999999,-3,q"))
        assertEquals(0, p.coins); assertEquals(setOf(RunnerLook.Rafi, RunnerLook.Tara), p.owned); assertEquals(RunnerLook.Rafi, p.runner)
        assertTrue(p.missions.all { it.done in 0..it.goal })
        assertEquals(RunProgress(), RunProgress.from(emptyMap()))
    }
}
