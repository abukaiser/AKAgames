package com.akagames.app.games.ludo

import com.akagames.app.games.lan.LanCodec
import com.akagames.app.games.lan.LanRooms
import com.akagames.app.games.spades.Player
import com.akagames.app.games.spades.Seat
import com.akagames.app.games.spades.SpadesAvatar
import com.akagames.app.games.spades.SpadesPlayers
import java.net.URLDecoder
import java.net.URLEncoder

/**
 * The messages between phones at a Ludo table. The host rolls every die and allows every move; a
 * phone asks, and all of them then show the same [Roll] and [Move].
 */
sealed interface LudoMsg {
    // From a joining phone to the host.
    data class Hello(val version: Int, val name: String, val clientId: String, val avatar: String = "") : LudoMsg
    data object Leave : LudoMsg

    /** To roll ([token] null), or to move a token. */
    data class Ask(val step: Int, val token: Int?) : LudoMsg

    // Both ways.
    /** The host takes a phone's own seat as read. */
    data class Emote(val seat: Int, val index: Int) : LudoMsg
    data object Ping : LudoMsg

    // From the host.
    data class Rejected(val reason: Reason) : LudoMsg

    /** The room before the game. The host's seat is 0. */
    data class Lobby(val seats: List<Seat>, val yourSeat: Int, val rules: LudoRules, val hostName: String) : LudoMsg

    /** Where the game stands, for a phone that has just come to it. */
    data class Table(val state: LudoState, val seats: List<Seat>, val yourSeat: Int, val hostName: String) : LudoMsg

    /** Someone came, went or lost their connection during the game. */
    data class Seats(val seats: List<Seat>) : LudoMsg
    data class Roll(val step: Int, val value: Int) : LudoMsg
    data class Move(val step: Int, val token: Int) : LudoMsg
    data object Closed : LudoMsg

    enum class Reason { Version, Full, Started, Bad }
}

object LudoWire : LanCodec<LudoMsg> {
    /** Raised when the messages or the rules change: every phone must make the same of a roll. */
    const val PROTOCOL = 1

    /** Four pictures and some to spare. */
    override val maxLine = 80_000
    override val ping = LudoMsg.Ping

    private fun enc(s: String) = URLEncoder.encode(s, "UTF-8")
    private fun dec(s: String) = URLDecoder.decode(s, "UTF-8")

    private fun seat(s: Seat) = when (s) {
        Seat.Empty -> "e"
        is Seat.Cpu -> "c" + s.id
        is Seat.Friend -> (if (s.connected) "h" else "a") + enc(s.name) + (if (s.avatar.isNotEmpty()) "~" + s.avatar else "")
    }

    private fun seat(text: String): Seat? = when (text.firstOrNull()) {
        'e' -> Seat.Empty
        'c' -> SpadesPlayers.byId(text.drop(1))?.let { Seat.Cpu(it.id) }
        'h', 'a' -> text.drop(1).let { Seat.Friend(dec(it.substringBefore('~')), text[0] == 'h', SpadesAvatar.clean(it.substringAfter('~', ""))) }
        else -> null
    }

    private fun seats(list: List<Seat>) = list.joinToString(",") { seat(it) }
    private fun seats(text: String?): List<Seat>? = text?.split(',')?.map { seat(it) ?: return null }?.takeIf { it.size in 2..4 }

    private fun line(type: String, vararg fields: Pair<String, Any>) =
        (listOf(type) + fields.map { (k, v) -> "$k=${enc(v.toString())}" }).joinToString("\t")

    override fun encode(msg: LudoMsg): String = when (msg) {
        is LudoMsg.Hello -> line("HELLO", "v" to msg.version, "name" to msg.name, "id" to msg.clientId, "av" to msg.avatar)
        LudoMsg.Leave -> line("LEAVE")
        is LudoMsg.Ask -> line("ASK", "n" to msg.step, "t" to (msg.token ?: "roll"))
        is LudoMsg.Emote -> line("EMOTE", "seat" to msg.seat, "e" to msg.index)
        LudoMsg.Ping -> line("PING")
        is LudoMsg.Rejected -> line("REJECTED", "why" to msg.reason.name)
        is LudoMsg.Lobby -> line(
            "LOBBY", "seats" to seats(msg.seats), "you" to msg.yourSeat, "host" to msg.hostName,
            "rules" to LudoCodec.write(LudoState.new(msg.rules, msg.seats.size)),
        )
        is LudoMsg.Table -> line("TABLE", "game" to LudoCodec.write(msg.state), "seats" to seats(msg.seats), "you" to msg.yourSeat, "host" to msg.hostName)
        is LudoMsg.Seats -> line("SEATS", "seats" to seats(msg.seats))
        is LudoMsg.Roll -> line("ROLL", "n" to msg.step, "v" to msg.value)
        is LudoMsg.Move -> line("MOVE", "n" to msg.step, "t" to msg.token)
        LudoMsg.Closed -> line("CLOSED")
    }

    override fun decode(line: String): LudoMsg? = runCatching {
        val parts = line.split('\t')
        val f = parts.drop(1).associate { it.substringBefore('=') to dec(it.substringAfter('=', "")) }
        fun int(key: String) = f[key]?.toIntOrNull()
        fun token() = int("t")?.takeIf { it in 0 until LudoState.TOKENS }
        when (parts[0]) {
            "HELLO" -> LudoMsg.Hello(int("v") ?: 0, f["name"].orEmpty(), f["id"].orEmpty(), f["av"].orEmpty())
            "LEAVE" -> LudoMsg.Leave
            "ASK" -> LudoMsg.Ask(int("n") ?: return null, if (f["t"] == "roll") null else token() ?: return null)
            "EMOTE" -> LudoMsg.Emote(int("seat") ?: return null, int("e")?.takeIf { it in LudoEmote.ALL.indices } ?: return null)
            "PING" -> LudoMsg.Ping
            "REJECTED" -> LudoMsg.Rejected(LudoMsg.Reason.entries.firstOrNull { it.name == f["why"] } ?: LudoMsg.Reason.Bad)
            "LOBBY" -> {
                val seats = seats(f["seats"]) ?: return null
                LudoMsg.Lobby(seats, int("you")?.takeIf { it in seats.indices } ?: return null, LudoCodec.read(f["rules"])?.rules ?: return null, f["host"].orEmpty())
            }
            "TABLE" -> {
                val state = LudoCodec.read(f["game"]) ?: return null
                val seats = seats(f["seats"])?.takeIf { it.size == state.players } ?: return null
                LudoMsg.Table(state, seats, int("you")?.takeIf { it in seats.indices } ?: return null, f["host"].orEmpty())
            }
            "SEATS" -> LudoMsg.Seats(seats(f["seats"]) ?: return null)
            "ROLL" -> LudoMsg.Roll(int("n") ?: return null, int("v")?.takeIf { it in 1..6 } ?: return null)
            "MOVE" -> LudoMsg.Move(int("n") ?: return null, token() ?: return null)
            "CLOSED" -> LudoMsg.Closed
            else -> null
        }
    }.getOrNull()

    /** The room's seats as the phone in seat [me] sees them. The host's phone plays the computers. */
    fun tableSeats(seats: List<Seat>, me: Int): List<LudoSeat> {
        val computer = if (me == 0) LudoBy.Computer else LudoBy.Away
        return seats.mapIndexed { i, s ->
            when (s) {
                is Seat.Cpu -> LudoSeat(SpadesPlayers.byId(s.id) ?: SpadesPlayers.cast[i], computer)
                is Seat.Friend -> LudoSeat(
                    Player(s.name, null, 0, "friend$i", s.avatar),
                    // The computer plays for a friend whose phone has dropped out, until it is back.
                    if (i == me) LudoBy.Here else if (s.connected) LudoBy.Away else computer,
                    s.connected,
                )
                Seat.Empty -> LudoSeat(SpadesPlayers.cast[i], computer)
            }
        }
    }
}

/** Ludo's rooms on the local network. The other games use other ports and names. */
val LudoRooms = LanRooms(47_361, LudoWire)
const val LUDO_SERVICE = "_akaludo._tcp."
