package com.akagames.app.games.hazari

import com.akagames.app.games.spades.Card

/**
 * A player's 13 cards in the four groups played in rounds 1 to 4: three cards, three, three, then
 * four. Each group must be no stronger than the one before it.
 */
data class HazariArrangement(val groups: List<List<Card>>) {
    val cards: List<Card> get() = groups.flatten()
    fun strengths(rules: HazariRuleSet = HazariRuleSet.STANDARD): List<HazariStrength> = groups.map { HazariEvaluator.strength(it, rules) }
}

/** What is wrong with an arrangement, if anything. */
sealed interface ArrangementProblem {
    /** The groups are not 3, 3, 3 and 4 cards. */
    data object Sizes : ArrangementProblem
    /** The cards are not exactly the player's 13 (missing, extra or repeated cards). */
    data object Cards : ArrangementProblem
    /** Group [stronger] (0-based) beats group [weaker], which comes before it. */
    data class Order(val weaker: Int, val stronger: Int) : ArrangementProblem
}

object HazariArrangements {
    val SIZES = listOf(3, 3, 3, 4)

    /**
     * Everything wrong with [groups] as an arrangement of [hand]; empty when it can be confirmed.
     * Order problems are only reported between complete groups, and never when [rules] allow any order.
     */
    fun problems(hand: Collection<Card>, groups: List<List<Card>>, rules: HazariRuleSet = HazariRuleSet.STANDARD): List<ArrangementProblem> {
        val out = mutableListOf<ArrangementProblem>()
        if (groups.size != 4 || groups.indices.any { groups[it].size != SIZES[it] }) out += ArrangementProblem.Sizes
        val all = groups.flatten()
        if (all.size != all.toSet().size || all.toSet() != hand.toSet() || hand.size != HazariDeck.HAND) out += ArrangementProblem.Cards
        out += orderProblems(groups, rules)
        return out
    }

    /** Each pair of neighbouring complete groups where the later one is stronger. */
    fun orderProblems(groups: List<List<Card>>, rules: HazariRuleSet = HazariRuleSet.STANDARD): List<ArrangementProblem.Order> {
        if (rules.freeOrder) return emptyList()
        val strengths = groups.mapIndexed { i, g -> if (i < SIZES.size && g.size == SIZES[i]) HazariEvaluator.strength(g, rules) else null }
        val out = mutableListOf<ArrangementProblem.Order>()
        // Compare each complete group with the nearest complete group before it.
        var lastIndex = -1
        for (i in strengths.indices) {
            val s = strengths[i] ?: continue
            if (lastIndex >= 0 && s > strengths[lastIndex]!!) out += ArrangementProblem.Order(lastIndex, i)
            lastIndex = i
        }
        return out
    }

    fun isValid(hand: Collection<Card>, arrangement: HazariArrangement, rules: HazariRuleSet = HazariRuleSet.STANDARD) =
        problems(hand, arrangement.groups, rules).isEmpty()

    /**
     * Puts three triples and a quad in playing order: the triples strongest first, the quad last.
     * Returns null if the quad is stronger than the weakest triple (no legal order exists), unless
     * [rules] allow any order.
     */
    fun ordered(triples: List<List<Card>>, quad: List<Card>, rules: HazariRuleSet = HazariRuleSet.STANDARD): HazariArrangement? {
        val sorted = triples.sortedByDescending { HazariEvaluator.strength(it, rules) }
        if (!rules.freeOrder && HazariEvaluator.strength(quad, rules) > HazariEvaluator.strength(sorted[2], rules)) return null
        return HazariArrangement(sorted + listOf(quad))
    }
}
