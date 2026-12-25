package com.akagames.app.games.ludo

import com.akagames.app.games.spades.Seat
import com.akagames.app.games.spades.SpadesAvatar
import com.akagames.app.games.spades.SpadesPlayers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * The room a host runs for friends on the same Wi-Fi: two to four seats, the host in seat 0. The game
 * is played on the host's [LudoTable]; this decides who sits where, passes on what the phones ask for
 * and tells them every roll and move. A phone that drops out keeps its seat (the computer plays for it)
 * and gets it back when it joins again with the same id.
 *
 * Nothing here touches the network, so it can be tested: [send] delivers a message to one phone and
 * [drop] closes its connection.
 */
class LudoRoom(
    hostName: String,
    private val hostAvatar: String,
    val players: Int,
    val rules: LudoRules,
    private val level: LudoLevel,
    private val send: (key: Int, msg: LudoMsg) -> Unit,
    private val drop: (key: Int) -> Unit = {},
) : LudoLink {
    private data class Guest(val clientId: String, val name: String, val key: Int?, val avatar: String)

    data class View(val seats: List<Seat>, val started: Boolean)

    val hostName = hostName.trim().ifEmpty { "Host" }

    /** Set once, right after both are made: they need each other. */
    lateinit var table: LudoTable
    private val guests = mutableListOf<Guest>()
    private val seatIds = arrayOfNulls<String>(players).also { it[0] = HOST }
    private val cpus = arrayOfNulls<String>(players)
    private var started = false

    private val _view = MutableStateFlow(View(seats(), false))
    val view: StateFlow<View> = _view.asStateFlow()

    private fun guest(id: String?) = guests.firstOrNull { it.clientId == id }

    private fun seats(): List<Seat> = List(players) { i ->
        val id = seatIds[i]
        when {
            i == 0 -> Seat.Friend(hostName, avatar = hostAvatar)
            id != null -> guest(id)?.let { Seat.Friend(it.name, it.key != null, it.avatar) } ?: Seat.Empty
            cpus[i] != null -> Seat.Cpu(cpus[i]!!)
            else -> Seat.Empty
        }
    }

    private inline fun toAll(except: Int? = null, msg: (seat: Int) -> LudoMsg) {
        for (g in guests) if (g.key != null && g.key != except) send(g.key, msg(seatIds.indexOf(g.clientId)))
    }

    /** The seats have changed: shows it here and on every phone. */
    private fun publish(except: Int? = null) {
        val now = seats()
        _view.value = View(now, started)
        if (started) {
            table.setSeats(LudoWire.tableSeats(now, 0))
            toAll(except) { LudoMsg.Seats(now) }
        } else toAll { LudoMsg.Lobby(now, it, rules, hostName) }
    }

    /** Tells one phone where the game stands, with the roll or move that is being shown just now. */
    private fun tell(key: Int, seat: Int) {
        send(key, LudoMsg.Table(table.ui.value.state, seats(), seat, hostName))
        when (val r = table.running) {
            is LudoHeard.Roll -> send(key, LudoMsg.Roll(r.step, r.value))
            is LudoHeard.Move -> send(key, LudoMsg.Move(r.step, r.token))
            else -> Unit
        }
    }

    // ---------------------------------------------------------------------------------------------
    // From the phones
    // ---------------------------------------------------------------------------------------------

    fun onMessage(key: Int, msg: LudoMsg) {
        when (msg) {
            is LudoMsg.Hello -> hello(key, msg)
            // Not allowed, or too late: put that phone right.
            is LudoMsg.Ask -> seatOf(key)?.let { seat -> if (started && !table.askFrom(seat, msg.step, msg.token)) tell(key, seat) }
            is LudoMsg.Emote -> seatOf(key)?.let { seat -> if (started) table.showEmote(LudoEmote(seat, msg.index)) }
            LudoMsg.Leave -> left(key, forGood = true)
            else -> Unit
        }
    }

    /** The connection ended without a goodbye: the phone keeps its seat for when it comes back. */
    fun onGone(key: Int) = left(key, forGood = false)

    private fun seatOf(key: Int): Int? = guests.firstOrNull { it.key == key }?.let { seatIds.indexOf(it.clientId) }?.takeIf { it > 0 }

    private fun hello(key: Int, msg: LudoMsg.Hello) {
        if (msg.version != LudoWire.PROTOCOL) return reject(key, LudoMsg.Reason.Version)
        if (msg.clientId == HOST || msg.clientId.isBlank()) return reject(key, LudoMsg.Reason.Bad)
        val name = msg.name.trim().take(LudoSettings.MAX_NAME).ifEmpty { "Friend" }
        val known = guest(msg.clientId)
        val seated = known != null && known.clientId in seatIds
        if (started && !seated) return reject(key, LudoMsg.Reason.Started)
        val free = (1 until players).firstOrNull { seatIds[it] == null && cpus[it] == null } ?: (1 until players).firstOrNull { seatIds[it] == null }
        if (!seated && free == null) return reject(key, LudoMsg.Reason.Full)
        known?.key?.takeIf { it != key }?.let(drop)
        guests.remove(known)
        guests += Guest(msg.clientId, name, key, SpadesAvatar.clean(msg.avatar))
        if (!seated && free != null) {
            seatIds[free] = msg.clientId
            cpus[free] = null
        }
        publish(except = key.takeIf { started })
        if (started) tell(key, seatIds.indexOf(msg.clientId))
    }

    private fun reject(key: Int, reason: LudoMsg.Reason) {
        send(key, LudoMsg.Rejected(reason))
        drop(key)
    }

    private fun left(key: Int, forGood: Boolean) {
        val g = guests.firstOrNull { it.key == key } ?: return
        guests.remove(g)
        val seat = seatIds.indexOf(g.clientId)
        if (forGood || !started) {
            if (seat > 0) {
                seatIds[seat] = null
                if (started) sitCpu(seat)
            }
        } else {
            guests += g.copy(key = null)
        }
        publish()
    }

    private fun sitCpu(seat: Int) {
        cpus[seat] = SpadesPlayers.next(cpus[seat] ?: SpadesPlayers.cast[seat * 4].id, cpus.filterNotNull()).id
    }

    // ---------------------------------------------------------------------------------------------
    // The host's controls
    // ---------------------------------------------------------------------------------------------

    /** Gives [seat] to the computer, sending away a friend there; before the start only. */
    fun seatCpu(seat: Int) {
        if (started || seat !in 1 until players) return
        val id = seatIds[seat]
        if (id != null) {
            guest(id)?.key?.let { k -> send(k, LudoMsg.Closed); drop(k) }
            guests.removeAll { it.clientId == id }
            seatIds[seat] = null
        }
        sitCpu(seat)
        publish()
    }

    fun start() {
        if (started) return
        begin { table.start(rules, LudoWire.tableSeats(seats(), 0), first = 0, level) }
    }

    /** Once more with the same people; the next one starts. */
    fun rematch() {
        if (!started || !table.ui.value.state.isOver) return
        // Friends who dropped out and didn't come back give up their seats now.
        for (seat in 1 until players) if (seatIds[seat] != null && guest(seatIds[seat])?.key == null) seatIds[seat] = null
        guests.removeAll { it.key == null }
        begin { table.setSeats(LudoWire.tableSeats(seats(), 0)); table.rematch() }
    }

    private fun begin(deal: () -> Unit) {
        for (seat in 1 until players) if (seatIds[seat] == null && cpus[seat] == null) sitCpu(seat)
        started = true
        deal()
        _view.value = View(seats(), true)
        toAll { LudoMsg.Table(table.ui.value.state, seats(), it, hostName) }
    }

    /** Ends the room for everyone. */
    fun close() {
        for (g in guests) g.key?.let { send(it, LudoMsg.Closed); drop(it) }
        guests.clear()
    }

    // ---------------------------------------------------------------------------------------------
    // From the host's table
    // ---------------------------------------------------------------------------------------------

    override val isHost get() = true
    override fun ask(step: Int, token: Int?) = Unit
    override fun onRoll(step: Int, value: Int) = toAll { LudoMsg.Roll(step, value) }
    override fun onMove(step: Int, token: Int) = toAll { LudoMsg.Move(step, token) }
    override fun onEnded() = toAll { LudoMsg.Table(table.ui.value.state, seats(), it, hostName) }

    /** Not back to the phone it came from, which has shown it already. */
    override fun onEmote(emote: LudoEmote) = toAll(except = guest(seatIds[emote.seat])?.key) { LudoMsg.Emote(emote.seat, emote.index) }

    companion object {
        const val HOST = "host"
    }
}
