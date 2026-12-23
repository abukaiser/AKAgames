package com.akagames.app.games.hazari

import com.akagames.app.data.SavedGame
import com.akagames.app.games.spades.Card

/**
 * A Hazari match as text values and back, for the saved game and for the phones at a table with
 * friends. Everything in [HazariState] is written. A full save is checked on reading: all 52 cards
 * exactly once (in hands or played), what was collected matches the rounds played, and the scores
 * match the finished deals, so a restored game can never repeat a card or count points twice.
 */
object HazariSave {
    private val codes = HazariDeck::codes
    private fun list(text: String?) = HazariDeck.parseList(text)

    private fun groups(a: HazariArrangement?) = a?.groups?.joinToString("|") { codes(it) } ?: ""
    private fun groups(text: String?): HazariArrangement? {
        if (text.isNullOrEmpty()) return null
        val parts = text.split('|')
        if (parts.size != 4) return null
        return HazariArrangement(parts.map { list(it) ?: return null })
    }

    private fun plays(list: List<HazariPlay>) = list.joinToString(";") { "${it.seat}:${codes(it.cards)}" }
    private fun plays(text: String?): List<HazariPlay>? {
        if (text == null) return null
        if (text.isEmpty()) return emptyList()
        return text.split(';').map { p ->
            val seat = p.substringBefore(':').toIntOrNull()?.takeIf { it in 0..3 } ?: return null
            HazariPlay(seat, list(p.substringAfter(':'))?.takeIf { it.size in 3..4 } ?: return null)
        }
    }

    private fun round(r: HazariRoundRecord) = "${r.round}>${r.winner}>${plays(r.plays)}"
    private fun round(text: String): HazariRoundRecord? {
        val parts = text.split('>', limit = 3)
        if (parts.size != 3) return null
        return HazariRoundRecord(
            round = parts[0].toIntOrNull()?.takeIf { it in 0..3 } ?: return null,
            winner = parts[1].toIntOrNull()?.takeIf { it in 0..3 } ?: return null,
            plays = plays(parts[2])?.takeIf { it.size == 4 } ?: return null,
        )
    }

    private fun deal(d: HazariDealResult) =
        "${d.deal}#${SavedGame.ints(d.points)}#${SavedGame.ints(d.roundWinners)}#${SavedGame.ints(d.roundPoints)}#${SavedGame.ints(d.winningCodes)}#${d.rounds.joinToString("|") { round(it) }}"

    private fun deal(text: String, rules: HazariRuleSet): HazariDealResult? {
        val p = text.split('#')
        // Deals saved before their groups were kept have five parts.
        if (p.size !in 5..6) return null
        return HazariDealResult(
            deal = p[0].toIntOrNull() ?: return null,
            points = SavedGame.ints(p[1])?.takeIf { it.size == 4 } ?: return null,
            roundWinners = SavedGame.ints(p[2])?.takeIf { it.size == 4 } ?: return null,
            roundPoints = SavedGame.ints(p[3])?.takeIf { it.size == 4 } ?: return null,
            winningCodes = SavedGame.ints(p[4])?.takeIf { it.size == 4 }?.map { HazariStrength.upgrade(it, rules) } ?: return null,
            rounds = p.getOrNull(5)?.takeIf { it.isNotEmpty() }?.split('|')?.map { round(it) ?: return null }.orEmpty(),
        )
    }

    fun write(s: HazariState): Map<String, String> = buildMap {
        put("target", s.target.toString())
        put("phase", s.phase.name)
        put("dealNo", s.dealNumber.toString())
        put("dealer", s.dealer.toString())
        for (seat in 0..3) {
            put("hand$seat", codes(s.hands[seat]))
            put("arr$seat", groups(s.arrangements[seat]))
            put("col$seat", codes(s.collected[seat]))
        }
        put("locked", s.locked.joinToString(",") { if (it) "1" else "0" })
        put("round", s.round.toString())
        put("leader", s.leader.toString())
        put("turn", s.turn.toString())
        put("table", plays(s.table))
        put("rw", (s.roundWinner ?: -1).toString())
        put("hist", s.history.joinToString("/") { round(it) })
        put("scores", SavedGame.ints(s.scores))
        put("deals", s.deals.joinToString("/") { deal(it) })
        put("secs", s.arrangeSeconds.toString())
        put("elapsed", s.elapsedMs.toString())
        put("rules", s.rules.encode())
        put("opener", s.opener.toString())
    }

    /**
     * The match in [v], or null if it is incomplete or inconsistent. [full] checks every card is
     * accounted for; a phone's view at a table with friends hides the others' cards, so it is read with false.
     */
    fun read(v: Map<String, String>, full: Boolean = true): HazariState? = runCatching {
        val hist = v["hist"]?.let { h ->
            if (h.isEmpty()) emptyList()
            else h.split('/').map { round(it) ?: return null }
        } ?: return null
        val rules = HazariRuleSet.decode(v["rules"])
        val deals = v["deals"]?.let { d -> if (d.isEmpty()) emptyList() else d.split('/').map { deal(it, rules) ?: return null } } ?: return null
        val state = HazariState(
            target = v["target"]?.toIntOrNull()?.takeIf { it > 0 } ?: return null,
            phase = HazariPhase.entries.firstOrNull { it.name == v["phase"] } ?: return null,
            dealNumber = v["dealNo"]?.toIntOrNull()?.takeIf { it >= 1 } ?: return null,
            dealer = v["dealer"]?.toIntOrNull()?.takeIf { it in 0..3 } ?: return null,
            hands = (0..3).map { list(v["hand$it"]) ?: return null },
            arrangements = (0..3).map { groups(v["arr$it"]) },
            locked = v["locked"]?.split(',')?.map { it == "1" }?.takeIf { it.size == 4 } ?: return null,
            round = v["round"]?.toIntOrNull()?.takeIf { it in 0..3 } ?: return null,
            leader = v["leader"]?.toIntOrNull()?.takeIf { it in -1..3 } ?: return null,
            turn = v["turn"]?.toIntOrNull()?.takeIf { it in -1..3 } ?: return null,
            table = plays(v["table"])?.takeIf { it.size <= 4 } ?: return null,
            roundWinner = v["rw"]?.toIntOrNull()?.takeIf { it in 0..3 },
            history = hist,
            collected = (0..3).map { list(v["col$it"]) ?: return null },
            scores = SavedGame.ints(v["scores"])?.takeIf { it.size == 4 } ?: return null,
            deals = deals,
            arrangeSeconds = v["secs"]?.toIntOrNull()?.coerceAtLeast(0) ?: 0,
            elapsedMs = v["elapsed"]?.toLongOrNull()?.coerceAtLeast(0) ?: 0,
            rules = rules,
            opener = v["opener"]?.toIntOrNull()?.takeIf { it in -1..3 } ?: -1,
        )
        if (full && !consistent(state)) return null
        state
    }.getOrNull()

    /** Every card exactly once, collections that match the rounds, and scores that match the deals. */
    fun consistent(s: HazariState): Boolean {
        val played: List<Card> = s.history.flatMap { it.cards } + s.table.flatMap { it.cards }
        val all = s.hands.flatten() + played
        if (all.size != HazariDeck.SIZE || all.toSet() != HazariDeck.full().toSet()) return false
        // Locked groups hold exactly the seat's cards (held now or already played).
        for (seat in 0..3) {
            val arr = s.arrangements[seat]
            if (s.locked[seat] != (arr != null)) return false
            if (arr != null) {
                val mine = s.hands[seat] + played.filter { c -> s.history.any { r -> r.plays.any { it.seat == seat && c in it.cards } } || s.table.any { it.seat == seat && c in it.cards } }
                if (!HazariArrangements.isValid(mine, arr, s.rules)) return false
            }
        }
        // Collected cards are exactly the finished rounds' cards, each with its winner.
        for (seat in 0..3) {
            val expected = s.history.filter { it.winner == seat }.flatMap { it.cards }.toSet()
            if (s.collected[seat].toSet() != expected || s.collected[seat].size != expected.size) return false
        }
        if (s.history.map { it.round } != s.history.indices.toList()) return false
        val finished = s.phase == HazariPhase.DealOver || s.phase == HazariPhase.MatchOver
        if (!finished && s.history.size != (if (s.phase == HazariPhase.Playing) s.round else 0)) return false
        // Scores are the sum of the finished deals, each worth 360.
        if (s.deals.any { it.points.sum() != HazariDeck.TOTAL_POINTS }) return false
        if ((0..3).any { seat -> s.deals.sumOf { it.points[seat] } != s.scores[seat] }) return false
        if (finished && s.deals.lastOrNull()?.deal != s.dealNumber) return false
        if (!finished && s.deals.any { it.deal >= s.dealNumber }) return false
        return true
    }

    /** Where the match stands, for the Resume button. */
    fun about(s: HazariState, names: List<String>): String {
        val leader = s.scores.indices.maxBy { s.scores[it] }
        return "${names[0]} ${s.scores[0]} · ${names[leader]} ${s.scores[leader]} · ${s.target}"
    }
}
