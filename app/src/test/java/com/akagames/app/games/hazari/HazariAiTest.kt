package com.akagames.app.games.hazari

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.random.Random

class HazariAiTest {

    @Test fun everyLevelMakesValidArrangements() {
        for (level in HazariLevel.entries) {
            repeat(if (level == HazariLevel.Expert) 15 else 40) { seed ->
                val g = HazariRules.newMatch(Random(seed))
                for (seat in 0..3) {
                    val arr = HazariAi.arrange(HazariKnowledge.of(g, seat), level, Random(seed * 7 + seat))
                    assertTrue("$level seed $seed: ${HazariArrangements.problems(g.hands[seat], arr.groups)}", HazariArrangements.isValid(g.hands[seat], arr))
                }
            }
        }
    }

    @Test fun greedyIsAlwaysValid() {
        repeat(300) { seed ->
            val hand = HazariDeck.shuffled(Random(seed)).take(13)
            assertTrue(HazariArrangements.isValid(hand, HazariAi.greedy(hand)))
        }
    }

    @Test fun suggestionIsValidAndRepeatable() {
        val hand = HazariDeck.shuffled(Random(42)).take(13)
        val a = HazariAi.suggest(hand)
        assertTrue(HazariArrangements.isValid(hand, a))
        assertEquals(a, HazariAi.suggest(hand.shuffled(Random(1))))
    }

    /**
     * The computer only gets [HazariKnowledge]: its own cards and past public results. Two states
     * that differ only in the other players' hidden cards must give the same arrangement.
     */
    @Test fun aiNeverUsesHiddenCards() {
        val g = HazariRules.newMatch(Random(5))
        val mine = g.hands[1]
        // Swap the other three hands around: everything the AI may not see changes.
        val swapped = g.copy(hands = listOf(g.hands[2], mine, g.hands[3], g.hands[0]))
        for (level in HazariLevel.entries) {
            val a = HazariAi.arrange(HazariKnowledge.of(g, 1), level, Random(3))
            val b = HazariAi.arrange(HazariKnowledge.of(swapped, 1), level, Random(3))
            assertEquals(level.name, a, b)
        }
    }

    @Test fun troyHandPutsTheTroyFirst() {
        val hand = cards("AS AH AD 2C 5D 7H 9S JC 4D 6S 8C 10H QD")
        val arr = HazariAi.suggest(hand)
        assertTrue(HazariArrangements.isValid(hand, arr))
        assertEquals(HazariCombo.Troy, HazariEvaluator.strength(arr.groups[0]).combo)
    }

    /** Average points per deal for [hero] (seat 0) at [level] against three greedy players. */
    private fun averagePoints(level: HazariLevel, deals: Int): Double {
        var total = 0
        repeat(deals) { d ->
            var g = HazariRules.newMatch(Random(1000 + d))
            g = HazariRules.lock(g, 0, HazariAi.arrange(HazariKnowledge.of(g, 0), level, Random(d)))
            for (seat in 1..3) g = HazariRules.lock(g, seat, HazariAi.greedy(g.hands[seat]))
            while (g.phase == HazariPhase.Playing) g = if (g.roundWinner != null) HazariRules.collect(g) else HazariRules.play(g, g.turn)
            total += g.lastDeal!!.points[0]
        }
        return total.toDouble() / deals
    }

    @Test fun strongerLevelsScoreMore() {
        val deals = 160
        val easy = averagePoints(HazariLevel.Easy, deals)
        val medium = averagePoints(HazariLevel.Medium, deals)
        val expert = averagePoints(HazariLevel.Expert, deals)
        println("Hazari average points per deal vs greedy players: easy=$easy medium=$medium expert=$expert (fair share 90)")
        assertTrue("medium $medium should beat easy $easy", medium > easy)
        assertTrue("expert $expert should beat a fair share", expert > 90.0)
        assertTrue("expert $expert should not be worse than medium $medium by much", expert >= medium - 3)
    }

    @Test fun expertSearchIsQuick() {
        val hand = HazariDeck.shuffled(Random(9)).take(13)
        val start = System.nanoTime()
        repeat(3) { HazariAi.arrange(HazariKnowledge(hand), HazariLevel.Expert, Random(it)) }
        val ms = (System.nanoTime() - start) / 3_000_000
        println("Hazari expert arrangement: $ms ms")
        assertTrue("took $ms ms", ms < 3_000)
    }
}
