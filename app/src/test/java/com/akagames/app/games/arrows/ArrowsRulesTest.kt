package com.akagames.app.games.arrows

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs

class ArrowsRulesTest {
    /** Clears a level by always taking the first arrow that can leave; the taps it took. */
    private fun clear(start: ArrowsState): ArrowsState {
        var s = start
        while (!s.won) {
            val a = ArrowsRules.free(s) ?: return s
            s = (ArrowsRules.tap(s, a.head) as ArrowTap.Out).state
        }
        return s
    }

    @Test fun everyLevelIsSoundAndCanBeCleared() {
        val started = System.nanoTime()
        for (d in ArrowsDifficulty.entries) for (n in 1..60) {
            val level = ArrowsRules.level(d, n)
            val name = "${d.label} $n"
            val w = level.width
            val seen = HashSet<Int>()
            for (a in level.arrows) {
                assertTrue(name, a.length >= 2)
                for (c in a.cells) {
                    assertTrue("$name: open square", level.open[c])
                    assertTrue("$name: overlap", seen.add(c))
                }
                // Each square of an arrow is next to the one before.
                a.cells.zipWithNext { p, q -> assertEquals(name, 1, abs(p % w - q % w) + abs(p / w - q / w)) }
            }
            val open = level.open.count { it }
            assertTrue("$name: well filled (${seen.size} of $open)", seen.size >= open * 0.6f)
            val s = ArrowsState(level)
            // A puzzle: most arrows are blocked at the start.
            val grid = ArrowsRules.occupancy(s)
            val freeAtStart = level.arrows.count { ArrowsRules.canLeave(s, it, grid) }
            assertTrue("$name: $freeAtStart of ${level.arrows.size} free at the start", freeAtStart < level.arrows.size)
            assertTrue("$name can be cleared", clear(s).won)
        }
        val ms = (System.nanoTime() - started) / 1_000_000
        assertTrue("making levels took $ms ms", ms < 20_000)
    }

    @Test fun levelsAreTheSameEveryTimeAndGrow() {
        assertEquals(ArrowsRules.level(ArrowsDifficulty.Normal, 7), ArrowsRules.level(ArrowsDifficulty.Normal, 7))
        val first = ArrowsRules.level(ArrowsDifficulty.Hard, 1)
        val later = ArrowsRules.level(ArrowsDifficulty.Hard, 40)
        assertTrue(later.width * later.height > first.width * first.height)
        assertEquals(ArrowsShape.Heart, ArrowsRules.level(ArrowsDifficulty.Normal, 3).shape)
        assertEquals(ArrowsShape.Square, ArrowsRules.level(ArrowsDifficulty.Normal, 4).shape)
    }

    @Test fun aClearArrowLeavesAndABlockedOneCostsAHeart() {
        val s = ArrowsRules.start(ArrowsDifficulty.Normal, 2)
        val grid = ArrowsRules.occupancy(s)
        val free = s.arrows.first { ArrowsRules.canLeave(s, it, grid) }
        val blocked = s.arrows.first { !ArrowsRules.canLeave(s, it, grid) }

        // Any square of the arrow will do.
        val out = ArrowsRules.tap(s, free.cells.first()) as ArrowTap.Out
        assertTrue(free.id in out.state.gone)
        assertEquals(s.left - 1, out.state.left)
        assertEquals(ArrowsRules.HEARTS, out.state.hearts)

        val bump = ArrowsRules.tap(s, blocked.head) as ArrowTap.Bumped
        assertEquals(ArrowsRules.HEARTS - 1, bump.state.hearts)
        assertEquals(s.gone, bump.state.gone)
        val (by, run) = ArrowsRules.inTheWay(s, blocked)!!
        assertEquals(by, bump.by)
        assertEquals(run, bump.run)

        // An empty square does nothing.
        val empty = (0 until s.level.width * s.level.height).firstOrNull { grid[it] < 0 }
        if (empty != null) assertTrue(ArrowsRules.tap(s, empty) is ArrowTap.Missed)
    }

    @Test fun threeBumpsAndTheLevelIsLost() {
        var s = ArrowsRules.start(ArrowsDifficulty.Hard, 5)
        val grid = ArrowsRules.occupancy(s)
        val blocked = s.arrows.first { !ArrowsRules.canLeave(s, it, grid) }
        repeat(ArrowsRules.HEARTS) { s = ArrowsRules.tap(s, blocked.head).state }
        assertTrue(s.lost)
        assertTrue(s.over)
        val free = s.arrows.first { ArrowsRules.canLeave(s, it, grid) }
        assertTrue("nothing moves once it's over", ArrowsRules.tap(s, free.head) is ArrowTap.Missed)
    }

    @Test fun hintsShowAnArrowThatCanLeave() {
        var s = ArrowsRules.start(ArrowsDifficulty.Easy, 1)
        repeat(ArrowsRules.HINTS) {
            val (a, next) = ArrowsRules.hint(s)!!
            assertTrue(ArrowsRules.canLeave(s, a))
            assertEquals(s.hintsLeft - 1, next.hintsLeft)
            s = next
        }
        assertNull(ArrowsRules.hint(s))
        assertFalse(s.won)
        assertTrue(clear(s).won)
    }

    @Test fun arrowsSideBySideNeverShareAColour() {
        for (d in ArrowsDifficulty.entries) for (n in 1..40) {
            val level = ArrowsRules.level(d, n)
            val colour = ArrowsLook.colours(level)
            val owner = IntArray(level.width * level.height) { -1 }
            level.arrows.forEach { a -> a.cells.forEach { owner[it] = a.id } }
            for (a in level.arrows) {
                assertTrue(colour[a.id] in ArrowsLook.Dark.indices)
                for (c in a.cells) {
                    val x = c % level.width
                    val y = c / level.width
                    for ((nx, ny) in listOf(x + 1 to y, x to y + 1)) {
                        if (nx >= level.width || ny >= level.height) continue
                        val o = owner[ny * level.width + nx]
                        if (o >= 0 && o != a.id) assertTrue("$d $n: arrows ${a.id} and $o touch in one colour", colour[o] != colour[a.id])
                    }
                }
            }
            // Plenty of colours are used, not just two.
            assertTrue("$d $n", colour.toSet().size >= minOf(5, level.arrows.size))
        }
    }

    @Test fun everyHeartLeftIsAStar() {
        assertEquals(3, ArrowOutGame.starsFor(3))
        assertEquals(2, ArrowOutGame.starsFor(2))
        assertEquals(1, ArrowOutGame.starsFor(1))
        val prefs = mapOf(
            ArrowOutGame.levelKey(ArrowsDifficulty.Easy) to "4",
            ArrowOutGame.starsKey(ArrowsDifficulty.Easy, 1) to "3",
            ArrowOutGame.starsKey(ArrowsDifficulty.Easy, 2) to "1",
            ArrowOutGame.starsKey(ArrowsDifficulty.Easy, 3) to "2",
            ArrowOutGame.starsKey(ArrowsDifficulty.Easy, 9) to "3",
        )
        assertEquals(6, ArrowOutGame.totalStars(prefs, ArrowsDifficulty.Easy))
        assertEquals(0, ArrowOutGame.totalStars(prefs, ArrowsDifficulty.Hard))
        assertEquals(3, ArrowOutGame.cleared(prefs))
    }
}
