package com.akagames.app.games.hazari

import com.akagames.app.games.spades.Card
import kotlin.random.Random

/** How well a computer player arranges its cards. */
enum class HazariLevel { Easy, Medium, Expert }

/**
 * What a computer player may know when it arranges: its own 13 cards and the public results of
 * earlier deals (every group is shown face up when it is played, so the winning groups of past
 * rounds are known to everyone). It never sees another player's cards.
 */
data class HazariKnowledge(
    val hand: List<Card>,
    val pastDeals: List<HazariDealResult> = emptyList(),
    /** The house rules, which everyone knows. */
    val rules: HazariRuleSet = HazariRuleSet.STANDARD,
) {
    companion object {
        /** What [seat] knows in [state]: nothing beyond its own hand, the finished deals and the rules. */
        fun of(state: HazariState, seat: Int) = HazariKnowledge(state.hands[seat], state.deals, state.rules)
    }
}

/**
 * The computer players. In Hazari the skill is in the arrangement: once UP is pressed, the groups
 * are played in order. So each level is a way of splitting 13 cards into 3 + 3 + 3 + 4.
 *
 * - Easy takes its strongest group first, then the strongest of what is left, and so on, and now
 *   and then (about a third of the time) starts with a weaker group than it could.
 * - Medium looks at every legal split and picks the one worth the most points, judging each round
 *   against a small sample of hands the other players might hold, and against the groups that won
 *   rounds in earlier deals.
 * - Expert does the same with a large sample of possible opposing hands made only from the 39 cards
 *   it cannot see, so its own cards' effect on what others can hold is counted, and leans more on
 *   how this match's rounds have been won so far.
 *
 * Every level ranks groups by the match's house rules, and when they allow any order, Medium and
 * Expert also choose which round each group goes to.
 */
object HazariAi {

    fun arrange(knowledge: HazariKnowledge, level: HazariLevel, random: Random): HazariArrangement = when (level) {
        HazariLevel.Easy -> easy(knowledge.hand, random, knowledge.rules)
        HazariLevel.Medium -> search(knowledge, random, samples = 24, historyWeight = 0.35)
        HazariLevel.Expert -> search(knowledge, random, samples = 220, historyWeight = 0.6)
    }

    /** The arrangement offered by Auto-arrange and used for hints: the Expert's choice. */
    fun suggest(hand: List<Card>, pastDeals: List<HazariDealResult> = emptyList(), rules: HazariRuleSet = HazariRuleSet.STANDARD): HazariArrangement {
        // Sorted first, so the same cards always get the same suggestion whatever their order.
        val sorted = hand.sortedWith(HazariDeck.byRank)
        return search(HazariKnowledge(sorted, pastDeals, rules), Random(sorted.joinToString { HazariDeck.code(it) }.hashCode()), samples = 160, historyWeight = 0.5)
    }

    // ---------------------------------------------------------------------------------------------
    // Greedy: strongest group first
    // ---------------------------------------------------------------------------------------------

    /**
     * The strongest three cards, then the strongest three of the rest, then again, and the last four.
     * Always legal: each group is the best of a set that contains every later group's cards.
     */
    fun greedy(hand: List<Card>, rules: HazariRuleSet = HazariRuleSet.STANDARD): HazariArrangement {
        val left = hand.toMutableList()
        val groups = mutableListOf<List<Card>>()
        repeat(3) {
            val best = strongestTriple(left, rules)
            groups += best
            left.removeAll(best.toSet())
        }
        groups += left.toList()
        return HazariArrangement(groups)
    }

    /** The strongest three cards of [cards] (ties keep the first found). */
    fun strongestTriple(cards: List<Card>, rules: HazariRuleSet = HazariRuleSet.STANDARD): List<Card> = strongestTriples(cards, 1, rules).first()

    private fun strongestTriples(cards: List<Card>, count: Int, rules: HazariRuleSet): List<List<Card>> {
        val all = ArrayList<Pair<List<Card>, Int>>()
        for (i in 0 until cards.size - 2) for (j in i + 1 until cards.size - 1) for (k in j + 1 until cards.size) {
            all += listOf(cards[i], cards[j], cards[k]) to HazariEvaluator.strength(cards[i], cards[j], cards[k], rules).code
        }
        return all.sortedByDescending { it.second }.take(count).map { it.first }
    }

    /** Greedy, with a chance of starting from one of the next-best groups instead of the best. */
    fun easy(hand: List<Card>, random: Random, rules: HazariRuleSet = HazariRuleSet.STANDARD): HazariArrangement {
        val greedy = greedy(hand, rules)
        if (random.nextFloat() >= 0.35f) return greedy
        val first = strongestTriples(hand, 6, rules).drop(1).random(random)
        val rest = hand - first.toSet()
        val second = strongestTriple(rest, rules)
        val third = strongestTriple(rest - second.toSet(), rules)
        val quad = rest - second.toSet() - third.toSet()
        return HazariArrangements.ordered(listOf(first, second, third), quad, rules) ?: greedy
    }

    // ---------------------------------------------------------------------------------------------
    // Search: every legal split, scored by expected points
    // ---------------------------------------------------------------------------------------------

    /**
     * For each round, how often a group of a given strength would win it, and what the round is
     * worth besides your own cards. Built from sampled opposing hands and past deals.
     */
    class RoundOdds(
        /** Per round: the strongest opposing group in each sample, sorted. */
        private val opposing: Array<IntArray>,
        /** Per round: the average points of the other three groups. */
        val othersPoints: DoubleArray,
        /** Per round: the winning groups of earlier deals, sorted. */
        private val pastWinners: Array<IntArray>,
        private val historyWeight: Double,
    ) {
        /** The chance a group of strength [code] wins [round] (a tie counts as half: it depends on the order of play). */
        fun winChance(round: Int, code: Int): Double {
            val sample = fraction(opposing[round], code)
            val past = pastWinners[round]
            if (past.isEmpty()) return sample
            val w = historyWeight * past.size / (past.size + 6.0)
            return (1 - w) * sample + w * fraction(past, code)
        }

        private fun fraction(sorted: IntArray, code: Int): Double {
            if (sorted.isEmpty()) return 0.5
            val below = lowerBound(sorted, code)
            val upTo = lowerBound(sorted, code + 1)
            return (below + 0.5 * (upTo - below)) / sorted.size
        }

        private fun lowerBound(a: IntArray, v: Int): Int {
            var lo = 0
            var hi = a.size
            while (lo < hi) {
                val mid = (lo + hi) ushr 1
                if (a[mid] < v) lo = mid + 1 else hi = mid
            }
            return lo
        }
    }

    /**
     * Deals the 39 cards [knowledge]'s player cannot see into three hands, [samples] times, and
     * records how strong the best opposing group is in each round when the others play their
     * strongest groups first. Only the player's own cards are used.
     */
    fun odds(knowledge: HazariKnowledge, random: Random, samples: Int, historyWeight: Double): RoundOdds {
        val unseen = HazariDeck.full() - knowledge.hand.toSet()
        val opposing = Array(4) { IntArray(samples) }
        val others = DoubleArray(4)
        repeat(samples) { n ->
            val shuffled = unseen.shuffled(random)
            val best = IntArray(4) { -1 }
            for (p in 0..2) {
                val groups = greedy(shuffled.subList(p * 13, p * 13 + 13), knowledge.rules).groups
                for (r in 0..3) {
                    best[r] = maxOf(best[r], HazariEvaluator.strength(groups[r], knowledge.rules).code)
                    others[r] += HazariDeck.points(groups[r])
                }
            }
            for (r in 0..3) opposing[r][n] = best[r]
        }
        for (r in 0..3) { opposing[r].sort(); others[r] /= samples }
        val past = Array(4) { r -> knowledge.pastDeals.mapNotNull { it.winningCodes.getOrNull(r) }.toIntArray().also { it.sort() } }
        return RoundOdds(opposing, others, past, historyWeight)
    }

    /** The legal split of [knowledge]'s hand with the most expected points. */
    fun search(knowledge: HazariKnowledge, random: Random, samples: Int, historyWeight: Double): HazariArrangement {
        val odds = odds(knowledge, random, samples, historyWeight)
        return bestSplit(knowledge.hand, odds, knowledge.rules)
    }

    /**
     * Tries every way to split 13 cards into three groups of three and one of four (200,200 ways)
     * and keeps the legal one worth most. The triples go strongest first; when [rules] allow any
     * order, each of their six orders is tried instead.
     */
    fun bestSplit(hand: List<Card>, odds: RoundOdds, rules: HazariRuleSet = HazariRuleSet.STANDARD): HazariArrangement {
        require(hand.size == 13) { "A Hazari hand has 13 cards" }
        val strength = IntArray(1 shl 13) { -1 }
        val points = IntArray(1 shl 13)
        val cardPoints = IntArray(13) { HazariDeck.points(hand[it]) }
        val triples = ArrayList<Int>(286)
        val quads = ArrayList<Int>(715)
        for (a in 0 until 13) for (b in a + 1 until 13) for (c in b + 1 until 13) {
            val m = (1 shl a) or (1 shl b) or (1 shl c)
            strength[m] = HazariEvaluator.strength(hand[a], hand[b], hand[c], rules).code
            points[m] = cardPoints[a] + cardPoints[b] + cardPoints[c]
            triples += m
        }
        for (a in 0 until 13) for (b in a + 1 until 13) for (c in b + 1 until 13) for (d in c + 1 until 13) {
            val m = (1 shl a) or (1 shl b) or (1 shl c) or (1 shl d)
            strength[m] = maxOf(
                strength[m xor (1 shl a)], strength[m xor (1 shl b)],
                strength[m xor (1 shl c)], strength[m xor (1 shl d)],
            )
            points[m] = cardPoints[a] + cardPoints[b] + cardPoints[c] + cardPoints[d]
            quads += m
        }
        // A triple's value in each round is looked up once, not for every split.
        val value = Array(4) { DoubleArray(1 shl 13) }
        for (r in 0..2) for (m in triples) value[r][m] = odds.winChance(r, strength[m]) * (points[m] + odds.othersPoints[r])
        for (m in quads) value[3][m] = odds.winChance(3, strength[m]) * (points[m] + odds.othersPoints[3])

        val full = (1 shl 13) - 1
        val rest = IntArray(9)
        var bestScore = Double.NEGATIVE_INFINITY
        var bestTie = -1
        var best = IntArray(4)
        for (q in quads) {
            val sq = strength[q]
            var n = 0
            for (i in 0 until 13) if ((full xor q) and (1 shl i) != 0) rest[n++] = i
            val a = 1 shl rest[0]
            for (j in 1 until 9) for (k in j + 1 until 9) {
                val t1 = a or (1 shl rest[j]) or (1 shl rest[k])
                val remaining = (full xor q) xor t1
                val low = Integer.lowestOneBit(remaining)
                val others = remaining xor low
                // Choose two of the five cards left after the lowest one.
                var x = others
                while (x != 0) {
                    val bx = Integer.lowestOneBit(x)
                    x = x xor bx
                    var y = x
                    while (y != 0) {
                        val by = Integer.lowestOneBit(y)
                        y = y xor by
                        val t2 = low or bx or by
                        val t3 = remaining xor t2
                        if (rules.freeOrder) {
                            // Any order: put each triple in the round where it does best.
                            for (o in ORDERS) {
                                val g = intArrayOf(t1, t2, t3)
                                val score = value[0][g[o[0]]] + value[1][g[o[1]]] + value[2][g[o[2]]] + value[3][q]
                                val first = strength[g[o[0]]]
                                if (score > bestScore + 1e-9 || (score > bestScore - 1e-9 && first > bestTie)) {
                                    bestScore = score
                                    bestTie = first
                                    best = intArrayOf(g[o[0]], g[o[1]], g[o[2]], q)
                                }
                            }
                            continue
                        }
                        // Order the triples strongest first.
                        var g1 = t1; var g2 = t2; var g3 = t3
                        if (strength[g1] < strength[g2]) { val t = g1; g1 = g2; g2 = t }
                        if (strength[g2] < strength[g3]) { val t = g2; g2 = g3; g3 = t }
                        if (strength[g1] < strength[g2]) { val t = g1; g1 = g2; g2 = t }
                        if (sq > strength[g3]) continue
                        val score = value[0][g1] + value[1][g2] + value[2][g3] + value[3][q]
                        // Equal scores: prefer the stronger first group (it is the most points).
                        if (score > bestScore + 1e-9 || (score > bestScore - 1e-9 && strength[g1] > bestTie)) {
                            bestScore = score
                            bestTie = strength[g1]
                            best = intArrayOf(g1, g2, g3, q)
                        }
                    }
                }
            }
        }
        if (bestScore == Double.NEGATIVE_INFINITY) return greedy(hand, rules)
        return HazariArrangement(best.map { m -> (0 until 13).filter { m and (1 shl it) != 0 }.map { hand[it] } })
    }

    /** The six orders of three triples. */
    private val ORDERS = listOf(intArrayOf(0, 1, 2), intArrayOf(0, 2, 1), intArrayOf(1, 0, 2), intArrayOf(1, 2, 0), intArrayOf(2, 0, 1), intArrayOf(2, 1, 0))
}
