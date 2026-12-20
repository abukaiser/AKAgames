package com.akagames.app.games.hazari

import com.akagames.app.games.spades.Card
import com.akagames.app.games.spades.Suit
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotSame
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.random.Random

/** Short card names for tests: "AS" ace of spades, "10H", "2C", "KD". */
internal fun c(text: String): Card {
    val suit = when (text.last()) { 'S' -> Suit.Spades; 'H' -> Suit.Hearts; 'D' -> Suit.Diamonds; 'C' -> Suit.Clubs; else -> error(text) }
    val rank = when (val r = text.dropLast(1)) { "A" -> 14; "K" -> 13; "Q" -> 12; "J" -> 11; else -> r.toInt() }
    return Card(suit, rank)
}

internal fun cards(text: String) = text.split(' ').map { c(it) }

internal fun s(text: String) = HazariEvaluator.strength(cards(text))

class HazariRulesTest {

    // ----- Cards and deck -----

    @Test fun deckHas52UniqueCardsWorth360() {
        val deck = HazariDeck.full()
        assertEquals(52, deck.size)
        assertEquals(52, deck.toSet().size)
        assertEquals(360, HazariDeck.points(deck))
        assertEquals(10, HazariDeck.points(c("10S")))
        assertEquals(10, HazariDeck.points(c("AH")))
        assertEquals(5, HazariDeck.points(c("9D")))
        assertEquals(5, HazariDeck.points(c("2C")))
    }

    @Test fun dealGivesEveryone13DifferentCards() {
        repeat(50) { seed ->
            val g = HazariRules.newMatch(Random(seed))
            assertTrue(g.hands.all { it.size == 13 })
            assertEquals(52, g.hands.flatten().toSet().size)
            assertEquals(HazariDeck.full().toSet(), g.hands.flatten().toSet())
        }
    }

    @Test fun cardCodesRoundTrip() {
        for (card in HazariDeck.full()) assertEquals(card, HazariDeck.parse(HazariDeck.code(card)))
    }

    // ----- Combinations -----

    @Test fun combinationsAreRecognised() {
        assertEquals(HazariCombo.Troy, s("AS AH AD").combo)
        assertEquals(HazariCombo.ColourRun, s("AS KS QS").combo)
        assertEquals(HazariCombo.ColourRun, s("AH 2H 3H").combo)
        assertEquals(HazariCombo.Run, s("AS KH QD").combo)
        assertEquals(HazariCombo.Run, s("AC 2D 3H").combo)
        assertEquals(HazariCombo.Colour, s("AS KS JS").combo)
        assertEquals(HazariCombo.Pair, s("AS AH KD").combo)
        assertEquals(HazariCombo.Indi, s("AS 9H 5D").combo)
    }

    @Test fun troysRankByCard() {
        assertTrue(s("AS AH AD") > s("KS KH KD"))
        assertTrue(s("3S 3H 3D") > s("2S 2H 2D"))
    }

    @Test fun combinationOrder() {
        assertTrue("any troy beats a colour run", s("2S 2H 2D") > s("AS KS QS"))
        assertTrue("colour run beats run", s("4S 3S 2S") > s("AS KH QD"))
        assertTrue("run beats colour", s("4S 3H 2D") > s("AS KS JS"))
        assertTrue("colour beats pair", s("5S 3S 2S") > s("AS AH KD"))
        assertTrue("pair beats indi", s("2S 2H 3D") > s("AS KH JD"))
    }

    @Test fun sequencesAKQHighestThenA23() {
        val akq = s("AS KH QD")
        val a23 = s("AC 2D 3H")
        val kqj = s("KS QH JD")
        assertTrue(akq > a23)
        assertTrue(a23 > kqj)
        assertTrue(kqj > s("QC JD 10H"))
        assertTrue(s("4S 3H 2D") < s("5S 4H 3D"))
        assertTrue(s("AS KS QS") > s("AH 2H 3H"))
        assertTrue(s("AH 2H 3H") > s("KD QD JD"))
    }

    @Test fun aceDoesNotWrapAround() {
        assertEquals(HazariCombo.Indi, s("KS AH 2D").combo)
        assertEquals(HazariCombo.Colour, s("KS AS 2S").combo)
        assertEquals(HazariCombo.Indi, s("QS AH 2D").combo)
    }

    @Test fun colourAndIndiCompareHighCardsInOrder() {
        assertTrue(s("AS KS JS") > s("AH KH 10H"))
        assertTrue(s("KH 9H 4H") > s("KD 9D 3D"))
        assertTrue(s("AS 9H 5D") > s("KC QD 10H"))
        assertTrue(s("AS 9H 5D") > s("AC 9D 4H"))
        assertEquals(s("AS 9H 5D"), s("AC 9D 5H"))
    }

    @Test fun pairComparesPairThenKicker() {
        assertTrue(s("AS AH KD") > s("KS KH AD"))
        assertTrue(s("10S 10H AD") > s("10C 10D KH"))
        assertTrue(s("2S 2H 4D") > s("2C 2D 3H"))
    }

    @Test fun suitsNeverBreakTies() {
        assertEquals(s("AS KH QD"), s("AH KD QC"))
        assertEquals(s("AS KS QS"), s("AH KH QH"))
    }

    @Test fun fourCardGroupCountsItsBestThree() {
        assertEquals(s("9S 9H 9D"), s("9S 9H 9D 2C"))
        assertEquals(s("AS KH QD"), s("AS KH QD 5C"))
        assertEquals(HazariCombo.Pair, s("AS AH 7D 2C").combo)
    }

    // ----- Arrangements -----

    private val hand = cards("AS AH AD KS QS JS 9H 8H 2D 5C 7D 3C 4H")

    @Test fun validArrangementIsAccepted() {
        val arr = HazariArrangement(listOf(cards("AS AH AD"), cards("KS QS JS"), cards("9H 8H 4H"), cards("2D 5C 7D 3C")))
        assertTrue(HazariArrangements.problems(hand, arr.groups).toString(), HazariArrangements.isValid(hand, arr))
    }

    @Test fun wrongSizesAreRejected() {
        val groups = listOf(cards("AS AH AD KS"), cards("QS JS"), cards("9H 8H 4H"), cards("2D 5C 7D 3C"))
        assertTrue(ArrangementProblem.Sizes in HazariArrangements.problems(hand, groups))
    }

    @Test fun repeatedOrForeignCardsAreRejected() {
        val repeated = listOf(cards("AS AH AD"), cards("AS QS JS"), cards("9H 8H 4H"), cards("2D 5C 7D 3C"))
        assertTrue(ArrangementProblem.Cards in HazariArrangements.problems(hand, repeated))
        val foreign = listOf(cards("AS AH AD"), cards("KS QS 10S"), cards("9H 8H 4H"), cards("2D 5C 7D 3C"))
        assertTrue(ArrangementProblem.Cards in HazariArrangements.problems(hand, foreign))
    }

    @Test fun strongerLaterGroupIsRejected() {
        val groups = listOf(cards("KS QS JS"), cards("AS AH AD"), cards("9H 8H 4H"), cards("2D 5C 7D 3C"))
        assertEquals(listOf(ArrangementProblem.Order(0, 1)), HazariArrangements.problems(hand, groups))
        // The four-card group's best three (three aces) beats group 3 (an indi).
        val quadTooStrong = listOf(cards("KS QS JS"), cards("9H 8H 4H"), cards("2D 7D 3C"), cards("AS AH AD 5C"))
        assertTrue(HazariArrangements.problems(hand, quadTooStrong).any { it is ArrangementProblem.Order && it.stronger == 3 })
    }

    @Test fun equalGroupsAreAllowed() {
        val h = cards("AS 9H 5D AC 9D 5H KS 8H 4D 3C 7S 6H 2D")
        // Groups 1 and 2 are equal; the four-card group's best three (7-6-3) is below K-8-4.
        val groups = listOf(cards("AS 9H 5D"), cards("AC 9D 5H"), cards("KS 8H 4D"), cards("3C 7S 6H 2D"))
        assertTrue(HazariArrangements.problems(h, groups).toString(), HazariArrangements.isValid(h, HazariArrangement(groups)))
    }

    @Test fun lockRefusesInvalidArrangement() {
        val g = HazariRules.newMatch(Random(1))
        val h = g.hands[0]
        val bad = HazariArrangement(listOf(h.subList(0, 3), h.subList(3, 6), h.subList(6, 9), h.subList(9, 12)))
        assertSame(g, HazariRules.lock(g, 0, bad))
    }

    // ----- Rounds -----

    private fun lockedMatch(seed: Int): HazariState {
        var g = HazariRules.newMatch(Random(seed))
        for (seat in 0..3) g = HazariRules.lock(g, seat, HazariAi.greedy(g.hands[seat]))
        return g
    }

    @Test fun afterEveryoneLocksTheDealersNextPlayerLeads() {
        val g = lockedMatch(3)
        assertEquals(HazariPhase.Playing, g.phase)
        assertEquals(HazariRules.next(g.dealer), g.turn)
        assertEquals(g.turn, g.leader)
    }

    @Test fun lockingTwiceIsRefused() {
        var g = HazariRules.newMatch(Random(4))
        g = HazariRules.lock(g, 0, HazariAi.greedy(g.hands[0]))
        assertSame(g, HazariRules.lock(g, 0, HazariAi.greedy(g.hands[0])))
    }

    @Test fun playersPlayOnceEachInTurn() {
        var g = lockedMatch(5)
        val first = g.turn
        val other = (first + 2) % 4
        assertSame("not your turn", g, HazariRules.play(g, other))
        g = HazariRules.play(g, first)
        assertSame("can't play twice", g, HazariRules.play(g, first))
        assertEquals(HazariRules.next(first), g.turn)
        repeat(3) { g = HazariRules.play(g, g.turn) }
        assertEquals(4, g.table.size)
        assertEquals(4, g.table.map { it.seat }.toSet().size)
        assertTrue(g.roundWinner != null)
        assertEquals(-1, g.turn)
    }

    @Test fun lastOfEqualGroupsWinsTheRound() {
        val plays = listOf(
            HazariPlay(1, cards("AS 9H 5D")),
            HazariPlay(2, cards("AC 9D 5H")),
            HazariPlay(3, cards("KC 2D 3H")),
            HazariPlay(0, cards("4C 6D 8H")),
        )
        assertEquals(2, HazariRules.roundWinner(plays))
        val allSame = listOf(
            HazariPlay(3, cards("AS KH QD")), HazariPlay(0, cards("AH KD QC")),
            HazariPlay(1, cards("AD KC QH")), HazariPlay(2, cards("AC KS QS")),
        )
        assertEquals(2, HazariRules.roundWinner(allSame))
        val strongestFirst = listOf(
            HazariPlay(0, cards("2S 2H 2D")), HazariPlay(1, cards("AS KS QS")),
            HazariPlay(2, cards("AH KD QC")), HazariPlay(3, cards("AD AC KH")),
        )
        assertEquals(0, HazariRules.roundWinner(strongestFirst))
    }

    @Test fun winnerCollectsAndLeadsNextRound() {
        var g = lockedMatch(6)
        repeat(4) { g = HazariRules.play(g, g.turn) }
        val winner = g.roundWinner!!
        val cards = g.table.flatMap { it.cards }
        g = HazariRules.collect(g)
        assertEquals(12, g.collected[winner].size)
        assertTrue(g.collected[winner].containsAll(cards))
        assertEquals(1, g.round)
        assertEquals(winner, g.turn)
        assertEquals(winner, g.leader)
        assertTrue(g.table.isEmpty())
    }

    @Test fun collectBeforeAllFourPlayIsRefused() {
        var g = lockedMatch(7)
        g = HazariRules.play(g, g.turn)
        assertSame(g, HazariRules.collect(g))
    }

    private fun playDeal(start: HazariState): HazariState {
        var g = start
        while (g.phase == HazariPhase.Playing) {
            g = if (g.roundWinner != null) HazariRules.collect(g) else HazariRules.play(g, g.turn)
        }
        return g
    }

    @Test fun aDealHandsOutExactly360PointsAndAllCards() {
        repeat(40) { seed ->
            val g = playDeal(lockedMatch(seed))
            assertEquals(HazariPhase.DealOver, g.phase)
            assertEquals(360, g.lastDeal!!.points.sum())
            assertEquals(360, g.scores.sum())
            assertEquals(52, g.collected.flatten().toSet().size)
            assertTrue(g.hands.all { it.isEmpty() })
            assertEquals(4, g.history.size)
            assertEquals(16, g.history[3].plays.sumOf { it.cards.size })
            assertTrue((0..3).all { g.cardsLeft(it) == 0 })
        }
    }

    @Test fun dealerRotatesAndScoresAccumulate() {
        var g = playDeal(lockedMatch(8))
        val firstScores = g.scores
        val dealer = g.dealer
        g = HazariRules.nextDeal(g, Random(9))
        assertEquals(HazariRules.next(dealer), g.dealer)
        assertEquals(2, g.dealNumber)
        for (seat in 0..3) g = HazariRules.lock(g, seat, HazariAi.greedy(g.hands[seat]))
        g = playDeal(g)
        assertEquals(720, g.scores.sum())
        for (seat in 0..3) assertEquals(firstScores[seat] + g.lastDeal!!.points[seat], g.scores[seat])
    }

    @Test fun matchEndsWhenSomeoneReachesTheTarget() {
        var g = HazariRules.newMatch(Random(10), target = 500)
        var deals = 0
        while (g.phase != HazariPhase.MatchOver) {
            if (g.phase == HazariPhase.DealOver) g = HazariRules.nextDeal(g, Random(deals))
            for (seat in 0..3) g = HazariRules.lock(g, seat, HazariAi.greedy(g.hands[seat]))
            g = playDeal(g)
            deals++
            assertTrue(deals < 50)
        }
        assertTrue(g.scores.max() >= 500)
        val top = g.scores.max()
        assertEquals(g.scores.indices.filter { g.scores[it] == top }, g.winners)
        assertSame(g, HazariRules.nextDeal(g, Random(1)))
    }

    @Test fun highestScoreWinsWhenSeveralReachTargetAndTiesShare() {
        val base = HazariState(1000, HazariPhase.MatchOver, 5, 0, List(4) { emptyList() }, scores = listOf(1010, 1050, 900, 400))
        assertEquals(listOf(1), base.winners)
        val tie = base.copy(scores = listOf(1050, 1050, 900, 400))
        assertEquals(listOf(0, 1), tie.winners)
        val playing = HazariRules.scoreDeal(
            HazariState(
                1000, HazariPhase.Playing, 3, 0, List(4) { emptyList() },
                collected = listOf(HazariDeck.full().subList(0, 13), HazariDeck.full().subList(13, 26), HazariDeck.full().subList(26, 39), HazariDeck.full().subList(39, 52)),
                scores = listOf(950, 960, 0, 0),
            ),
        )
        assertEquals(HazariPhase.MatchOver, playing.phase)
        assertNotSame(emptyList<Int>(), playing.winners)
        assertEquals(listOf(playing.scores.indices.maxBy { playing.scores[it] }), playing.winners)
    }

    @Test fun cannotPlayBeforeEveryoneLocks() {
        var g = HazariRules.newMatch(Random(11))
        g = HazariRules.lock(g, 0, HazariAi.greedy(g.hands[0]))
        assertFalse(HazariRules.canPlay(g, HazariRules.next(g.dealer)))
        assertSame(g, HazariRules.play(g, HazariRules.next(g.dealer)))
    }
}
