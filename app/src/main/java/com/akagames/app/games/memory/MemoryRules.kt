package com.akagames.app.games.memory

import kotlin.random.Random

data class MemoryCard(
    val id: Int,
    val symbol: Int,
    val faceUp: Boolean = false,
    val matched: Boolean = false,
)

data class MemoryState(
    val cards: List<MemoryCard>,
    /** Indices of face-up cards in the current, unresolved attempt (0, 1 or 2 entries). */
    val selection: List<Int> = emptyList(),
    val moves: Int = 0,
    /** True while a mismatched pair is shown; all card input is ignored. */
    val locked: Boolean = false,
) {
    val pairsFound: Int get() = cards.count { it.matched } / 2
    val totalPairs: Int get() = cards.size / 2
    val isComplete: Boolean get() = cards.isNotEmpty() && cards.all { it.matched }
    val hasStarted: Boolean get() = moves > 0 || selection.isNotEmpty()
}

enum class FlipOutcome { Ignored, FirstCard, Match, Mismatch }

data class FlipResult(val state: MemoryState, val outcome: FlipOutcome)

object MemoryRules {
    const val PAIRS = 8
    const val SYMBOL_COUNT = 8

    /** Eight pairs, shuffled. */
    fun newGame(random: Random = Random.Default, pairs: Int = PAIRS): MemoryState {
        val symbols = (0 until pairs).flatMap { listOf(it, it) }.shuffled(random)
        return MemoryState(cards = symbols.mapIndexed { i, s -> MemoryCard(id = i, symbol = s) })
    }

    /**
     * Turns over the card at [index]. Taps on face-up or matched cards, taps while locked, and
     * taps on a finished board are ignored. The second card of an attempt counts one move.
     */
    fun flip(state: MemoryState, index: Int): FlipResult {
        val card = state.cards.getOrNull(index)
        if (card == null || state.locked || state.isComplete || card.faceUp || card.matched || state.selection.size >= 2) {
            return FlipResult(state, FlipOutcome.Ignored)
        }
        val cards = state.cards.toMutableList()
        cards[index] = card.copy(faceUp = true)
        if (state.selection.isEmpty()) {
            return FlipResult(state.copy(cards = cards, selection = listOf(index)), FlipOutcome.FirstCard)
        }
        val first = state.selection.first()
        val moves = state.moves + 1
        return if (cards[first].symbol == card.symbol) {
            cards[first] = cards[first].copy(matched = true)
            cards[index] = cards[index].copy(matched = true)
            FlipResult(state.copy(cards = cards, selection = emptyList(), moves = moves), FlipOutcome.Match)
        } else {
            FlipResult(state.copy(cards = cards, selection = listOf(first, index), moves = moves, locked = true), FlipOutcome.Mismatch)
        }
    }

    /** Turns a shown mismatch back face down and unlocks input. */
    fun hideMismatch(state: MemoryState): MemoryState {
        if (!state.locked) return state
        val cards = state.cards.mapIndexed { i, c -> if (i in state.selection && !c.matched) c.copy(faceUp = false) else c }
        return state.copy(cards = cards, selection = emptyList(), locked = false)
    }
}
