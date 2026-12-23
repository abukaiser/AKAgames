package com.akagames.app.games.carrom

import com.akagames.app.games.spades.Seat
import com.akagames.app.games.spades.SpadesAvatar
import com.akagames.app.games.spades.SpadesPlayers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * The room a host runs for friends on the same Wi-Fi: two seats, or four for doubles. The host sits in
 * seat 0. The match itself is played on the host's [CarromTable]; this decides who sits where, passes
 * phones' shots to it and tells every phone what came of them. A phone that drops out keeps its seat (the
 * computer plays on for it) and gets it back when it joins again with the same id.
 *
 * Nothing here touches the network, so it can be tested: [send] delivers a message to one phone and
 * [drop] closes its connection.
 */
class CarromRoom(
    hostName: String,
    private val hostAvatar: String,
    val players: Int,
    val rules: CarromRules,
    private val level: CarromLevel,
    private val send: (key: Int, msg: CarromMsg) -> Unit,
    private val drop: (key: Int) -> Unit = {},
) : CarromLink {
    private data class Guest(val clientId: String, val name: String, val key: Int?, val avatar: String)

    data class View(val seats: List<Seat>, val started: Boolean)

    val hostName = hostName.trim().ifEmpty { "Host" }

    /** Set once, right after both are made: they need each other. */
    lateinit var table: CarromTable
    private val guests = mutableListOf<Guest>()
    private val seatIds = arrayOfNulls<String>(players).also { it[0] = HOST }
    private val cpus = arrayOfNulls<String>(players)
    var started = false
        private set

    /** The phone whose own shot is being passed on: it is already showing it. */
    private var from: Int? = null
    private var lastCalls: List<CarromCall> = emptyList()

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

    private fun publish() {
        _view.value = View(seats(), started)
        if (started) table.setSeats(CarromWire.tableSeats(seats(), 0))
        for (g in guests) g.key?.let { tell(it, seatIds.indexOf(g.clientId)) }
    }

    /** Tells one phone where things stand now. */
    private fun tell(key: Int, seat: Int) {
        if (!started || seat < 0) return send(key, CarromMsg.Lobby(seats(), seat.takeIf { it > 0 }, rules, hostName))
        val (match, world, running) = table.shared()
        send(key, CarromMsg.Table(match, world, emptyList(), emptyList(), seats(), seat, hostName))
        if (running != null) send(key, CarromMsg.Shot(match.turn, match.shots, running))
    }

    private inline fun toAll(except: Int? = null, msg: (seat: Int) -> CarromMsg) {
        for (g in guests) if (g.key != null && g.key != except) send(g.key, msg(seatIds.indexOf(g.clientId)))
    }

    // ---------------------------------------------------------------------------------------------
    // From the phones
    // ---------------------------------------------------------------------------------------------

    fun onMessage(key: Int, msg: CarromMsg) {
        when (msg) {
            is CarromMsg.Hello -> hello(key, msg)
            is CarromMsg.Shot -> seatOf(key)?.let { seat ->
                from = key
                val played = try { table.shotFrom(seat, msg.number, msg.shot) } finally { from = null }
                // Not allowed, or too late: put that phone right.
                if (!played && started) tell(key, seat)
            }
            is CarromMsg.Aim -> seatOf(key)?.let { seat ->
                table.aimFrom(seat, msg.number, msg.aim)
                if (table.ui.value.match.turn == seat) toAll(except = key) { msg.copy(seat = seat) }
            }
            CarromMsg.Leave -> left(key, forGood = true)
            else -> Unit
        }
    }

    /** The connection ended without a goodbye: the phone keeps its seat for when it comes back. */
    fun onGone(key: Int) = left(key, forGood = false)

    private fun seatOf(key: Int): Int? = guests.firstOrNull { it.key == key }?.let { seatIds.indexOf(it.clientId) }?.takeIf { it > 0 }

    private fun hello(key: Int, msg: CarromMsg.Hello) {
        if (msg.version != CarromWire.PROTOCOL) return reject(key, CarromMsg.Reason.Version)
        if (msg.clientId == HOST || msg.clientId.isBlank()) return reject(key, CarromMsg.Reason.Bad)
        val name = msg.name.trim().take(CarromSettings.MAX_NAME).ifEmpty { "Friend" }
        val known = guest(msg.clientId)
        val seated = known != null && known.clientId in seatIds
        if (started && !seated) return reject(key, CarromMsg.Reason.Started)
        val free = (1 until players).firstOrNull { seatIds[it] == null && cpus[it] == null } ?: (1 until players).firstOrNull { seatIds[it] == null }
        if (!seated && free == null) return reject(key, CarromMsg.Reason.Full)
        known?.key?.takeIf { it != key }?.let(drop)
        guests.remove(known)
        guests += Guest(msg.clientId, name, key, SpadesAvatar.clean(msg.avatar))
        if (!seated && free != null) {
            seatIds[free] = msg.clientId
            cpus[free] = null
        }
        publish()
    }

    private fun reject(key: Int, reason: CarromMsg.Reason) {
        send(key, CarromMsg.Rejected(reason))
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
            guest(id)?.key?.let { k -> send(k, CarromMsg.Closed); drop(k) }
            guests.removeAll { it.clientId == id }
            seatIds[seat] = null
        }
        sitCpu(seat)
        publish()
    }

    /** With four: makes whoever sits in [seat] the host's partner, across the board, by changing places. */
    fun makePartner(seat: Int) {
        if (started || players != 4 || seat != 1 && seat != 3) return
        val id = seatIds[seat]; seatIds[seat] = seatIds[2]; seatIds[2] = id
        val cpu = cpus[seat]; cpus[seat] = cpus[2]; cpus[2] = cpu
        publish()
    }

    fun start() {
        if (started) return
        begin { table.start(rules, CarromWire.tableSeats(seats(), 0), level) }
    }

    /** Once more with the same seats; the next player breaks. */
    fun rematch() {
        if (!started || !table.ui.value.match.isOver) return
        // Friends who dropped out and didn't come back give up their seats now.
        for (seat in 1 until players) if (seatIds[seat] != null && guest(seatIds[seat])?.key == null) seatIds[seat] = null
        guests.removeAll { it.key == null }
        begin { table.setSeats(CarromWire.tableSeats(seats(), 0)); table.rematch() }
    }

    private fun begin(deal: () -> Unit) {
        for (seat in 1 until players) if (seatIds[seat] == null && cpus[seat] == null) sitCpu(seat)
        started = true
        lastCalls = emptyList()
        deal()
        publish()
    }

    /** Ends the room for everyone. */
    fun close() {
        for (g in guests) g.key?.let { send(it, CarromMsg.Closed); drop(it) }
        guests.clear()
    }

    // ---------------------------------------------------------------------------------------------
    // From the host's table
    // ---------------------------------------------------------------------------------------------

    override val isHost get() = true

    override fun onShot(seat: Int, number: Int, shot: CarromShot) = toAll(except = from) { CarromMsg.Shot(seat, number, shot) }

    override fun onAim(seat: Int, number: Int, aim: CarromAim) = toAll { CarromMsg.Aim(seat, number, aim) }

    /** [CarromTable]'s verdict, kept for the message that follows it. */
    fun noteVerdict(verdict: CarromVerdict) {
        lastCalls = verdict.calls
        lastReturned = verdict.returned
    }

    private var lastReturned: List<Int> = emptyList()

    override fun onJudged() {
        val (match, world, _) = table.shared()
        toAll { seat -> CarromMsg.Table(match, world, lastCalls, lastReturned, seats(), seat, hostName) }
    }

    companion object {
        const val HOST = "host"
    }
}
