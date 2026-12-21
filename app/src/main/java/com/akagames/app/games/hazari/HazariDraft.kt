package com.akagames.app.games.hazari

import com.akagames.app.games.spades.Card

/** How cards are sorted in the tray and inside each group. */
enum class HazariSort { Rank, Suit }

/**
 * Your cards while you arrange them: the four groups being built and the cards not yet placed
 * (the tray), the card picked up by a tap, and a hint to show. Plain data; [HazariDrafts] changes it.
 */
data class HazariDraft(
    val hand: List<Card> = emptyList(),
    val groups: List<List<Card>> = List(4) { emptyList() },
    val tray: List<Card> = emptyList(),
    val selected: Card? = null,
    val sort: HazariSort = HazariSort.Rank,
    /** Cards the hint suggests for [hintGroup]. */
    val hint: List<Card> = emptyList(),
    val hintGroup: Int = -1,
    /** The match's house rules, which decide how groups rank and whether their order matters. */
    val rules: HazariRuleSet = HazariRuleSet.STANDARD,
) {
    /** Where [card] is: 0–3 for a group, [TRAY] for the tray, -1 if it isn't yours. */
    fun zoneOf(card: Card): Int {
        groups.forEachIndexed { i, g -> if (card in g) return i }
        return if (card in tray) TRAY else -1
    }

    fun zone(z: Int): List<Card> = if (z == TRAY) tray else groups[z]

    fun capacity(z: Int) = if (z == TRAY) HazariDeck.HAND else HazariArrangements.SIZES[z]

    val complete: Boolean get() = tray.isEmpty() && groups.indices.all { groups[it].size == HazariArrangements.SIZES[it] }

    /** Problems with the groups as they stand (order problems only between full groups). */
    val problems: List<ArrangementProblem> get() =
        if (complete) HazariArrangements.problems(hand, groups, rules) else HazariArrangements.orderProblems(groups, rules)

    val valid: Boolean get() = complete && problems.isEmpty()

    val arrangement: HazariArrangement get() = HazariArrangement(groups)

    /** The strength of each full group, or null while it is still being filled. */
    val strengths: List<HazariStrength?> get() =
        groups.mapIndexed { i, g -> if (g.size == HazariArrangements.SIZES[i]) HazariEvaluator.strength(g, rules) else null }

    companion object {
        const val TRAY = 4
    }
}

/** The moves you can make while arranging; each returns the new draft (or the same one if nothing changed). */
object HazariDrafts {
    private fun comparator(sort: HazariSort) = if (sort == HazariSort.Rank) HazariDeck.byRank else HazariDeck.bySuit

    private fun sorted(d: HazariDraft): HazariDraft {
        val cmp = comparator(d.sort)
        return d.copy(groups = d.groups.map { it.sortedWith(cmp) }, tray = d.tray.sortedWith(cmp))
    }

    /** A new hand: all cards in the tray, or already placed in [suggested] groups. */
    fun start(hand: List<Card>, sort: HazariSort, suggested: HazariArrangement? = null, rules: HazariRuleSet = HazariRuleSet.STANDARD): HazariDraft {
        val base = HazariDraft(hand = hand, sort = sort, rules = rules)
        return sorted(if (suggested != null) base.copy(groups = suggested.groups, tray = emptyList()) else base.copy(tray = hand))
    }

    fun withSort(d: HazariDraft, sort: HazariSort) = sorted(d.copy(sort = sort))

    /**
     * A tap on [card]: picks it up; a tap on the picked-up card puts it down; a tap on a card in
     * another place swaps the two (or, from a group to the tray, moves the picked-up card there).
     */
    fun tapCard(d: HazariDraft, card: Card): HazariDraft {
        val sel = d.selected
        if (d.zoneOf(card) < 0) return d
        if (sel == null) return d.copy(selected = card)
        if (sel == card) return d.copy(selected = null)
        val from = d.zoneOf(sel)
        val to = d.zoneOf(card)
        if (from == to) return d.copy(selected = card)
        if (to == HazariDraft.TRAY) return move(d, sel, HazariDraft.TRAY)
        return swap(d, sel, card)
    }

    /** A tap on an empty part of a group (or the tray): moves the picked-up card there. */
    fun tapZone(d: HazariDraft, zone: Int): HazariDraft {
        val sel = d.selected ?: return d
        return move(d, sel, zone)
    }

    /**
     * Moves [card] to [zone]. When the group is full, its last card (or [onto], if given) changes
     * places with [card].
     */
    fun move(d: HazariDraft, card: Card, zone: Int, onto: Card? = null): HazariDraft {
        val from = d.zoneOf(card)
        if (from < 0 || zone !in 0..HazariDraft.TRAY) return d.copy(selected = null)
        if (from == zone) return d.copy(selected = null)
        val target = d.zone(zone)
        if (target.size >= d.capacity(zone)) {
            val other = onto?.takeIf { it in target } ?: target.last()
            return swap(d, card, other)
        }
        val zones = (0..HazariDraft.TRAY).map { d.zone(it).toMutableList() }
        zones[from].remove(card)
        zones[zone].add(card)
        return sorted(d.copy(groups = zones.take(4), tray = zones[4], selected = null, hint = emptyList(), hintGroup = -1))
    }

    fun swap(d: HazariDraft, a: Card, b: Card): HazariDraft {
        val za = d.zoneOf(a)
        val zb = d.zoneOf(b)
        if (za < 0 || zb < 0 || za == zb) return d.copy(selected = null)
        val zones = (0..HazariDraft.TRAY).map { d.zone(it).toMutableList() }
        zones[za][zones[za].indexOf(a)] = b
        zones[zb][zones[zb].indexOf(b)] = a
        return sorted(d.copy(groups = zones.take(4), tray = zones[4], selected = null, hint = emptyList(), hintGroup = -1))
    }

    /** Places every card as in [arrangement] (Auto-arrange). */
    fun apply(d: HazariDraft, arrangement: HazariArrangement): HazariDraft =
        sorted(d.copy(groups = arrangement.groups, tray = emptyList(), selected = null, hint = emptyList(), hintGroup = -1))

    /** Everything back to the tray. */
    fun clear(d: HazariDraft) = sorted(d.copy(groups = List(4) { emptyList() }, tray = d.hand, selected = null, hint = emptyList(), hintGroup = -1))

    /**
     * A hint from [suggested]: the first group that differs from the suggestion, and the cards to put
     * there. With nothing to change, no hint (the draft already matches).
     */
    fun hint(d: HazariDraft, suggested: HazariArrangement): HazariDraft {
        val i = suggested.groups.indices.firstOrNull { d.groups[it].toSet() != suggested.groups[it].toSet() }
            ?: return d.copy(hint = emptyList(), hintGroup = -1)
        return d.copy(hint = suggested.groups[i], hintGroup = i, selected = null)
    }
}
