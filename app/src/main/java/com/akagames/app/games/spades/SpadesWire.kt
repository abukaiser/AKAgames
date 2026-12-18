package com.akagames.app.games.spades

import java.net.URLDecoder
import java.net.URLEncoder

/**
 * Who sits in a seat at a table with friends: nobody yet, a computer player from the cast, or a
 * person. [connected] is false while a person's phone has dropped out (a computer plays for them).
 */
sealed interface Seat {
    data object Empty : Seat
    data class Cpu(val id: String) : Seat
    data class Friend(val name: String, val connected: Boolean = true, val avatar: String = "") : Seat
}

/**
 * The messages between the phones at a table, one per line of text. The host sends the lobby and
 * each phone's own view of the table (see [SpadesSeatView]); the others send their bids and cards.
 */
sealed interface SpadesMsg {
    // From a joining phone to the host.
    /** The first message: the app's [version], the player's [name] and a [clientId] kept by the phone, so it can rejoin. */
    data class Hello(val version: Int, val name: String, val clientId: String, val avatar: String = "") : SpadesMsg
    data class Bid(val value: Int) : SpadesMsg
    data class Play(val card: Card) : SpadesMsg
    data object Leave : SpadesMsg

    // From the host.
    /** The host turned the phone away; [reason] is shown to the player. */
    data class Rejected(val reason: String) : SpadesMsg
    /** The seats 0–3 as the host has them (0 is the host), and [yourSeat] if this phone is seated. */
    data class Lobby(val seats: List<Seat>, val yourSeat: Int?, val waiting: List<String>, val target: Int) : SpadesMsg
    /**
     * The game as this phone sees it: [game] and [players] are already turned to the phone's seat.
     * [deal] counts the deals, so the table animates each one.
     */
    data class Table(val game: SpadesState, val players: List<Seat>, val deal: Int, val hostName: String) : SpadesMsg
    /** The host closed the table. */
    data class Closed(val reason: String) : SpadesMsg

    // Both ways.
    /** Sent every few seconds, so a phone that has gone quiet is noticed. */
    data object Ping : SpadesMsg
}

object SpadesWire {
    /** Raised when the message format changes; phones must match. Separate from the app version, so updates that don't touch it still play together. */
    const val PROTOCOL = 2

    /** The longest line accepted, so a stray connection can't fill the memory. */
    const val MAX_LINE = 80_000

    private fun enc(s: String) = URLEncoder.encode(s, "UTF-8")
    private fun dec(s: String) = URLDecoder.decode(s, "UTF-8")

    private fun card(c: Card) = "${c.suit.name[0]}${c.rank}"
    private fun card(text: String?): Card? {
        val suit = Suit.entries.firstOrNull { it.name[0] == text?.firstOrNull() } ?: return null
        val rank = text!!.drop(1).toIntOrNull()?.takeIf { it in 2..14 } ?: return null
        return Card(suit, rank)
    }

    private fun seat(s: Seat) = when (s) {
        Seat.Empty -> "e"
        is Seat.Cpu -> "c" + s.id
        // The name is encoded, so it never holds a "~"; the avatar follows it after one.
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

    fun encode(msg: SpadesMsg): String = when (msg) {
        is SpadesMsg.Hello -> line("HELLO", mapOf("v" to msg.version.toString(), "name" to msg.name, "id" to msg.clientId, "av" to msg.avatar))
        is SpadesMsg.Bid -> line("BID", mapOf("bid" to msg.value.toString()))
        is SpadesMsg.Play -> line("PLAY", mapOf("card" to card(msg.card)))
        SpadesMsg.Leave -> line("LEAVE")
        is SpadesMsg.Rejected -> line("REJECTED", mapOf("why" to msg.reason))
        is SpadesMsg.Lobby -> line(
            "LOBBY",
            buildMap {
                put("seats", seats(msg.seats))
                msg.yourSeat?.let { put("you", it.toString()) }
                put("waiting", msg.waiting.joinToString(",") { enc(it) })
                put("target", msg.target.toString())
            },
        )
        is SpadesMsg.Table -> line(
            "TABLE",
            // The game in the saved-game format, without the computer players' picks.
            SpadesSave.write(msg.game, PLACEHOLDERS) - listOf("west", "north", "east") +
                mapOf("seats" to seats(msg.players), "deal" to msg.deal.toString(), "host" to msg.hostName),
        )
        is SpadesMsg.Closed -> line("CLOSED", mapOf("why" to msg.reason))
        SpadesMsg.Ping -> line("PING")
    }

    /** The message on [line], or null if it is not one (or is from a newer or broken app). */
    fun decode(line: String): SpadesMsg? = runCatching {
        if (line.length > MAX_LINE) return null
        val parts = line.split('\t')
        val f = parts.drop(1).associate { p -> p.substringBefore('=') to dec(p.substringAfter('=', "")) }
        when (parts[0]) {
            "HELLO" -> SpadesMsg.Hello(f["v"]?.toIntOrNull() ?: return null, f["name"] ?: return null, f["id"] ?: return null, SpadesAvatar.clean(f["av"]))
            "BID" -> SpadesMsg.Bid(f["bid"]?.toIntOrNull() ?: return null)
            "PLAY" -> SpadesMsg.Play(card(f["card"]) ?: return null)
            "LEAVE" -> SpadesMsg.Leave
            "REJECTED" -> SpadesMsg.Rejected(f["why"].orEmpty())
            "LOBBY" -> SpadesMsg.Lobby(
                seats = seats(f["seats"]) ?: return null,
                yourSeat = f["you"]?.toIntOrNull()?.takeIf { it in 0..3 },
                waiting = f["waiting"]?.takeIf { it.isNotEmpty() }?.split(',')?.map { dec(it) } ?: emptyList(),
                target = f["target"]?.toIntOrNull() ?: SpadesRules.DEFAULT_TARGET,
            )
            "TABLE" -> SpadesMsg.Table(
                game = SpadesSave.read(f, "You")?.first ?: return null,
                players = seats(f["seats"]) ?: return null,
                deal = f["deal"]?.toIntOrNull() ?: 0,
                hostName = f["host"].orEmpty(),
            )
            "CLOSED" -> SpadesMsg.Closed(f["why"].orEmpty())
            "PING" -> SpadesMsg.Ping
            else -> null
        }
    }.getOrNull()

    private val PLACEHOLDERS = SpadesPlayers.table("You", null, null, null)

    /** The players for the table screen: friends as plain silhouettes with their names, computer players from the cast. */
    fun players(seats: List<Seat>): List<Player> = seats.mapIndexed { i, s ->
        when (s) {
            is Seat.Cpu -> SpadesPlayers.byId(s.id) ?: SpadesPlayers.cast[i]
            is Seat.Friend -> Player(s.name, null, 0, "friend$i", s.avatar)
            Seat.Empty -> Player("Empty", null, 0, "empty$i")
        }
    }
}
