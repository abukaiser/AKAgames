package com.akagames.app.games.spades

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.random.Random

class SpadesSeatViewTest {
    /** A game some way into a hand, with a trick on the table and a score. */
    private fun midGame(seed: Int): SpadesState {
        var s = SpadesRules.newGame(Random(seed)).copy(scores = listOf(120, -30), bags = listOf(3, 7))
        while (s.phase == SpadesPhase.Bidding) s = SpadesRules.bid(s, s.turn, SpadesAi.bid(s, s.turn))
        repeat(6) { s = if (s.trickComplete) SpadesRules.collectTrick(s) else SpadesRules.play(s, s.turn, SpadesAi.choose(s, s.turn)) }
        return s
    }

    @Test fun `each seat sees itself at the bottom with its own cards only`() {
        val s = midGame(3)
        for (seat in 0..3) {
            val v = SpadesSeatView.forSeat(s, seat)
            assertEquals(s.hands[seat], v.hands[0])
            assertTrue((1..3).all { v.hands[it].isEmpty() })
            for (p in 0..3) {
                val real = SpadesSeatView.real(p, seat)
                assertEquals(s.bids[real], v.bids[p])
                assertEquals(s.tricksWon[real], v.tricksWon[p])
            }
            assertEquals(SpadesSeatView.position(s.turn, seat), v.turn)
            assertEquals(s.trick.map { SpadesSeatView.position(it.first, seat) to it.second }, v.trick)
        }
    }

    @Test fun `the partner sits opposite and the scores put your team first`() {
        val s = midGame(5)
        assertEquals(2, SpadesSeatView.position(3, 1))
        assertEquals(1, SpadesSeatView.position(0, 3))
        for (seat in listOf(1, 3)) {
            val v = SpadesSeatView.forSeat(s, seat)
            assertEquals(listOf(-30, 120), v.scores)
            assertEquals(listOf(7, 3), v.bags)
        }
        assertEquals(s.scores, SpadesSeatView.forSeat(s, 2).scores)
        assertEquals(s, SpadesSeatView.forSeat(s, 0).copy(hands = s.hands))
    }

    @Test fun `the moves allowed in the view are the real ones`() {
        for (seed in 1..20) {
            val s = midGame(seed)
            val seat = s.turn.takeIf { it >= 0 } ?: continue
            val v = SpadesSeatView.forSeat(s, seat)
            assertEquals(SpadesRules.legalCards(s, seat), SpadesRules.legalCards(v, 0))
            for (other in (0..3).filter { it != seat }) assertTrue(SpadesRules.legalCards(SpadesSeatView.forSeat(s, other), 0).isEmpty())
        }
    }

    @Test fun `a finished hand reads from each team's side`() {
        var s = midGame(8)
        while (s.phase == SpadesPhase.Playing) s = if (s.trickComplete) SpadesRules.collectTrick(s) else SpadesRules.play(s, s.turn, SpadesAi.choose(s, s.turn))
        val r = s.lastHand!!
        val v = SpadesSeatView.forSeat(s, 1).lastHand!!
        assertEquals(listOf(r.points[1], r.points[0]), v.points)
        assertEquals(listOf(r.bids[1], r.bids[0]), v.bids)
        assertEquals(-1, SpadesSeatView.forSeat(s, 1).turn)
    }

    @Test fun `players turn with the table`() {
        assertEquals(listOf("c", "d", "a", "b"), SpadesSeatView.players(listOf("a", "b", "c", "d"), 2))
        assertEquals(listOf("b", "c", "d", "a"), SpadesSeatView.players(listOf("a", "b", "c", "d"), 1))
    }
}
