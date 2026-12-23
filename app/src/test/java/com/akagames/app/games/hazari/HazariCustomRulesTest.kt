package com.akagames.app.games.hazari

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.random.Random

/** Settings › Custom Game Rules: each house rule, and that a match plays through under all of them. */
class HazariCustomRulesTest {
    private val pairOverColour = listOf(HazariCombo.Troy, HazariCombo.ColourRun, HazariCombo.Run, HazariCombo.Pair, HazariCombo.Colour, HazariCombo.Indi)
    private val upsideDown = HazariCombo.entries.toList()
    private val all = HazariRuleSet(
        firstWinsTie = true, lowAceRun = true, order = pairOverColour,
        freeOrder = true, randomLeader = true, clockwise = true,
    )

    private fun s(text: String, rules: HazariRuleSet) = HazariEvaluator.strength(cards(text), rules)

    @Test fun rulesRoundTripAsText() {
        assertEquals("", HazariRuleSet.STANDARD.encode())
        assertEquals(all, HazariRuleSet.decode(all.encode()))
        assertEquals(HazariRuleSet(lowAceRun = true, clockwise = true), HazariRuleSet.decode("ac"))
        assertEquals(HazariRuleSet.STANDARD, HazariRuleSet.decode(null))
        assertEquals(HazariRuleSet(freeOrder = true), HazariRuleSet.decode("fz?"))
        // The older Pair-beats-Colour letter, and orders that don't name each combination once.
        assertEquals(HazariRuleSet(order = pairOverColour), HazariRuleSet.decode("p"))
        for (bad in listOf("o", "o54321", "o554321", "o5432109", "o943210")) assertEquals(bad, HazariRuleSet.STANDARD, HazariRuleSet.decode(bad))
        for (combo in HazariCombo.entries) for (by in listOf(-9, -1, 1, 9)) {
            val r = HazariRuleSet.STANDARD.moved(combo, by)
            assertEquals(r, HazariRuleSet.decode(r.encode()))
        }
    }

    @Test fun groupsRankInTheChosenOrder() {
        val std = HazariRuleSet.STANDARD
        assertEquals(listOf(HazariCombo.Troy, HazariCombo.ColourRun, HazariCombo.Run, HazariCombo.Colour, HazariCombo.Pair, HazariCombo.Indi), std.order)
        assertEquals(std, std.moved(HazariCombo.Troy, -1))
        assertEquals(std, std.moved(HazariCombo.Indi, 1))
        assertEquals(HazariRuleSet(order = pairOverColour), std.moved(HazariCombo.Pair, -1))
        val samples = listOf("2S 2H 2D", "4S 3S 2S", "4S 3H 2D", "5H 3H 2H", "2S 2H 3D", "5S 3H 2D")
        for (r in listOf(std, HazariRuleSet(order = pairOverColour), HazariRuleSet(order = upsideDown), std.moved(HazariCombo.Colour, -3))) {
            assertEquals(r.order, samples.map { s(it, r) }.sortedDescending().map { it.combo })
        }
        // Four cards count as the three that rank best under the match's order.
        assertEquals(HazariCombo.Colour, s("AS KS 9S AH", std).combo)
        assertEquals(HazariCombo.Pair, s("AS KS 9S AH", HazariRuleSet(order = pairOverColour)).combo)
    }

    @Test fun standardRulesRankAsBefore() {
        val std = HazariRuleSet.STANDARD
        assertTrue(s("AS 2H 3D", std) > s("KS QH JD", std))
        assertTrue(s("9H 7H 2H", std) > s("AS AH KD", std))
        // Combinations read back the same under any rules.
        for (r in listOf(std, all)) {
            assertEquals(HazariCombo.Pair, s("AS AH KD", r).combo)
            assertEquals(HazariCombo.Colour, s("9H 7H 2H", r).combo)
            assertEquals(HazariCombo.Run, s("AS 2H 3D", r).combo)
            assertEquals(HazariCombo.Troy, s("2S 2H 2D", r).combo)
        }
    }

    @Test fun lowAceRunMakesA23TheLowestRun() {
        val r = HazariRuleSet(lowAceRun = true)
        assertTrue(s("4S 3H 2D", r) > s("AS 2H 3D", r))
        assertTrue(s("AS KH QD", r) > s("KS QH JD", r))
        // Still a run, so it beats any Colour.
        assertTrue(s("AS 2H 3D", r) > s("AH KH 9H", r))
        assertTrue(s("AS 2S 3S", r) > s("KD QD JC", r))
    }

    @Test fun pairCanBeatColour() {
        val r = HazariRuleSet(order = pairOverColour)
        assertTrue(s("2S 2H 3D", r) > s("AH KH 9H", r))
        assertTrue(s("3S 2H 4D", r) > s("2S 2H 3D", r))
        assertTrue(s("AH KH 9H", r) > s("AS KD 9C", r))
        assertTrue(s("KS QH JD", r) > s("AS AH KD", r))
    }

    @Test fun firstOfEqualGroupsCanWin() {
        val plays = listOf(
            HazariPlay(1, cards("AS 9H 5D")),
            HazariPlay(2, cards("AC 9D 5H")),
            HazariPlay(3, cards("KC 2D 3H")),
            HazariPlay(0, cards("4C 6D 8H")),
        )
        assertEquals(2, HazariRules.roundWinner(plays))
        assertEquals(1, HazariRules.roundWinner(plays, HazariRuleSet(firstWinsTie = true)))
        assertEquals(1, HazariRules.leadingPlay(plays, HazariRuleSet(firstWinsTie = true))!!.seat)
    }

    @Test fun anyOrderAllowsAStrongerLaterGroup() {
        val hand = cards("AS AH AD KS QS JS 9H 8H 4H 2D 5C 7D 3C")
        val groups = listOf(cards("KS QS JS"), cards("AS AH AD"), cards("9H 8H 4H"), cards("2D 5C 7D 3C"))
        assertFalse(HazariArrangements.isValid(hand, HazariArrangement(groups)))
        assertTrue(HazariArrangements.isValid(hand, HazariArrangement(groups), HazariRuleSet(freeOrder = true)))
        // Sizes and cards still count.
        val wrong = listOf(cards("KS QS JS AS"), cards("AH AD 9H"), cards("8H 4H 2D"), cards("5C 7D 3C"))
        assertFalse(HazariArrangements.isValid(hand, HazariArrangement(wrong), HazariRuleSet(freeOrder = true)))
    }

    @Test fun clockwisePlayAndDealing() {
        val r = HazariRuleSet(clockwise = true)
        assertEquals(3, HazariRules.next(0, r))
        assertEquals(1, HazariRules.next(0))
        var g = HazariRules.newMatch(Random(7), dealer = 2, rules = r)
        for (seat in 0..3) g = HazariRules.lock(g, seat, HazariAi.greedy(g.hands[seat], r))
        assertEquals(1, g.turn) // the player after the dealer, going clockwise
        val first = g.turn
        g = HazariRules.play(g, first)
        assertEquals(0, g.turn)
        repeat(3) { g = HazariRules.play(g, g.turn) }
        assertEquals(4, g.table.size)
    }

    @Test fun aRandomPlayerCanLeadRoundOne() {
        val r = HazariRuleSet(randomLeader = true)
        val leaders = (1..40).map { seed ->
            var g = HazariRules.newMatch(Random(seed), dealer = 0, rules = r)
            for (seat in 0..3) g = HazariRules.lock(g, seat, HazariAi.greedy(g.hands[seat], r))
            assertEquals(g.opener, g.turn)
            g.turn
        }
        assertEquals("every seat leads sometimes", setOf(0, 1, 2, 3), leaders.toSet())
    }

    @Test fun computerPlayersFollowTheRules() {
        for (seed in 1..6) {
            val hand = HazariRules.newMatch(Random(seed)).hands[0]
            for (rules in listOf(HazariRuleSet.STANDARD, all, HazariRuleSet(order = pairOverColour), HazariRuleSet(freeOrder = true), HazariRuleSet(order = upsideDown))) {
                for (level in HazariLevel.entries) {
                    val arr = HazariAi.arrange(HazariKnowledge(hand, rules = rules), level, Random(seed))
                    assertTrue("$level $rules", HazariArrangements.isValid(hand, arr, rules))
                }
                assertTrue(HazariArrangements.isValid(hand, HazariAi.suggest(hand, rules = rules), rules))
            }
        }
    }

    @Test fun aWholeMatchPlaysThroughUnderEveryRule() {
        val random = Random(11)
        var g = HazariRules.newMatch(random, target = 300, rules = all)
        var deals = 0
        while (g.phase != HazariPhase.MatchOver) {
            for (seat in 0..3) g = HazariRules.lock(g, seat, HazariAi.arrange(HazariKnowledge.of(g, seat), HazariLevel.Medium, random))
            assertEquals(HazariPhase.Playing, g.phase)
            while (g.phase == HazariPhase.Playing) {
                g = if (g.roundWinner != null) HazariRules.collect(g) else HazariRules.play(g, g.turn)
            }
            deals++
            assertEquals(deals * HazariDeck.TOTAL_POINTS, g.scores.sum())
            if (g.phase == HazariPhase.DealOver) g = HazariRules.nextDeal(g, random)
            assertTrue("the match ends", deals < 20)
        }
        assertTrue(g.scores.max() >= 300)
        assertEquals(all, g.rules)
    }

    @Test fun rulesAreSavedAndSentWithTheMatch() {
        var g = HazariRules.newMatch(Random(3), rules = all)
        for (seat in 0..3) g = HazariRules.lock(g, seat, HazariAi.greedy(g.hands[seat], all))
        val back = HazariSave.read(HazariSave.write(g))
        assertNotNull(back)
        assertEquals(all, back!!.rules)
        assertEquals(g.opener, back.opener)
        val msg = HazariWire.decode(HazariWire.encode(HazariMsg.Table(HazariView.forSeat(g, 2), List(4) { com.akagames.app.games.spades.Seat.Empty }, "Abu")))
        assertEquals(all, (msg as HazariMsg.Table).game.rules)
        val lobby = HazariWire.decode(HazariWire.encode(HazariMsg.Lobby(List(4) { com.akagames.app.games.spades.Seat.Empty }, 1, 500, "Abu", all)))
        assertEquals(all, (lobby as HazariMsg.Lobby).rules)
    }

    @Test fun winningGroupsSavedBeforeHouseRulesStillCompare() {
        val old = HazariCombo.Pair.ordinal * HazariStrength.COMBO_STEP + 77
        assertEquals(HazariStrength.of(HazariCombo.Pair, 77, HazariRuleSet.STANDARD).code, HazariStrength.upgrade(old))
        val indi = HazariStrength.of(HazariCombo.Indi, 900, HazariRuleSet.STANDARD).code
        assertEquals(indi, HazariStrength.upgrade(indi))
        val troy = HazariStrength.of(HazariCombo.Troy, 14, HazariRuleSet.STANDARD).code
        assertEquals(troy, HazariStrength.upgrade(troy))
        // With another combination at the bottom, low codes are today's own and stay as they are.
        val weakest = HazariRuleSet(order = upsideDown)
        val low = HazariStrength.of(HazariCombo.Troy, 9, weakest).code
        assertEquals(low, HazariStrength.upgrade(low, weakest))
    }
}
