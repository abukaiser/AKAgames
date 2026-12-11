package com.akagames.app.games.spades

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.random.Random

class SpadesRulesTest {
    private fun c(s: String): Card {
        val suit = when (s.last()) { 'S' -> Suit.Spades; 'H' -> Suit.Hearts; 'D' -> Suit.Diamonds; else -> Suit.Clubs }
        val rank = when (val r = s.dropLast(1)) { "J" -> 11; "Q" -> 12; "K" -> 13; "A" -> 14; else -> r.toInt() }
        return Card(suit, rank)
    }

    /** Plays a whole game with the computer strategy in every seat (or [pick] where given). */
    private fun playGame(seed: Int, pick: (SpadesState, Int) -> Card = SpadesAi::choose, target: Int = 300): SpadesState {
        val r = Random(seed)
        var s = SpadesRules.newGame(r, target)
        var steps = 0
        while (s.phase != SpadesPhase.GameOver) {
            check(steps++ < 20_000) { "game did not finish" }
            s = when {
                s.phase == SpadesPhase.HandOver -> SpadesRules.nextHand(s, r)
                s.trickComplete -> SpadesRules.collectTrick(s)
                s.phase == SpadesPhase.Bidding -> SpadesRules.bid(s, s.turn, SpadesAi.bid(s, s.turn))
                else -> {
                    val card = pick(s, s.turn)
                    assertTrue("illegal $card", card in SpadesRules.legalCards(s, s.turn))
                    SpadesRules.play(s, s.turn, card)
                }
            }
        }
        return s
    }

    @Test fun `the deal gives 13 different cards to each seat and bidding starts left of the dealer`() {
        val s = SpadesRules.newGame(Random(1))
        assertEquals(List(4) { 13 }, s.hands.map { it.size })
        assertEquals(52, s.hands.flatten().toSet().size)
        assertEquals(SpadesRules.next(s.dealer), s.turn)
        assertEquals(SpadesPhase.Bidding, s.phase)
    }

    @Test fun `bids go round once, out of turn bids are ignored, then the left of the dealer leads`() {
        var s = SpadesRules.newGame(Random(2))
        val first = s.turn
        assertEquals(s, SpadesRules.bid(s, SpadesRules.next(first), 3))
        repeat(4) { s = SpadesRules.bid(s, s.turn, 3) }
        assertEquals(SpadesPhase.Playing, s.phase)
        assertEquals(first, s.turn)
        assertEquals(List(4) { 3 }, s.bids)
    }

    private fun playing(hands: List<List<String>>, turn: Int = 0, broken: Boolean = false) = SpadesState(
        target = 300, phase = SpadesPhase.Playing, hands = hands.map { h -> h.map(::c) }, dealer = 3, turn = turn,
        bids = listOf(3, 3, 3, 3), spadesBroken = broken,
    )

    @Test fun `players must follow suit and spades can't be led until broken`() {
        val s = playing(listOf(listOf("AS", "2H", "5C"), listOf("3H", "9S"), listOf("4D"), listOf("KS")))
        assertEquals(setOf(c("2H"), c("5C")), SpadesRules.legalCards(s, 0).toSet())
        assertEquals(setOf(c("AS"), c("2H"), c("5C")), SpadesRules.legalCards(s.copy(spadesBroken = true), 0).toSet())
        val onlySpades = playing(listOf(listOf("AS", "3S"), listOf("2H"), listOf("4D"), listOf("KS")))
        assertEquals(2, SpadesRules.legalCards(onlySpades, 0).size)
        val led = SpadesRules.play(s, 0, c("2H"))
        assertEquals(listOf(c("3H")), SpadesRules.legalCards(led, 1))
        assertTrue(SpadesRules.legalCards(led, 2).isEmpty() || led.turn != 2)
        // Out of turn or illegal plays change nothing.
        assertEquals(led, SpadesRules.play(led, 1, c("9S")))
        assertEquals(led, SpadesRules.play(led, 2, c("4D")))
    }

    @Test fun `a spade beats the led suit, otherwise the highest card of the led suit wins`() {
        val t = listOf(0 to c("KH"), 1 to c("AH"), 2 to c("2S"), 3 to c("AD"))
        assertEquals(2, SpadesRules.currentWinner(t))
        assertEquals(1, SpadesRules.currentWinner(t.take(2)))
        assertEquals(1, SpadesRules.currentWinner(t.take(2) + (3 to c("AC"))))
        assertTrue(SpadesRules.beats(t.take(2), c("3S")))
        assertFalse(SpadesRules.beats(t.take(2), c("QH")))
    }

    @Test fun `playing a spade breaks spades, and the trick goes to its winner who leads next`() {
        var s = playing(listOf(listOf("2H", "3C"), listOf("AH", "4C"), listOf("5S", "5C"), listOf("KH", "6C")))
        s = SpadesRules.play(s, 0, c("2H"))
        s = SpadesRules.play(s, 1, c("AH"))
        s = SpadesRules.play(s, 2, c("5S"))
        assertTrue(s.spadesBroken)
        s = SpadesRules.play(s, 3, c("KH"))
        assertTrue(s.trickComplete)
        assertEquals(2, s.trickWinner)
        s = SpadesRules.collectTrick(s)
        assertEquals(listOf(0, 0, 1, 0), s.tricksWon)
        assertEquals(2, s.turn)
        assertTrue(s.trick.isEmpty())
    }

    private fun finished(bids: List<Int>, tricks: List<Int>, scores: List<Int> = listOf(0, 0), bags: List<Int> = listOf(0, 0), target: Int = 300) =
        SpadesRules.scoreHand(
            SpadesState(target, SpadesPhase.Playing, List(4) { emptyList() }, 0, -1, bids = bids, tricksWon = tricks, scores = scores, bags = bags),
        )

    @Test fun `made bids score ten a trick plus bags, missed bids lose ten a trick`() {
        // Us: bid 3+2=5, won 4+3=7 → 52, 2 bags. Them: bid 4+3=7, won 2+4=6 → -70.
        val s = finished(bids = listOf(3, 4, 2, 3), tricks = listOf(4, 2, 3, 4))
        assertEquals(listOf(52, -70), s.lastHand!!.points)
        assertEquals(listOf(52, -70), s.scores)
        assertEquals(listOf(2, 0), s.bags)
        assertEquals(SpadesPhase.HandOver, s.phase)
    }

    @Test fun `ten bags cost a hundred points`() {
        val s = finished(bids = listOf(2, 4, 2, 3), tricks = listOf(4, 2, 2, 5), bags = listOf(8, 0))
        // Us: bid 4, won 6 → 42, bags 8+2 = 10 → -100, 0 bags left.
        assertEquals(-58, s.scores[0])
        assertEquals(0, s.bags[0])
        assertTrue(s.lastHand!!.bagPenalty[0])
    }

    @Test fun `nil scores a hundred when no trick is taken and loses a hundred otherwise`() {
        // You bid nil and take none; North bids 4 and takes 4. West bids nil but takes 1; East bids 5, takes 8.
        val s = finished(bids = listOf(0, 0, 4, 5), tricks = listOf(0, 1, 4, 8))
        assertEquals(100 + 40, s.lastHand!!.points[0])
        // Them: nil fails (-100), East makes 5 with 3 over → 53; the nil trick is a bag too.
        assertEquals(-100 + 53, s.lastHand!!.points[1])
        assertEquals(listOf(0, 4), s.bags)
    }

    @Test fun `the game ends at the target or at minus two hundred, but a tie plays on`() {
        assertEquals(SpadesPhase.GameOver, finished(listOf(5, 1, 5, 1), listOf(5, 1, 6, 1), scores = listOf(250, 0)).phase)
        assertEquals(0, finished(listOf(5, 1, 5, 1), listOf(5, 1, 6, 1), scores = listOf(250, 0)).winner)
        val sunk = finished(listOf(1, 6, 1, 6), listOf(0, 7, 0, 6), scores = listOf(-180, 0))
        assertEquals(SpadesPhase.GameOver, sunk.phase)
        assertEquals(1, sunk.winner)
        val tie = finished(listOf(3, 3, 3, 3), listOf(3, 3, 4, 3), scores = listOf(240, 241))
        assertEquals(listOf(301, 301), tie.scores)
        assertEquals(SpadesPhase.HandOver, tie.phase)
        assertNull(tie.winner)
    }

    @Test fun `the next hand passes the deal to the left and keeps the scores`() {
        val r = Random(4)
        val over = finished(listOf(3, 3, 3, 3), listOf(3, 3, 4, 3)).copy(dealer = 1)
        val next = SpadesRules.nextHand(over, r)
        assertEquals(2, next.dealer)
        assertEquals(3, next.turn)
        assertEquals(2, next.handNumber)
        assertEquals(over.scores, next.scores)
        assertEquals(SpadesPhase.Bidding, next.phase)
    }

    @Test fun `computer players finish whole games with legal moves`() {
        repeat(20) { seed ->
            val s = playGame(seed)
            assertEquals(SpadesPhase.GameOver, s.phase)
            assertTrue(s.scores.any { it >= 300 || it <= SpadesRules.LOSING_SCORE })
        }
    }

    @Test fun `the computer strategy beats random play`() {
        var wins = 0
        repeat(30) { seed ->
            val random = Random(1000 + seed)
            // Team 0 uses the strategy; team 1 plays random legal cards.
            val s = playGame(seed, pick = { st, seat ->
                if (SpadesRules.team(seat) == 0) SpadesAi.choose(st, seat) else SpadesRules.legalCards(st, seat).random(random)
            })
            if (s.winner == 0) wins++
        }
        assertTrue("strategy won $wins of 30", wins >= 18)
    }

    @Test fun `bid estimates are sensible`() {
        val strong = listOf("AS", "KS", "QS", "JS", "10S", "AH", "KH", "AD", "KD", "AC", "2C", "3C", "4C").map(::c)
        val weak = listOf("2S", "3H", "4H", "5H", "6H", "2D", "3D", "4D", "5D", "2C", "3C", "4C", "5C").map(::c)
        assertTrue(SpadesAi.estimate(strong) >= 8)
        assertEquals(1, SpadesAi.estimate(weak))
    }
}
