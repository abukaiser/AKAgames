package com.akagames.app.games.hazari

import com.akagames.app.games.spades.Player
import com.akagames.app.games.spades.Seat
import com.akagames.app.games.spades.SpadesAvatar
import com.akagames.app.games.spades.SpadesPlayers
import java.net.URLDecoder
import java.net.URLEncoder

/**
 * The table as one seat sees it. At a table with friends the host keeps the true game and each
 * phone gets it turned so that its own player is seat 0 (at the bottom), with the others in the
 * same counter-clockwise order. Every other player's unplayed cards and arrangement are left out,
 * so a phone only ever knows its own hand plus what has been played face up.
 */
object HazariView {
    /** The table's seat shown at view position [position] for the player in [seat]. */
    fun real(position: Int, seat: Int) = Math.floorMod(position + seat, 4)

    /** Where the table's [realSeat] shows for the player in [seat]; -1 stays -1. */
    fun position(realSeat: Int, seat: Int) = if (realSeat < 0) realSeat else Math.floorMod(realSeat - seat, 4)

    fun <T> seats(list: List<T>, seat: Int): List<T> = List(4) { list[real(it, seat)] }

    private fun plays(list: List<HazariPlay>, seat: Int) = list.map { it.copy(seat = position(it.seat, seat)) }

    private fun rounds(list: List<HazariRoundRecord>, seat: Int) =
        list.map { it.copy(plays = plays(it.plays, seat), winner = position(it.winner, seat)) }

    fun forSeat(s: HazariState, seat: Int): HazariState = s.copy(
        dealer = position(s.dealer, seat),
        hands = List(4) { if (it == 0) s.hands[seat] else emptyList() },
        arrangements = List(4) { if (it == 0) s.arrangements[seat] else null },
        locked = seats(s.locked, seat),
        leader = position(s.leader, seat),
        turn = position(s.turn, seat),
        opener = position(s.opener, seat),
        table = plays(s.table, seat),
        roundWinner = s.roundWinner?.let { position(it, seat) },
        history = rounds(s.history, seat),
        collected = seats(s.collected, seat),
        scores = seats(s.scores, seat),
        deals = s.deals.map { d -> d.copy(points = seats(d.points, seat), roundWinners = d.roundWinners.map { position(it, seat) }, rounds = rounds(d.rounds, seat)) },
    )
}

/**
 * The messages between the phones at a Hazari table, one per line of text. The host sends the
 * lobby and each phone's own view of the table; the others send UP (their arrangement) and PLAY.
 */
sealed interface HazariMsg {
    // From a joining phone to the host.
    data class Hello(val version: Int, val name: String, val clientId: String, val avatar: String = "") : HazariMsg
    data class Lock(val arrangement: HazariArrangement) : HazariMsg
    data object Play : HazariMsg
    data object Leave : HazariMsg

    // From the host.
    /** The host turned the phone away for [reason]. */
    data class Rejected(val reason: Reason) : HazariMsg
    /** The seats as the host has them (0 is the host), and this phone's seat if it has one. */
    data class Lobby(
        val seats: List<Seat>,
        val yourSeat: Int?,
        val target: Int,
        val hostName: String,
        val rules: HazariRuleSet = HazariRuleSet.STANDARD,
    ) : HazariMsg
    /** The game as this phone sees it: [game] and [seats] are already turned to the phone's seat. */
    data class Table(val game: HazariState, val seats: List<Seat>, val hostName: String) : HazariMsg
    data object Closed : HazariMsg

    // Both ways.
    data object Ping : HazariMsg

    enum class Reason { Version, Full, Started, Bad }
}

object HazariWire {
    /** Raised when the message format changes; phones must match. */
    const val PROTOCOL = 3
    const val MAX_LINE = 80_000

    private fun enc(s: String) = URLEncoder.encode(s, "UTF-8")
    private fun dec(s: String) = URLDecoder.decode(s, "UTF-8")

    private fun seat(s: Seat) = when (s) {
        Seat.Empty -> "e"
        is Seat.Cpu -> "c" + s.id
        is Seat.Friend -> (if (s.connected) "h" else "a") + enc(s.name) + (if (s.avatar.isNotEmpty()) "~" + s.avatar else "")
    }

    private fun friend(text: String, connected: Boolean) =
        Seat.Friend(dec(text.substringBefore('~')), connected, SpadesAvatar.clean(text.substringAfter('~', "")))

    private fun seat(text: String): Seat? = when (text.firstOrNull()) {
        'e' -> Seat.Empty
        'c' -> SpadesPlayers.byId(text.drop(1))?.let { Seat.Cpu(it.id) }
        'h' -> friend(text.drop(1), true)
        'a' -> friend(text.drop(1), false)
        else -> null
    }

    private fun seats(list: List<Seat>) = list.joinToString(",") { seat(it) }
    private fun seats(text: String?): List<Seat>? = text?.split(',')?.map { seat(it) ?: return null }?.takeIf { it.size == 4 }

    private fun line(type: String, fields: Map<String, String> = emptyMap()) =
        (listOf(type) + fields.map { (k, v) -> "$k=${enc(v)}" }).joinToString("\t")

    private fun groups(a: HazariArrangement) = a.groups.joinToString("|") { HazariDeck.codes(it) }
    private fun groups(text: String?): HazariArrangement? {
        val parts = text?.split('|')?.takeIf { it.size == 4 } ?: return null
        return HazariArrangement(parts.map { HazariDeck.parseList(it) ?: return null })
    }

    fun encode(msg: HazariMsg): String = when (msg) {
        is HazariMsg.Hello -> line("HELLO", mapOf("v" to msg.version.toString(), "name" to msg.name, "id" to msg.clientId, "av" to msg.avatar))
        is HazariMsg.Lock -> line("LOCK", mapOf("groups" to groups(msg.arrangement)))
        HazariMsg.Play -> line("PLAY")
        HazariMsg.Leave -> line("LEAVE")
        is HazariMsg.Rejected -> line("REJECTED", mapOf("why" to msg.reason.name))
        is HazariMsg.Lobby -> line(
            "LOBBY",
            buildMap {
                put("seats", seats(msg.seats))
                msg.yourSeat?.let { put("you", it.toString()) }
                put("target", msg.target.toString())
                put("host", msg.hostName)
                put("rules", msg.rules.encode())
            },
        )
        is HazariMsg.Table -> line("TABLE", HazariSave.write(msg.game) + mapOf("seats" to seats(msg.seats), "host" to msg.hostName))
        HazariMsg.Closed -> line("CLOSED")
        HazariMsg.Ping -> line("PING")
    }

    /** The message on [line], or null if it is not one (or is from a newer or broken app). */
    fun decode(line: String): HazariMsg? = runCatching {
        if (line.length > MAX_LINE) return null
        val parts = line.split('\t')
        val f = parts.drop(1).associate { p -> p.substringBefore('=') to dec(p.substringAfter('=', "")) }
        when (parts[0]) {
            "HELLO" -> HazariMsg.Hello(f["v"]?.toIntOrNull() ?: return null, f["name"] ?: return null, f["id"] ?: return null, SpadesAvatar.clean(f["av"]))
            "LOCK" -> HazariMsg.Lock(groups(f["groups"]) ?: return null)
            "PLAY" -> HazariMsg.Play
            "LEAVE" -> HazariMsg.Leave
            "REJECTED" -> HazariMsg.Rejected(HazariMsg.Reason.entries.firstOrNull { it.name == f["why"] } ?: HazariMsg.Reason.Bad)
            "LOBBY" -> HazariMsg.Lobby(
                seats = seats(f["seats"]) ?: return null,
                yourSeat = f["you"]?.toIntOrNull()?.takeIf { it in 0..3 },
                target = f["target"]?.toIntOrNull() ?: HazariRules.DEFAULT_TARGET,
                hostName = f["host"].orEmpty(),
                rules = HazariRuleSet.decode(f["rules"]),
            )
            "TABLE" -> HazariMsg.Table(
                game = HazariSave.read(f, full = false) ?: return null,
                seats = seats(f["seats"]) ?: return null,
                hostName = f["host"].orEmpty(),
            )
            "CLOSED" -> HazariMsg.Closed
            "PING" -> HazariMsg.Ping
            else -> null
        }
    }.getOrNull()

    /** The players for the table screen: friends with their names and pictures, computer players from the cast. */
    fun seatsForTable(seats: List<Seat>): List<HazariSeat> = seats.mapIndexed { i, s ->
        when (s) {
            is Seat.Cpu -> HazariSeat(SpadesPlayers.byId(s.id) ?: SpadesPlayers.cast[i], computer = true)
            is Seat.Friend -> HazariSeat(Player(s.name, null, 0, "friend$i", s.avatar), computer = false, connected = s.connected)
            Seat.Empty -> HazariSeat(SpadesPlayers.cast[i], computer = true)
        }
    }
}
