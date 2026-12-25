package com.akagames.app.games.glowgrid

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.random.Random

class GlowRulesTest {
    private fun shape(name: String) = GlowShapes.all.indexOfFirst { it.name == name }
    private fun board(vararg rows: String) = List(64) { i -> if (rows.getOrNull(i / 8)?.getOrNull(i % 8) == '#') 1 else 0 }
    private fun state(colors: List<Int>, vararg shapes: String) =
        GlowState(GlowMode.Classic, colors, 0L, List(3) { i -> shapes.getOrNull(i)?.let { GlowPiece(shape(it), 2) } }, 5L)

    @Test fun `every shape stays in its box and is drawn once`() {
        assertEquals(GlowShapes.all.size, GlowShapes.all.map { it.squares }.toSet().size)
        for (s in GlowShapes.all) {
            assertEquals(s.size, s.at(0, 0).countOneBits())
            assertEquals(s.size, s.at(GRID - s.width, GRID - s.height).countOneBits())
            assertEquals("over the right edge", 0L, s.at(GRID - s.width + 1, 0))
            assertEquals("over the bottom edge", 0L, s.at(0, GRID - s.height + 1))
            assertEquals(0L, s.at(-1, 0))
        }
    }

    @Test fun `a piece scores its squares and leaves the tray`() {
        val g = state(board(), "bar of 3", "square")
        val m = GlowRules.play(g, 0, 2, 4)!!
        assertEquals(3, m.state.score)
        assertEquals(listOf(34, 35, 36), m.state.colors.indices.filter { m.state.colors[it] == 2 })
        assertNull(m.state.tray[0])
        assertNotNull(m.state.tray[1])
        assertNull("the place is empty now", GlowRules.play(m.state, 0, 0, 0))
        assertNull("taken squares", GlowRules.play(m.state, 1, 3, 4))
        assertNull("off the board", GlowRules.play(m.state, 1, 7, 0))
    }

    @Test fun `a full row bursts, and a row and column together score more`() {
        val row = GlowRules.play(state(board("#####..."), "bar of 3", "square"), 0, 5, 0)!!
        assertEquals(listOf(0), row.rows)
        assertEquals(0L, row.state.board)
        assertTrue(row.boardCleared)
        assertEquals(3 + 10 + GlowRules.BOARD_CLEAR, row.points)

        val cross = board("#######.", ".......#", ".......#", ".......#", ".......#", ".......#", ".......#", "#......#")
        val both = GlowRules.play(state(cross, "single square", "square"), 0, 7, 0)!!
        assertEquals(2, both.lines)
        assertEquals(1 + 30, both.points)
        assertEquals("only what was in neither line is left", 1L shl 56, both.state.board)
        assertEquals("the preview shows the same squares", both.burst, GlowRules.preview(state(cross).board, GlowShapes.all[shape("single square")], 7, 0))
    }

    @Test fun `a streak multiplies bursts and ends after three pieces without one`() {
        val g = state(board("#######.", "", "#######."), "single square", "single square", "square").copy(streak = 2)
        val first = GlowRules.play(g, 0, 7, 0)!!
        assertEquals(3, first.state.streak)
        assertEquals(1 + 10 * 3, first.points)
        var s = first.state
        for ((slot, col) in listOf(1 to 0, 2 to 3)) s = GlowRules.play(s, slot, col, 5)!!.state
        assertEquals("two without a burst keep it", 3, s.streak)
        val slot = s.tray.indexOfFirst { it!!.outline.fitsSomewhere(s.board) }
        val o = s.tray[slot]!!.outline
        val spot = (0 until 64).first { o.fits(s.board, it % 8, it / 8) && GlowRules.preview(s.board, o, it % 8, it / 8) == 0L }
        assertEquals("the third ends it", 0, GlowRules.play(s, slot, spot % 8, spot / 8)!!.state.streak)
    }

    @Test fun `the round is over when nothing left fits`() {
        val checker = List(64) { if ((it / 8 + it % 8) % 2 == 0) 1 else 0 }
        assertTrue(state(checker, "square").stuck)
        assertFalse(state(checker, "square", "single square").stuck)
        assertNull(GlowRules.play(state(checker, "square"), 0, 0, 0))
    }

    private fun canPlayAll(board: Long, shapes: List<GlowShape>): Boolean {
        if (shapes.isEmpty()) return true
        for ((i, s) in shapes.withIndex()) for (sq in 0 until 64) {
            if (!s.fits(board, sq % 8, sq / 8)) continue
            val after = (board or s.at(sq % 8, sq / 8)) and GlowRules.preview(board, s, sq % 8, sq / 8).inv()
            if (canPlayAll(after, shapes.filterIndexed { j, _ -> j != i })) return true
        }
        return false
    }

    @Test fun `every deal can be played in some order, however full the board`() {
        val r = Random(3)
        repeat(400) { n ->
            var b = 0L
            val fill = 0.2f + 0.65f * r.nextFloat()
            for (i in 0 until 64) if (r.nextFloat() < fill) b = b or (1L shl i)
            // No board in play ever holds a full line.
            for (i in 0 until 8) {
                if (b and rowMask(i) == rowMask(i)) b = b and (1L shl (i * 8 + r.nextInt(8))).inv()
                if (b and columnMask(i) == columnMask(i)) b = b and (1L shl (r.nextInt(8) * 8 + i)).inv()
            }
            val (pieces, _) = GlowRules.deal(b, n.toLong())
            assertEquals(3, pieces.map { it.color }.toSet().size)
            assertTrue("deal $n", canPlayAll(b, pieces.map { it.outline }))
        }
    }

    @Test fun `its sounds wait until it is opened`() {
        assertEquals(GlowGridGame.sounds, com.akagames.app.sound.Sfx.entries.filter { it.onDemand && it.name.startsWith("Glow") })
    }

    @Test fun `the same seed plays the same round`() {
        assertEquals(GlowRules.classic(9), GlowRules.classic(9))
        assertEquals("a level's board does not depend on the pieces", GlowRules.quest(4, 1).colors, GlowRules.quest(4, 2).colors)
        assertEquals(GlowRules.quest(4, 1).gems, GlowRules.quest(4, 2).gems)
    }

    /** A simple player: always the move that leaves the board tidiest, looking one piece ahead. */
    private fun bestMove(g: GlowState): GlowMove? {
        var best: GlowMove? = null
        var most = Int.MIN_VALUE
        for (slot in 0..2) {
            val o = g.tray[slot]?.outline ?: continue
            for (sq in 0 until 64) {
                if (!o.fits(g.board, sq % 8, sq / 8)) continue
                val lines = GlowRules.preview(g.board, o, sq % 8, sq / 8)
                val after = (g.board or o.at(sq % 8, sq / 8)) and lines.inv()
                var edges = 0
                for (i in 0 until 64) {
                    val on = after ushr i and 1L
                    if (i % 8 < 7 && on != after ushr (i + 1) and 1L) edges++
                    if (i < 56 && on != after ushr (i + 8) and 1L) edges++
                }
                val value = (g.gems and lines).countOneBits() * 12 - after.countOneBits() * 2 - edges
                if (value > most) {
                    most = value
                    best = GlowRules.play(g, slot, sq % 8, sq / 8)
                }
            }
        }
        return best
    }

    private fun playOut(start: GlowState, moves: Int): GlowState {
        var g = start
        repeat(moves) {
            if (g.over) return g
            val m = bestMove(g)!!
            for (i in 0 until 8) assertFalse("a full line is never left", m.state.board and rowMask(i) == rowMask(i) || m.state.board and columnMask(i) == columnMask(i))
            assertEquals("stars sit in blocks", 0L, m.state.gems and m.state.board.inv())
            g = m.state
        }
        return g
    }

    @Test fun `every quest level can be won, and gets harder`() {
        for (level in (1..30) + listOf(50, 100, 500)) {
            val start = GlowRules.quest(level, 1)
            assertTrue("level $level has stars", start.gemsLeft >= 3)
            assertEquals("stars sit in blocks", 0L, start.gems and start.board.inv())
            assertFalse(start.over)
            val won = (1L..12L).any { playOut(GlowRules.quest(level, it), 400).won }
            assertTrue("level $level can be won", won)
        }
        assertTrue(GlowRules.quest(20, 1).gemsLeft > GlowRules.quest(1, 1).gemsLeft)
    }

    @Test fun `classic rounds last, and end`() {
        val rounds = (1L..12L).map { playOut(GlowRules.classic(it), 600) }
        println("Glow Grid simple player: moves ${rounds.map { it.moves }}, scores ${rounds.map { it.score }}")
        assertTrue("a careful player gets going", rounds.count { it.moves >= 30 } >= 9)
        assertTrue("but it is no walk in the park", rounds.any { it.over })
    }
}
