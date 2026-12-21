package com.akagames.app.games.hazari

import com.akagames.app.games.spades.Seat
import com.akagames.app.games.spades.SpadesAvatar
import com.akagames.app.games.spades.SpadesPlayers
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlin.random.Random

/**
 * The private room a host runs for friends on the same Wi-Fi. The host is always seat 0. Friends
 * who join take the first free seat; seats nobody takes are played by the computer. The host's
 * phone keeps the true game ([HazariTable]), checks every move with [HazariRules], and sends each
 * phone only its own view ([HazariView.forSeat]).
 *
 * Phones are known by the [send] key the connection layer gives them. A phone that drops out keeps
 * its seat while the computer plays for it, and gets it back when it joins again with the same
 * client id. A friend who leaves during a match is replaced by a computer player for the rest of
 * it. Nothing here touches the network, so it can be tested.
 */
class HazariHost(
    hostName: String,
    private val scope: CoroutineScope,
    private val random: Random,
    private val send: (key: Int, msg: HazariMsg) -> Unit,
    private val drop: (key: Int) -> Unit = {},
    timing: HazariTiming = HazariTiming(),
    compute: CoroutineDispatcher = Dispatchers.Default,
) {
    private data class Guest(val clientId: String, val name: String, val key: Int?, val avatar: String = "")

    /** The host's own picture of the room. [game] is the true game (the host's screen shows only its own view of it). */
    data class View(val seats: List<Seat>, val started: Boolean, val game: HazariState?)

    val hostName = hostName.trim().ifEmpty { "Host" }
    var hostAvatar = ""
    private val guests = mutableListOf<Guest>()
    private val seatIds = arrayOfNulls<String>(4).also { it[0] = HOST }
    private val cpus = arrayOfNulls<String>(4)
    var target = HazariRules.DEFAULT_TARGET
    var level = HazariLevel.Medium
    var arrangeSeconds = 0
    var rules = HazariRuleSet.STANDARD

    private val table = HazariTable(
        scope = scope,
        random = random,
        autoArrange = { seat -> !personHere(seat) },
        autoPlay = { seat -> !personHere(seat) },
        level = { level },
        onChange = { publish() },
        timing = timing,
        compute = compute,
    )

    var timing: HazariTiming
        get() = table.timing
        set(value) { table.timing = value }

    private val _view = MutableStateFlow(view())
    val view: StateFlow<View> = _view.asStateFlow()

    val game: HazariState? get() = table.state
    val started get() = table.state != null

    private fun guest(id: String?) = guests.firstOrNull { it.clientId == id }

    /** True when [seat] is played by a person who is connected now. */
    private fun personHere(seat: Int): Boolean = seat == 0 || guest(seatIds[seat])?.key != null

    fun seats(): List<Seat> = List(4) { i ->
        val id = seatIds[i]
        when {
            i == 0 -> Seat.Friend(hostName, avatar = hostAvatar)
            id != null -> guest(id)?.let { Seat.Friend(it.name, it.key != null, it.avatar) } ?: Seat.Empty
            cpus[i] != null -> Seat.Cpu(cpus[i]!!)
            else -> Seat.Empty
        }
    }

    private fun view() = View(seats(), table.state != null, table.state)

    /** Tells every phone (and the host's screen) where things stand. */
    fun publish() {
        _view.value = view()
        val seats = seats()
        val g = table.state
        for (guest in guests) {
            val key = guest.key ?: continue
            val seat = seatIds.indexOf(guest.clientId).takeIf { it > 0 }
            if (g != null && seat != null) {
                send(key, HazariMsg.Table(HazariView.forSeat(g, seat), HazariView.seats(seats, seat), hostName))
            } else {
                send(key, HazariMsg.Lobby(seats, seat, target, hostName, rules))
            }
        }
    }

    // ---------------------------------------------------------------------------------------------
    // Messages from the phones
    // ---------------------------------------------------------------------------------------------

    fun onMessage(key: Int, msg: HazariMsg) {
        when (msg) {
            is HazariMsg.Hello -> hello(key, msg)
            is HazariMsg.Lock -> seatOf(key)?.let { if (personHere(it)) table.lock(it, msg.arrangement) }
            HazariMsg.Play -> seatOf(key)?.let { if (personHere(it)) table.play(it) }
            HazariMsg.Leave -> left(key, forGood = true)
            else -> Unit
        }
    }

    /** The phone's connection ended without a goodbye: it keeps its seat for when it comes back. */
    fun onGone(key: Int) = left(key, forGood = false)

    private fun seatOf(key: Int): Int? {
        val id = guests.firstOrNull { it.key == key }?.clientId ?: return null
        return seatIds.indexOf(id).takeIf { it > 0 }
    }

    private fun hello(key: Int, msg: HazariMsg.Hello) {
        if (msg.version != HazariWire.PROTOCOL) return reject(key, HazariMsg.Reason.Version)
        if (msg.clientId == HOST || msg.clientId.isBlank()) return reject(key, HazariMsg.Reason.Bad)
        val name = msg.name.trim().take(HazariSettings.MAX_NAME).ifEmpty { "Friend" }
        val known = guest(msg.clientId)
        val seated = known != null && known.clientId in seatIds
        if (started && !seated) return reject(key, HazariMsg.Reason.Started)
        // An empty seat first, else one the computer was given before the start.
        val free = (1..3).firstOrNull { seatIds[it] == null && cpus[it] == null } ?: (1..3).firstOrNull { seatIds[it] == null }
        if (!seated && free == null) return reject(key, HazariMsg.Reason.Full)
        // A phone coming back replaces its old connection.
        known?.key?.takeIf { it != key }?.let(drop)
        guests.remove(known)
        guests += Guest(msg.clientId, name, key, SpadesAvatar.clean(msg.avatar))
        if (!seated && free != null) {
            seatIds[free] = msg.clientId
            cpus[free] = null
        }
        publish()
        table.drive()
    }

    private fun reject(key: Int, reason: HazariMsg.Reason) {
        send(key, HazariMsg.Rejected(reason))
        drop(key)
    }

    private fun left(key: Int, forGood: Boolean) {
        val g = guests.firstOrNull { it.key == key } ?: return
        guests.remove(g)
        if (forGood) {
            for (seat in 1..3) {
                if (seatIds[seat] != g.clientId) continue
                seatIds[seat] = null
                // During a match a computer player sits down in their place and plays on.
                if (started) cpus[seat] = SpadesPlayers.next(SpadesPlayers.cast[seat * 4].id, cpus.filterNotNull()).id
            }
        } else {
            // Keep the seat; the computer plays it until they return.
            guests += g.copy(key = null)
        }
        publish()
        table.drive()
    }

    // ---------------------------------------------------------------------------------------------
    // The host's controls
    // ---------------------------------------------------------------------------------------------

    /** Gives [seat] to the computer, sending away any friend there (before the game starts). */
    fun seatCpu(seat: Int) {
        if (started || seat !in 1..3) return
        val id = seatIds[seat]
        if (id != null) {
            guest(id)?.key?.let { k -> send(k, HazariMsg.Closed); drop(k) }
            guests.removeAll { it.clientId == id }
            seatIds[seat] = null
        }
        cpus[seat] = SpadesPlayers.next(cpus[seat] ?: SpadesPlayers.cast[seat].id, cpus.filterNotNull()).id
        publish()
    }

    /** Deals; seats without a friend are played by the computer. */
    fun start() {
        if (started) return
        fillEmptySeats()
        table.start(HazariRules.newMatch(random, target, arrangeSeconds, rules = rules))
    }

    private fun fillEmptySeats() {
        for (seat in 1..3) {
            if (seatIds[seat] == null && cpus[seat] == null) {
                cpus[seat] = SpadesPlayers.next(SpadesPlayers.cast[seat * 4].id, cpus.filterNotNull()).id
            }
        }
    }

    /** A new match with the same seats, once the last one is over. */
    fun rematch() {
        if (table.state?.phase != HazariPhase.MatchOver) return
        // Friends who left during the match give up their seats now.
        for (seat in 1..3) if (guest(seatIds[seat])?.key == null && seatIds[seat] != null) seatIds[seat] = null
        guests.removeAll { it.key == null }
        fillEmptySeats()
        table.start(HazariRules.newMatch(random, target, arrangeSeconds, rules = rules))
    }

    /** The host's own moves (seat 0). */
    fun lock(arrangement: HazariArrangement) = table.lock(0, arrangement)

    fun play() = table.play(0)

    fun nextDeal() = table.nextDeal()

    /** Ends the room for everyone. */
    fun close() {
        table.stop()
        for (g in guests) g.key?.let { send(it, HazariMsg.Closed); drop(it) }
        guests.clear()
    }

    companion object {
        const val HOST = "host"
    }
}
