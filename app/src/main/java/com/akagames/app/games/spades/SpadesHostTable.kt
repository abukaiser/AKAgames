package com.akagames.app.games.spades

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlin.random.Random

/**
 * The table a host runs for friends on the same Wi-Fi. The host is always seat 0; friends who join
 * wait until the host seats them, and empty seats get computer players. The host's phone keeps the
 * real game, checks every bid and card with [SpadesRules] and sends each phone only its own view.
 *
 * Phones are known by a [key] the connection layer gives them; a phone that drops out keeps its seat
 * (a computer plays for it) and gets it back when it joins again with the same client id.
 * [send] delivers a message to one phone. Nothing here touches the network, so it can be tested.
 */
class SpadesHostTable(
    hostName: String,
    private val scope: CoroutineScope,
    private val random: Random,
    private val send: (key: Int, msg: SpadesMsg) -> Unit,
    /** Closes a phone's connection after a final message (rejected or removed). */
    private val drop: (key: Int) -> Unit = {},
    var thinkMillis: Long = SpadesViewModel.THINK_MS,
    var trickMillis: Long = SpadesViewModel.TRICK_MS,
) {
    /** A phone that has said hello: its id, its player's name and its connection while it is here. */
    private data class Guest(val clientId: String, val name: String, val key: Int?, val avatar: String = "")

    /** The host's own picture of the table. */
    data class View(
        val seats: List<Seat>,
        /** Friends who have joined but have no seat yet, by client id. */
        val waiting: List<Pair<String, String>>,
        /** The client id of the friend in each seat (seat 0 is the host). */
        val seatIds: List<String?>,
        val started: Boolean,
        val game: SpadesState?,
        val deal: Int,
    )

    private val hostName = hostName.trim().ifEmpty { "Host" }
    private val guests = mutableListOf<Guest>()
    /** The client id in each seat; seat 0 is the host. */
    private val seatIds = arrayOfNulls<String>(4).also { it[0] = HOST }
    private val cpus = arrayOfNulls<String>(4)
    private var game: SpadesState? = null
    private var deal = 0
    var target = SpadesRules.DEFAULT_TARGET
    var house = SpadesHouseRules()
    var cpu = CpuStyle()
    /** The host's own picture (see [SpadesAvatar]). */
    var hostAvatar = ""
    private var driver: Job? = null

    private val _view = MutableStateFlow(view())
    val view: StateFlow<View> = _view.asStateFlow()

    val started get() = game != null

    private fun guest(id: String?) = guests.firstOrNull { it.clientId == id }

    fun seats(): List<Seat> = List(4) { i ->
        val id = seatIds[i]
        when {
            i == 0 -> Seat.Friend(hostName, avatar = hostAvatar)
            id != null -> guest(id)?.let { Seat.Friend(it.name, it.key != null, it.avatar) } ?: Seat.Empty
            cpus[i] != null -> Seat.Cpu(cpus[i]!!)
            else -> Seat.Empty
        }
    }

    private fun view() = View(
        seats = seats(),
        waiting = guests.filter { g -> g.key != null && g.clientId !in seatIds }.map { it.clientId to it.name },
        seatIds = seatIds.toList(),
        started = game != null,
        game = game,
        deal = deal,
    )

    /** Sends everyone the table again, after something only shown (like a picture) changed. */
    fun refresh() = publish()

    /** Tells every phone (and the host's screen) where things stand. */
    private fun publish() {
        _view.value = view()
        val seats = seats()
        val g = game
        for (guest in guests) {
            val key = guest.key ?: continue
            val seat = seatIds.indexOf(guest.clientId).takeIf { it > 0 }
            if (g != null && seat != null) {
                send(key, SpadesMsg.Table(SpadesSeatView.forSeat(g, seat), SpadesSeatView.players(seats, seat), deal, hostName))
            } else {
                send(key, SpadesMsg.Lobby(seats, seat, view().waiting.map { it.second }, target))
            }
        }
    }

    // ---------------------------------------------------------------------------------------------
    // Messages from the phones
    // ---------------------------------------------------------------------------------------------

    fun onMessage(key: Int, msg: SpadesMsg) {
        when (msg) {
            is SpadesMsg.Hello -> hello(key, msg)
            is SpadesMsg.Bid -> seatOf(key)?.let { act(it) { g -> SpadesRules.bid(g, it, msg.value) } }
            is SpadesMsg.Play -> seatOf(key)?.let { act(it) { g -> SpadesRules.play(g, it, msg.card) } }
            SpadesMsg.Leave -> left(key, forGood = true)
            else -> Unit
        }
    }

    /** The phone's connection ended without a goodbye: it keeps its seat for when it comes back. */
    fun onGone(key: Int) = left(key, forGood = false)

    private fun seatOf(key: Int): Int? {
        val id = guests.firstOrNull { it.key == key }?.clientId ?: return null
        return seatIds.indexOf(id).takeIf { it > 0 }
    }

    private fun hello(key: Int, msg: SpadesMsg.Hello) {
        if (msg.version != SpadesWire.PROTOCOL) {
            reject(key, if (msg.version < SpadesWire.PROTOCOL) "Update AKAgames to join this table (Settings > Check for updates)." else "The host needs to update AKAgames first.")
            return
        }
        val name = msg.name.trim().take(SpadesSettings.MAX_NAME).ifEmpty { "Friend" }
        val known = guest(msg.clientId)
        if (msg.clientId == HOST || msg.clientId.isBlank()) return reject(key, "Couldn't join this table.")
        if (game != null && (known == null || known.clientId !in seatIds)) return reject(key, "This game has already started.")
        if (known == null && guests.count { it.key != null } >= MAX_GUESTS) return reject(key, "This table is full.")
        // A phone coming back replaces its old connection.
        known?.key?.takeIf { it != key }?.let(drop)
        guests.remove(known)
        guests += Guest(msg.clientId, name, key, SpadesAvatar.clean(msg.avatar))
        publish()
        drive()
    }

    private fun reject(key: Int, reason: String) {
        send(key, SpadesMsg.Rejected(reason))
        drop(key)
    }

    private fun left(key: Int, forGood: Boolean) {
        val g = guests.firstOrNull { it.key == key } ?: return
        guests.remove(g)
        val seated = g.clientId in seatIds
        if (forGood && (!seated || game == null)) {
            // Gone from the lobby: free the seat.
            seatIds.indices.filter { seatIds[it] == g.clientId }.forEach { seatIds[it] = null }
        } else {
            // Keep the seat; a computer plays it until they return.
            guests += g.copy(key = null)
        }
        publish()
        drive()
    }

    // ---------------------------------------------------------------------------------------------
    // The host's lobby
    // ---------------------------------------------------------------------------------------------

    /** Puts the friend [clientId] in [seat] (1–3), moving whoever was there back to the waiting list. */
    fun seatFriend(seat: Int, clientId: String) {
        if (game != null || seat !in 1..3 || guest(clientId)?.key == null) return
        seatIds.indices.filter { seatIds[it] == clientId }.forEach { seatIds[it] = null }
        seatIds[seat] = clientId
        cpus[seat] = null
        publish()
    }

    /** A computer player in [seat]: the next one from the cast who isn't already at the table. */
    fun seatCpu(seat: Int) {
        if (game != null || seat !in 1..3) return
        seatIds[seat] = null
        val taken = cpus.filterNotNull()
        cpus[seat] = SpadesPlayers.next(cpus[seat] ?: SpadesPlayers.defaultSeats[seat - 1], taken).id
        publish()
    }

    fun clearSeat(seat: Int) {
        if (game != null || seat !in 1..3) return
        seatIds[seat] = null
        cpus[seat] = null
        publish()
    }

    /** Deals; empty seats get computer players. */
    fun start() {
        for (seat in 1..3) {
            if (seatIds[seat] == null && cpus[seat] == null) {
                cpus[seat] = SpadesPlayers.next(SpadesPlayers.defaultSeats[seat - 1], cpus.filterNotNull()).id
            }
        }
        deal++
        game = SpadesRules.newGame(random, target, house)
        publish()
        drive()
    }

    /** Back to the lobby with everyone still seated. */
    fun toLobby() {
        driver?.cancel()
        game = null
        // Seated friends who left during the game give up their seats now.
        for (seat in 1..3) if (guest(seatIds[seat])?.key == null) seatIds[seat] = null
        guests.removeAll { it.key == null }
        publish()
    }

    /** Ends the table for everyone. */
    fun close() {
        driver?.cancel()
        for (g in guests) g.key?.let { send(it, SpadesMsg.Closed("$hostName closed the table.")); drop(it) }
        guests.clear()
    }

    // ---------------------------------------------------------------------------------------------
    // The game
    // ---------------------------------------------------------------------------------------------

    fun bid(value: Int) = act(0) { SpadesRules.bid(it, 0, value) }

    fun play(card: Card) = act(0) { SpadesRules.play(it, 0, card) }

    fun nextHand() {
        val g = game ?: return
        if (g.phase != SpadesPhase.HandOver) return
        deal++
        game = SpadesRules.nextHand(g, random)
        publish()
        drive()
    }

    /** A new game with the same seats. */
    fun rematch() {
        if (game?.phase != SpadesPhase.GameOver) return
        start()
    }

    private fun act(seat: Int, move: (SpadesState) -> SpadesState) {
        val g = game ?: return
        // Only the person whose turn it is; a friend who dropped out is being played for.
        if (g.turn != seat || !humanTurn(g)) return
        val next = move(g)
        if (next === g) return
        game = next
        publish()
        drive()
    }

    /** True when the seat to move is played by a person who is here. */
    private fun humanTurn(g: SpadesState): Boolean {
        val seat = g.turn
        if (seat < 0 || g.trickComplete) return false
        if (seat == 0) return true
        return guest(seatIds[seat])?.key != null
    }

    /** Plays the computer seats (and friends who dropped out), and collects tricks, until a person is to move. */
    private fun drive() {
        driver?.cancel()
        if (game == null) return
        driver = scope.launch {
            while (true) {
                val g = game ?: break
                when {
                    g.trickComplete -> { delay(trickMillis); game = SpadesRules.collectTrick(game!!) }
                    g.phase == SpadesPhase.Bidding && !humanTurn(g) -> {
                        delay(thinkMillis)
                        game = SpadesRules.bid(game!!, g.turn, SpadesAi.bid(game!!, g.turn, cpu))
                    }
                    g.phase == SpadesPhase.Playing && !humanTurn(g) -> {
                        delay(thinkMillis)
                        val stars = cpus[g.turn]?.let { SpadesPlayers.byId(it)?.stars } ?: 3
                        game = SpadesRules.play(game!!, g.turn, SpadesAi.choose(game!!, g.turn, stars, if (cpu.pro) null else random))
                    }
                    else -> break
                }
                publish()
            }
        }
    }

    companion object {
        const val HOST = "host"
        /** Friends who can be at the table or waiting at once. */
        const val MAX_GUESTS = 6
    }
}
