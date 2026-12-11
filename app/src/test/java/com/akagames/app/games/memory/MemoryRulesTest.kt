package com.akagames.app.games.memory

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.random.Random

class MemoryRulesTest {

    private fun pairOf(state: MemoryState, index: Int): Int =
        state.cards.indices.first { it != index && state.cards[it].symbol == state.cards[index].symbol }

    private fun nonPairOf(state: MemoryState, index: Int): Int =
        state.cards.indices.first { state.cards[it].symbol != state.cards[index].symbol && !state.cards[it].matched }

    @Test fun `new board has eight pairs, all face down`() {
        val s = MemoryRules.newGame(Random(1))
        assertEquals(16, s.cards.size)
        assertEquals((0 until 8).flatMap { listOf(it, it) }, s.cards.map { it.symbol }.sorted())
        assertTrue(s.cards.none { it.faceUp || it.matched })
        assertEquals(0, s.moves)
    }

    @Test fun `boards are shuffled`() {
        val layouts = (0 until 10).map { MemoryRules.newGame(Random(it)).cards.map { c -> c.symbol } }.toSet()
        assertTrue(layouts.size > 1)
    }

    @Test fun `first card does not count a move`() {
        val r = MemoryRules.flip(MemoryRules.newGame(Random(2)), 0)
        assertEquals(FlipOutcome.FirstCard, r.outcome)
        assertEquals(0, r.state.moves)
        assertTrue(r.state.cards[0].faceUp)
    }

    @Test fun `tapping the same card twice is ignored`() {
        val s = MemoryRules.flip(MemoryRules.newGame(Random(2)), 0).state
        val r = MemoryRules.flip(s, 0)
        assertEquals(FlipOutcome.Ignored, r.outcome)
        assertEquals(0, r.state.moves)
    }

    @Test fun `a match counts one move and stays visible`() {
        val s0 = MemoryRules.newGame(Random(3))
        val partner = pairOf(s0, 0)
        val r = MemoryRules.flip(MemoryRules.flip(s0, 0).state, partner)
        assertEquals(FlipOutcome.Match, r.outcome)
        assertEquals(1, r.state.moves)
        assertTrue(r.state.cards[0].matched && r.state.cards[partner].matched)
        assertEquals(1, r.state.pairsFound)
        assertFalse(r.state.locked)
        assertEquals(FlipOutcome.Ignored, MemoryRules.flip(r.state, 0).outcome)
    }

    @Test fun `a mismatch counts one move, locks input, then turns back over`() {
        val s0 = MemoryRules.newGame(Random(4))
        val other = nonPairOf(s0, 0)
        val r = MemoryRules.flip(MemoryRules.flip(s0, 0).state, other)
        assertEquals(FlipOutcome.Mismatch, r.outcome)
        assertEquals(1, r.state.moves)
        assertTrue(r.state.locked)
        val third = s0.cards.indices.first { it != 0 && it != other }
        assertEquals("input is locked during the delay", FlipOutcome.Ignored, MemoryRules.flip(r.state, third).outcome)

        val hidden = MemoryRules.hideMismatch(r.state)
        assertFalse(hidden.locked)
        assertFalse(hidden.cards[0].faceUp)
        assertFalse(hidden.cards[other].faceUp)
        assertEquals(1, hidden.moves)
    }

    @Test fun `perfect play finishes in eight moves`() {
        var s = MemoryRules.newGame(Random(5))
        while (!s.isComplete) {
            val a = s.cards.indices.first { !s.cards[it].matched }
            s = MemoryRules.flip(MemoryRules.flip(s, a).state, pairOf(s, a)).state
        }
        assertEquals(8, s.moves)
        assertEquals(8, s.pairsFound)
    }

    @Test fun `moves count every attempt including mismatches`() {
        var s = MemoryRules.newGame(Random(6))
        var mismatches = 0
        while (!s.isComplete) {
            val a = s.cards.indices.first { !s.cards[it].matched }
            if (mismatches < 3) {
                s = MemoryRules.hideMismatch(MemoryRules.flip(MemoryRules.flip(s, a).state, nonPairOf(s, a)).state)
                mismatches++
            }
            s = MemoryRules.flip(MemoryRules.flip(s, a).state, pairOf(s, a)).state
        }
        assertEquals(11, s.moves)
        assertNotEquals(0, mismatches)
    }
}
