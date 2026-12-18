package com.akagames.app.games.blocks

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class BlocksRulesTest {
    // A small level: the key block (A) is held up by B, which can move down out of the way.
    //   o o o o o o
    //   o o o o B o
    //   A A o o B o
    //   o o o o o o
    //   o o o o o o
    //   o o o o o o
    private val simple = BlocksLevel(BlocksPack.Beginner, 1, "oooooo" + "ooooBo" + "AAooBo" + "oooooo" + "oooooo" + "oooooo", 2)

    @Test fun `layouts are read into blocks and written back`() {
        val blocks = BlocksRules.parse(simple.layout)
        assertEquals(listOf(Block('A', 2, 0, 2, true), Block('B', 1, 4, 2, false)), blocks)
        assertEquals(simple.layout, BlocksRules.encode(blocks))
        assertEquals(listOf(12, 13), blocks[0].cells)
        assertEquals(listOf(10, 16), blocks[1].cells)
    }

    @Test fun `blocks slide only along their length and never through each other`() {
        val s = BlocksRules.start(simple)
        // The key block can go as far as B allows; B can go down to the bottom but not up past the top.
        assertEquals(0..2, BlocksRules.range(s.blocks, 'A'))
        assertEquals(0..4, BlocksRules.range(s.blocks, 'B'))
        assertNull(BlocksRules.move(s, 'A', 3))
        assertNull(BlocksRules.move(s, 'A', 0)) // no move
        assertNull(BlocksRules.move(s, 'Z', 1))
        val moved = BlocksRules.move(s, 'B', 3)!!
        assertEquals(1, moved.moves)
        assertEquals(Block('B', 3, 4, 2, false), moved.blocks[1])
        assertEquals(0..4, BlocksRules.range(moved.blocks, 'A'))
        assertFalse(moved.isSolved)
        val solved = BlocksRules.move(moved, 'A', 4)!!
        assertTrue(solved.isSolved)
        assertEquals(2, solved.moves)
        // Nothing moves once it's solved, and undo is over too.
        assertNull(BlocksRules.move(solved, 'B', 0))
        assertNull(BlocksRules.undo(solved))
    }

    @Test fun `undo takes back a move and reset starts over`() {
        val s = BlocksRules.start(simple)
        assertNull(BlocksRules.undo(s))
        val a = BlocksRules.move(s, 'B', 4)!!
        val b = BlocksRules.move(a, 'A', 2)!!
        val back = BlocksRules.undo(b)!!
        assertEquals(a.blocks, back.blocks)
        assertEquals(1, back.moves)
        assertEquals(s.blocks, BlocksRules.undo(back)!!.blocks)
        assertEquals(s, BlocksRules.reset(b))
    }

    @Test fun `the solver finds the shortest way out and hints follow it`() {
        val s = BlocksRules.start(simple)
        // B moves out of row 3 (up to the top, or down), then A drives to the exit.
        val path = BlocksRules.solve(s.blocks)!!
        assertEquals(2, path.size)
        assertEquals('B', path[0].first)
        assertTrue(path[0].second == 0 || path[0].second >= 3)
        assertEquals('A' to 4, path[1])
        var t = s
        repeat(10) { BlocksRules.hint(t)?.let { (id, p) -> t = BlocksRules.move(t, id, p)!! } }
        assertTrue(t.isSolved)
        assertEquals(simple.minMoves, t.moves)
        assertNull(BlocksRules.hint(t))
        // A layout with no way out has no solution.
        val stuck = BlocksRules.parse("oooooo" + "ooooBo" + "AAooBo" + "ooooBo" + "ooooCo" + "ooooCo")
        assertNull(BlocksRules.solve(stuck))
    }

    @Test fun `every level is a fair puzzle that takes exactly its stated moves`() {
        assertEquals(150, BlocksLevels.all.size)
        assertEquals(BlocksLevels.all.size, BlocksLevels.all.map { it.layout }.toSet().size)
        for (pack in BlocksPack.entries) {
            val levels = BlocksLevels.inPack(pack)
            assertEquals(30, levels.size)
            assertEquals((1..30).toList(), levels.map { it.number })
            assertEquals(levels.map { it.minMoves }.sorted(), levels.map { it.minMoves })
        }
        // Each pack is harder on average than the one before.
        val averages = BlocksPack.entries.map { p -> BlocksLevels.inPack(p).map { it.minMoves }.average() }
        assertEquals(averages.sorted(), averages)
        for (level in BlocksLevels.all) {
            val blocks = BlocksRules.parse(level.layout)
            val key = blocks.first { it.id == BlocksRules.KEY }
            assertTrue("$level key", key.horizontal && key.length == 2 && key.row == BlocksRules.EXIT_ROW)
            assertTrue("$level sizes", blocks.all { it.length in 2..3 })
            assertFalse("$level solved already", BlocksRules.start(level).isSolved)
            val path = BlocksRules.solve(blocks)
            assertEquals("${level.pack} ${level.number}", level.minMoves, path!!.size)
            var s = BlocksRules.start(level)
            for ((id, p) in path) s = BlocksRules.move(s, id, p)!!
            assertTrue(s.isSolved)
        }
    }

    @Test fun `stars reward the fewest moves`() {
        assertEquals(3, BlocksRules.stars(10, 10))
        assertEquals(2, BlocksRules.stars(15, 10))
        assertEquals(1, BlocksRules.stars(16, 10))
        assertEquals(2, BlocksRules.stars(7, 4))
        assertEquals(1, BlocksRules.stars(8, 4))
    }

    @Test fun `levels open one after another in each pack`() {
        val easy = BlocksLevels.inPack(BlocksPack.Beginner)
        val none = emptyMap<String, String>()
        assertTrue(BlockEscapeGame.unlocked(none, easy[0]))
        assertFalse(BlockEscapeGame.unlocked(none, easy[1]))
        val one = mapOf(BlockEscapeGame.starsKey(easy[0].index) to "2")
        assertTrue(BlockEscapeGame.unlocked(one, easy[1]))
        assertFalse(BlockEscapeGame.unlocked(one, easy[2]))
        assertEquals(2, BlockEscapeGame.stars(one, easy[0]))
        assertEquals(0, BlockEscapeGame.stars(one, easy[1]))
        // Only Beginner's first level is open from the start; the other packs wait (see below).
        assertEquals(listOf(true, false, false, false, false), BlocksPack.entries.map { BlockEscapeGame.unlocked(none, BlocksLevels.inPack(it)[0]) })
    }

    @Test fun `a pack opens once the pack before it is solved in full`() {
        fun solved(vararg levels: BlocksLevel) = levels.associate { BlockEscapeGame.starsKey(it.index) to "1" }
        val beginner = BlocksLevels.inPack(BlocksPack.Beginner)
        val easy = BlocksLevels.inPack(BlocksPack.Easy)
        assertTrue(BlockEscapeGame.packOpen(emptyMap(), BlocksPack.Beginner))
        assertFalse(BlockEscapeGame.packOpen(emptyMap(), BlocksPack.Easy))
        assertFalse(BlockEscapeGame.unlocked(emptyMap(), easy[0]))
        // All but one of Beginner is not enough.
        assertFalse(BlockEscapeGame.packOpen(solved(*beginner.dropLast(1).toTypedArray()), BlocksPack.Easy))
        val all = solved(*beginner.toTypedArray())
        assertTrue(BlockEscapeGame.packOpen(all, BlocksPack.Easy))
        assertTrue(BlockEscapeGame.unlocked(all, easy[0]))
        assertFalse(BlockEscapeGame.unlocked(all, easy[1]))
        assertFalse(BlockEscapeGame.packOpen(all, BlocksPack.Medium))
        // A pack already played in stays open, and its solved levels too.
        val old = solved(easy[5])
        assertTrue(BlockEscapeGame.packOpen(old, BlocksPack.Easy))
        assertTrue(BlockEscapeGame.unlocked(old, easy[5]) && BlockEscapeGame.unlocked(old, easy[6]))
        // The first 60 levels keep their places, so saved stars stay with the same puzzles.
        assertEquals("BBooJJIIoooHAAoEoHGooEooGoooCCGoDDFF", BlocksLevels.all[0].layout)
        assertEquals("ooDoJJoIDoGooIAAGooooEEHoCCCFHoBBoFH", BlocksLevels.all[59].layout)
    }
}
