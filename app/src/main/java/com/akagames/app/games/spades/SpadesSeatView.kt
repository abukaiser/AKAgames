package com.akagames.app.games.spades

/**
 * The table as one seat sees it. In a game with friends, the host keeps the real table (seats 0–3)
 * and each phone gets it turned so that its own player sits at the bottom (seat 0), the partner at
 * the top (2) and the opponents left and right (1 and 3). The Spades table screen then works the
 * same for everyone. The other players' cards are left out, so a phone only ever knows its own hand.
 */
object SpadesSeatView {
    /** The table's seat that shows at view position [position] for the player in [seat]. */
    fun real(position: Int, seat: Int) = Math.floorMod(position + seat, 4)

    /** Where the table's [realSeat] shows for the player in [seat]; -1 stays -1. */
    fun position(realSeat: Int, seat: Int) = if (realSeat < 0) realSeat else Math.floorMod(realSeat - seat, 4)

    private fun <T> seats(list: List<T>, seat: Int): List<T> = List(4) { list[real(it, seat)] }

    /** Team lists (scores, bags, a hand's result) put "us" first: seats 1 and 3 are team 1. */
    private fun <T> teams(list: List<T>, seat: Int): List<T> = if (SpadesRules.team(seat) == 0) list else listOf(list[1], list[0])

    /** [state] as the player in [seat] sees it, without the other hands. */
    fun forSeat(state: SpadesState, seat: Int): SpadesState = state.copy(
        hands = List(4) { if (it == 0) state.hands[seat] else emptyList() },
        dealer = position(state.dealer, seat),
        turn = position(state.turn, seat),
        bids = seats(state.bids, seat),
        tricksWon = seats(state.tricksWon, seat),
        trick = state.trick.map { (s, c) -> position(s, seat) to c },
        scores = teams(state.scores, seat),
        bags = teams(state.bags, seat),
        lastHand = state.lastHand?.let { h ->
            HandResult(teams(h.bids, seat), teams(h.tricks, seat), teams(h.points, seat), teams(h.bagPenalty, seat))
        },
        trickWinner = state.trickWinner?.let { position(it, seat) },
    )

    /** The players around the table, starting with the one in [seat]. */
    fun <T> players(players: List<T>, seat: Int): List<T> = seats(players, seat)
}
