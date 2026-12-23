package com.akagames.app.games.eggcatcher

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.random.Random

class EggRulesTest {
    private fun playing(mode: EggMode = EggMode.B) = EggRules.newGame(mode).copy(status = EggStatus.Playing, readyLeft = 0f)

    /** A round with no eggs or friend coming, to try one egg at a time. */
    private fun quiet(mode: EggMode = EggMode.B) = playing(mode).copy(spawnIn = 1e6f, friendLeft = 1e6f)

    private fun EggState.run(seconds: Float, random: Random = Random(1), each: (EggState) -> EggState = { it }): EggState {
        var s = this
        repeat((seconds / EggRules.STEP).toInt()) { s = EggRules.step(each(s), random) }
        return s
    }

    private fun oneEgg(lane: Lane, basket: Lane, from: EggState = quiet()) =
        from.copy(basket = basket, eggs = listOf(Egg(1, lane)))

    /** The lane of the egg that will need the basket next. */
    private fun mostUrgent(s: EggState) = s.eggs.filter { it.live }.maxByOrNull { it.progress }

    @Test fun `an egg is caught in its own position and in no other`() {
        for (lane in Lane.entries) for (basket in Lane.entries) {
            val end = oneEgg(lane, basket).run(5f)
            assertEquals("$lane, basket $basket", if (lane == basket) 1 else 0, end.score)
            assertEquals("$lane, basket $basket", if (lane == basket) 0 else 2, end.halfMisses)
        }
    }

    @Test fun `an egg goes through its states in order`() {
        fun phases(basket: Lane): List<EggPhase?> {
            val seen = mutableListOf<EggPhase?>()
            oneEgg(Lane.UpperLeft, basket).run(8f) { s -> s.also { val p = it.eggs.firstOrNull()?.phase; if (seen.lastOrNull() != p || seen.isEmpty()) seen += p } }
            // Once its place is clear, the next egg may come.
            return seen.take(seen.indexOf(null) + 1)
        }
        assertEquals(listOf(EggPhase.Spawning, EggPhase.Falling, EggPhase.Caught, null), phases(Lane.UpperLeft))
        assertEquals(listOf(EggPhase.Spawning, EggPhase.Falling, EggPhase.Missed, EggPhase.Broken, null), phases(Lane.LowerRight))
    }

    @Test fun `a tap just after the egg reaches the end still catches it, a later one does not`() {
        fun late(seconds: Float): EggState {
            var atEnd = 0f
            return oneEgg(Lane.UpperRight, Lane.LowerLeft).run(5f) { s ->
                if (s.eggs.firstOrNull()?.progress == 1f) atEnd += EggRules.STEP
                if (atEnd >= seconds) EggRules.move(s, Lane.UpperRight) else s
            }
        }
        assertEquals(1, late(0.08f).score)
        assertEquals(0, late(0.2f).score)
    }

    @Test fun `a miss counts half while the friend is at the window`() {
        val friend = quiet().copy(friendOut = true)
        val once = oneEgg(Lane.UpperLeft, Lane.LowerLeft, friend).run(4.4f)
        assertEquals(1, once.halfMisses)
        assertTrue(once.eggs.single().half)
        // Two and a half misses are not the end; three are.
        assertFalse(oneEgg(Lane.UpperLeft, Lane.LowerLeft, friend.copy(halfMisses = 4)).run(5f).isOver)
        assertTrue(oneEgg(Lane.UpperLeft, Lane.LowerLeft, friend.copy(halfMisses = 5)).run(5f).isOver)
        // Two and a half and a full one are shown as three.
        assertEquals(6, oneEgg(Lane.UpperLeft, Lane.LowerLeft, quiet().copy(halfMisses = 5)).run(5f).halfMisses)
        assertEquals(listOf("0", "½", "1", "1½", "2", "2½", "3"), (0..6).map(EggScoring::missText))
    }

    @Test fun `three misses end the round and nothing moves the basket after`() {
        // Left alone with four coops, the basket is soon in the wrong place three times.
        var s = playing()
        val random = Random(3)
        var steps = 0
        while (!s.isOver) { s = EggRules.step(s, random); assertTrue(steps++ < 60 * 120) }
        assertEquals(6, s.halfMisses)
        assertSame(s, EggRules.move(s, Lane.UpperRight))
        val after = s.run(5f, random)
        assertEquals(s.score, after.score)
        assertEquals(s.laid, after.laid)
        assertTrue(after.eggs.isEmpty())
        assertSame(after, EggRules.pause(after))
        assertSame(after, EggRules.resume(after))
    }

    @Test fun `a miss clears the ramps and gives a moment's rest`() {
        val s = quiet().copy(basket = Lane.LowerLeft, spawnIn = 0.1f, nextEggId = 3, eggs = listOf(Egg(1, Lane.UpperLeft, EggPhase.Falling, 0.99f), Egg(2, Lane.UpperRight, EggPhase.Falling, 0.9f)))
        val missed = s.run(0.5f)
        assertEquals(1, missed.misses)
        assertTrue(missed.eggs.none { it.live })
        val laid = missed.laid
        assertEquals(laid, missed.run(1.4f).laid)
        assertTrue(missed.run(3f).laid > laid)
    }

    @Test fun `misses are cleared at 200 and 500, and only there`() {
        for (mode in EggMode.entries) for (score in 1..1600) {
            val s = quiet(mode).copy(score = score - 1, halfMisses = 3)
            val next = EggScoring.catchEggs(s, 1)
            val clears = score % 1000 in listOf(200, 500)
            assertEquals("$mode at $score", if (clears) 0 else 3, next.halfMisses)
            assertEquals("$mode at $score", if (clears) EggNotice.Recovered else if (score % 100 == 0) EggNotice.Slower else null, next.notice)
        }
        // Two eggs in one step can't jump over the milestone.
        assertEquals(0, EggScoring.catchEggs(quiet().copy(score = 199, halfMisses = 5), 2).halfMisses)
    }

    @Test fun `the thresholds belong to the mode's settings`() {
        val config = EggMode.A.config.copy(recoveryAt = listOf(100), easeEvery = 50, easeBy = 1f)
        assertEquals(EggDifficulty.pace(config, 0), EggDifficulty.pace(config, 50), 0f)
        assertEquals(EggDifficulty.pace(config, 49), EggDifficulty.pace(config, 99), 0f)
    }

    @Test fun `the pace climbs within a hundred, eases at the next, and each hundred is faster than the last`() {
        for (mode in EggMode.entries) {
            val c = mode.config
            for (score in 0..1500) {
                val before = EggDifficulty.pace(c, score)
                val after = EggDifficulty.pace(c, score + 1)
                if ((score + 1) % 100 == 0) assertTrue("eases at ${score + 1}", after < before) else assertTrue("climbs at $score", after > before)
                assertTrue("no jumps at $score", after - before < 0.01f)
                assertTrue(EggDifficulty.pace(c, score + 100) > before)
                assertTrue(EggDifficulty.rollSeconds(c, score) in c.rollFastest..c.rollStart)
                assertTrue(EggDifficulty.laySeconds(c, score) >= c.minGap)
            }
        }
        for (score in 0..1000 step 50) {
            assertTrue(EggDifficulty.rollSeconds(EggMode.B.config, score) < EggDifficulty.rollSeconds(EggMode.A.config, score))
            assertTrue(EggDifficulty.laySeconds(EggMode.B.config, score) < EggDifficulty.laySeconds(EggMode.A.config, score))
        }
    }

    @Test fun `Game A rests one coop, chosen by the misses, and Game B uses all four`() {
        val resting = (0..5).map { EggSpawner.restingLane(EggMode.A, it) }
        assertEquals(listOf(Lane.LowerLeft, Lane.LowerRight, Lane.LowerRight, Lane.UpperLeft, Lane.UpperLeft, Lane.UpperRight), resting)
        assertTrue((0..5).all { EggSpawner.restingLane(EggMode.B, it) == null })
        for (halves in 0..5) {
            assertEquals(Lane.entries.toSet() - resting[halves]!!, lanesUsed(EggMode.A, halves))
            assertEquals(Lane.entries.toSet(), lanesUsed(EggMode.B, halves))
        }
    }

    private fun lanesUsed(mode: EggMode, halves: Int): Set<Lane> {
        val used = mutableSetOf<Lane>()
        var s = playing(mode).copy(halfMisses = halves)
        val random = Random(halves)
        repeat(60 * 120) {
            mostUrgent(s)?.let { e -> s = EggRules.move(s, e.lane) }
            s = EggRules.step(s, random)
            s.eggs.forEach { used += it.lane }
        }
        assertEquals(halves, s.halfMisses)
        return used
    }

    /** Plays with one tap at most every [tap] seconds, always to the egg that lands next. Returns the round after [until] points. */
    private fun autopilot(mode: EggMode, seed: Int, tap: Float, until: Int, watch: (EggState) -> Unit = {}): EggState {
        var s = EggRules.newGame(mode)
        val random = Random(seed)
        var sinceTap = 1f
        while (s.score < until && !s.isOver) {
            sinceTap += EggRules.STEP
            val lane = mostUrgent(s)?.lane
            if (sinceTap >= tap && lane != null && lane != s.basket) { s = EggRules.move(s, lane); sinceTap = 0f }
            s = EggRules.step(s, random)
            watch(s)
        }
        return s
    }

    @Test fun `every egg can be caught, however far the round goes`() {
        for (mode in EggMode.entries) for (seed in 1..4) {
            // Eggs end their ramps at least this far apart, whatever the speed does in between.
            var lastEnd = -10f
            var score = 0
            var closest = 10f
            val s = autopilot(mode, seed, tap = 0.4f, until = 1200) {
                if (it.score > score) { closest = minOf(closest, it.time - lastEnd); lastEnd = it.time; score = it.score }
            }
            assertEquals("$mode seed $seed misses", 0, s.misses)
            assertEquals(1200, s.score)
            assertTrue("$mode seed $seed closest $closest", closest >= mode.config.minGap * 0.8f)
        }
    }

    @Test fun `eggs come in greater numbers as the score rises, more so in Game B`() {
        fun most(mode: EggMode, from: Int, to: Int): Pair<Int, Float> {
            var most = 0; var start = -1f; var end = 0f
            autopilot(mode, 5, 0.2f, to) { if (it.score >= from) { if (start < 0) start = it.time; end = it.time; most = maxOf(most, it.eggs.count { e -> e.live }) } }
            return most to (to - from) / (end - start)
        }
        val a0 = most(EggMode.A, 0, 40); val a9 = most(EggMode.A, 800, 880)
        val b0 = most(EggMode.B, 0, 40); val b9 = most(EggMode.B, 800, 880)
        assertTrue("$a0 $a9 $b0 $b9", a0.first >= 2 && a9.first > a0.first && b9.first > b0.first)
        assertTrue("$a0 $a9 $b0 $b9", a9.second > a0.second * 1.5f && b9.second > b0.second * 1.5f && b0.second > a0.second && b9.second > a9.second)
    }

    @Test fun `the friend comes and goes`() {
        var s = playing(EggMode.A)
        val random = Random(2)
        var out = 0; var changes = 0
        repeat(120 * 120) {
            val before = s.friendOut
            mostUrgent(s)?.let { e -> s = EggRules.move(s, e.lane) }
            s = EggRules.step(s, random)
            if (s.friendOut) out++
            if (s.friendOut != before) changes++
        }
        assertTrue("out $out", out in 120 * 20..120 * 70)
        assertTrue("changes $changes", changes >= 6)
    }

    @Test fun `nothing changes while paused, and the countdown is kept`() {
        val ready = EggRules.newGame(EggMode.A).run(0.5f)
        assertEquals(EggStatus.Ready, ready.status)
        assertEquals(0, ready.laid)
        val paused = EggRules.pause(ready)
        assertSame(paused, paused.run(5f))
        assertSame(paused, EggRules.move(paused, Lane.UpperRight))
        assertEquals(ready, EggRules.resume(paused))
        val on = EggRules.pause(playing().run(3f))
        assertTrue(on.eggs.isNotEmpty())
        assertSame(on, on.run(5f))
        assertEquals(EggStatus.Playing, EggRules.resume(on).status)
        assertNull(on.notice)
    }

    @Test fun `each event has its sound and a new round is silent`() {
        val s = playing().copy(time = 5f, score = 4, moves = 2, misses = 1)
        assertEquals(listOf("EggCatch"), eggSounds(s, s.copy(score = 5)).map { it.name })
        assertEquals(listOf("EggPress"), eggSounds(s, s.copy(moves = 3)).map { it.name })
        assertEquals(listOf("EggBreak"), eggSounds(s, s.copy(misses = 2)).map { it.name })
        assertEquals(listOf("EggRoll"), eggSounds(s, s.copy(rolls = 1)).map { it.name })
        assertEquals(listOf("EggMilestone"), eggSounds(s, s.copy(score = 5, milestones = 1)).map { it.name })
        assertEquals(listOf("EggBreak", "EggOver"), eggSounds(s, s.copy(misses = 2, status = EggStatus.GameOver)).map { it.name })
        assertEquals(emptyList<String>(), eggSounds(s, EggRules.newGame(EggMode.B)).map { it.name })
    }
}
