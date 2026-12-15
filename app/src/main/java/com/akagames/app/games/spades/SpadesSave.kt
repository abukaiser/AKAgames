package com.akagames.app.games.spades

import com.akagames.app.data.SavedGame

/**
 * A Spades game in progress as [SavedGame] values, and back: the table, the cards in every hand,
 * the bids, the trick on the table, the scores and the house rules, and who was sitting where.
 */
object SpadesSave {
    private fun card(c: Card) = "${c.suit.name[0]}${c.rank}"

    private fun card(text: String): Card? {
        val suit = Suit.entries.firstOrNull { it.name[0] == text.firstOrNull() } ?: return null
        val rank = text.drop(1).toIntOrNull()?.takeIf { it in 2..14 } ?: return null
        return Card(suit, rank)
    }

    private fun cards(list: Collection<Card>) = list.joinToString(",") { card(it) }

    private fun cards(text: String?): List<Card>? =
        text?.let { t -> if (t.isEmpty()) emptyList() else t.split(',').map { card(it) ?: return null } }

    private fun flags(list: List<Boolean>) = list.joinToString(",") { if (it) "1" else "0" }

    fun write(s: SpadesState, players: List<Player>): Map<String, String> = buildMap {
        put("target", s.target.toString())
        put("phase", s.phase.name)
        for (seat in 0..3) put("hand$seat", cards(s.hands[seat]))
        put("dealer", s.dealer.toString())
        put("turn", s.turn.toString())
        put("bids", SavedGame.ints(s.bids.map { it ?: -1 }))
        put("tricks", SavedGame.ints(s.tricksWon))
        put("trick", s.trick.joinToString(",") { (seat, c) -> "$seat:${card(c)}" })
        put("broken", if (s.spadesBroken) "1" else "0")
        put("played", cards(s.played))
        put("scores", SavedGame.ints(s.scores))
        put("bags", SavedGame.ints(s.bags))
        put("handNumber", s.handNumber.toString())
        s.lastHand?.let { h ->
            put("lastBids", SavedGame.ints(h.bids))
            put("lastTricks", SavedGame.ints(h.tricks))
            put("lastPoints", SavedGame.ints(h.points))
            put("lastPenalty", flags(h.bagPenalty))
        }
        s.trickWinner?.let { put("trickWinner", it.toString()) }
        put("rules", flags(listOf(s.house.bagPenalty, s.house.overtricks, s.house.breakSpades)))
        put("nilBonus", s.house.nilBonus.toString())
        put("west", players[1].id)
        put("north", players[2].id)
        put("east", players[3].id)
    }

    /** The game and its players (you named [yourName]), or null if [v] is not a whole Spades game. */
    fun read(v: Map<String, String>, yourName: String): Pair<SpadesState, List<Player>>? {
        val hands = (0..3).map { cards(v["hand$it"]) ?: return null }
        val bids = SavedGame.ints(v["bids"])?.takeIf { it.size == 4 }?.map { b -> b.takeIf { it >= 0 } } ?: return null
        val trick = v["trick"]?.let { t ->
            if (t.isEmpty()) emptyList()
            else t.split(',').map { entry ->
                val seat = entry.substringBefore(':').toIntOrNull()?.takeIf { it in 0..3 } ?: return null
                seat to (card(entry.substringAfter(':')) ?: return null)
            }
        } ?: return null
        val rules = v["rules"]?.split(',')?.map { it == "1" }?.takeIf { it.size == 3 } ?: return null
        val lastHand = v["lastBids"]?.let {
            HandResult(
                bids = SavedGame.ints(it) ?: return null,
                tricks = SavedGame.ints(v["lastTricks"]) ?: return null,
                points = SavedGame.ints(v["lastPoints"]) ?: return null,
                bagPenalty = v["lastPenalty"]?.split(',')?.map { f -> f == "1" } ?: return null,
            )
        }
        val state = SpadesState(
            target = v["target"]?.toIntOrNull() ?: return null,
            phase = SpadesPhase.entries.firstOrNull { it.name == v["phase"] } ?: return null,
            hands = hands,
            dealer = v["dealer"]?.toIntOrNull()?.takeIf { it in 0..3 } ?: return null,
            // -1 while a finished trick waits to be collected and after the last trick of a hand.
            turn = v["turn"]?.toIntOrNull()?.takeIf { it in -1..3 } ?: return null,
            bids = bids,
            tricksWon = SavedGame.ints(v["tricks"])?.takeIf { it.size == 4 } ?: return null,
            trick = trick,
            spadesBroken = v["broken"] == "1",
            played = cards(v["played"])?.toSet() ?: return null,
            scores = SavedGame.ints(v["scores"])?.takeIf { it.size == 2 } ?: return null,
            bags = SavedGame.ints(v["bags"])?.takeIf { it.size == 2 } ?: return null,
            handNumber = v["handNumber"]?.toIntOrNull() ?: return null,
            lastHand = lastHand,
            trickWinner = v["trickWinner"]?.toIntOrNull(),
            house = SpadesHouseRules(
                bagPenalty = rules[0],
                overtricks = rules[1],
                nilBonus = v["nilBonus"]?.toIntOrNull() ?: return null,
                breakSpades = rules[2],
            ),
        )
        // No card is in two hands.
        if (hands.flatten().toSet().size != hands.sumOf { it.size }) return null
        val players = SpadesPlayers.table(yourName, v["north"], v["west"], v["east"])
        return state to players
    }

    /** Where the game stands, in a few words, for the question when you come back. */
    fun about(s: SpadesState, players: List<Player>): String {
        val us = s.scores[0]
        val them = s.scores[1]
        return "hand ${s.handNumber}, you and ${players[2].name} $us, ${players[1].name} and ${players[3].name} $them"
    }
}
