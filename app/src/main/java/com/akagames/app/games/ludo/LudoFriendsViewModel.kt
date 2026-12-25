package com.akagames.app.games.ludo

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.akagames.app.data.GameRecordStore
import com.akagames.app.games.lan.Lan
import com.akagames.app.games.lan.LanConnection
import com.akagames.app.games.lan.LanDiscovery
import com.akagames.app.games.lan.LanServer
import com.akagames.app.games.lan.orNullOnFailure
import com.akagames.app.games.spades.FoundTable
import com.akagames.app.games.spades.Seat
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlin.random.Random

/** The steps of playing with friends, as in the card games. */
enum class LudoFriendsStep { Menu, Hosting, Joining, Connecting, Waiting, Playing, Ended }

enum class LudoProblem(val text: String) {
    NoNetwork("This phone isn't on a Wi-Fi network or hotspot. Connect everyone to the same one, then try again."),
    CantHost("The room couldn't be opened on this phone. Please try again."),
    CantReach("Couldn't reach that room. Check that both phones are on the same Wi-Fi and the room is still open."),
    Lost("The connection to the room was lost."),
    Closed("The host closed the room."),
    Full("That room is full."),
    Started("That game has already started."),
    Version("The two phones have different versions of AKAgames. Update both, then try again."),
    Bad("The room didn't accept this phone."),
    BadCode("That isn't a room code. It has five digits and is on the host's screen."),
}

data class LudoFriendsUi(
    val step: LudoFriendsStep = LudoFriendsStep.Menu,
    val isHost: Boolean = false,
    val hostName: String = "",
    /** What friends type to join; null until the room is open. */
    val code: String? = null,
    val address: String? = null,
    val seats: List<Seat> = emptyList(),
    val mySeat: Int? = null,
    val rules: LudoRules = LudoRules(),
    val found: List<FoundTable> = emptyList(),
    val problem: LudoProblem? = null,
    val reconnecting: Boolean = false,
)

/**
 * Ludo with friends on the same Wi-Fi or one phone's hotspot: hosting a [LudoRoom] or joining one.
 * There is no internet server. The board on this phone is a [LudoTable] like any other game's.
 */
class LudoFriendsViewModel(
    private val records: GameRecordStore,
    private val stats: LudoStatsStore,
    private val random: Random,
    /** Null where there is no network discovery (tests); friends can still type the code. */
    private val discovery: LanDiscovery?,
    private val localAddress: () -> String? = Lan::localAddress,
) : ViewModel() {
    private val _friends = MutableStateFlow(LudoFriendsUi())
    val friends: StateFlow<LudoFriendsUi> = _friends.asStateFlow()

    /** The board while a game is on. A new one for each room. */
    var table = LudoTable(viewModelScope, random)
        private set

    private var room: LudoRoom? = null
    private var server: LanServer<LudoMsg>? = null
    private var hosting: Job? = null
    internal var hostPort: Int? = null
        private set

    internal var link: LanConnection<LudoMsg>? = null
        private set
    private var joining: Job? = null
    private var destination: Pair<String, Int>? = null
    private var hello = LudoMsg.Hello(LudoWire.PROTOCOL, "", "")

    /** Leaves the room, closing it for everyone when hosting, and goes back to creating or joining one. */
    fun back() {
        stopAll()
        _friends.value = LudoFriendsUi()
    }

    private fun stopAll() {
        room?.close(); room = null
        hosting?.cancel()
        server?.stop(); server = null
        hostPort = null
        joining?.cancel()
        link?.close(LudoMsg.Leave); link = null
        discovery?.stop()
        table.stop()
    }

    override fun onCleared() = stopAll()

    private fun end(problem: LudoProblem) {
        stopAll()
        _friends.value = LudoFriendsUi(step = LudoFriendsStep.Ended, problem = problem)
    }

    // ---------------------------------------------------------------------------------------------
    // Hosting
    // ---------------------------------------------------------------------------------------------

    fun host(name: String, avatar: String, players: Int, rules: LudoRules, level: LudoLevel, turnMillis: Long = TURN_MS) {
        stopAll()
        val srv = LudoRooms.server(viewModelScope, onMessage = { key, msg -> room?.onMessage(key, msg) }, onGone = { room?.onGone(it) })
        val r = LudoRoom(name, avatar, players, rules, level, send = { k, m -> srv.send(k, m) }, drop = { srv.drop(it) })
        r.table = countedTable(viewModelScope, random, records, stats, r).also { it.turnMillis = turnMillis }
        table = r.table
        room = r
        server = srv
        _friends.value = LudoFriendsUi(LudoFriendsStep.Hosting, isHost = true, hostName = r.hostName, mySeat = 0, rules = rules, seats = r.view.value.seats)
        hosting = viewModelScope.launch {
            launch {
                val port = orNullOnFailure { srv.start() } ?: run { end(LudoProblem.CantHost); return@launch }
                hostPort = port
                val address = localAddress()
                _friends.update {
                    if (address == null) it.copy(problem = LudoProblem.NoNetwork)
                    else it.copy(code = LudoRooms.roomCode(address, port), address = "$address:$port", problem = null)
                }
                discovery?.advertise(r.hostName, port)
            }
            r.view.collect { v ->
                if (v.started) discovery?.stopAdvertising()
                _friends.update { it.copy(step = if (v.started) LudoFriendsStep.Playing else LudoFriendsStep.Hosting, seats = v.seats) }
            }
        }
    }

    fun seatCpu(seat: Int) { room?.seatCpu(seat) }
    fun startGame() { room?.start() }
    fun rematch() { room?.rematch() }

    // ---------------------------------------------------------------------------------------------
    // Joining
    // ---------------------------------------------------------------------------------------------

    fun browse() {
        stopAll()
        _friends.value = LudoFriendsUi(step = LudoFriendsStep.Joining)
        discovery?.browse { rooms -> _friends.update { if (it.step == LudoFriendsStep.Joining) it.copy(found = rooms) else it } }
    }

    fun join(found: FoundTable, name: String, avatar: String, clientId: String) = join(found.host, found.port, name, avatar, clientId)

    /** Joins by the code (or address) on the host's screen; false if [code] can't be one. */
    fun join(code: String, name: String, avatar: String, clientId: String): Boolean {
        val own = localAddress()
        val to = LudoRooms.parse(code, own)
        if (to == null) {
            val problem = if (own == null && code.trim().all { it.isDigit() }) LudoProblem.NoNetwork else LudoProblem.BadCode
            _friends.update { it.copy(problem = problem) }
            return false
        }
        join(to.first, to.second, name, avatar, clientId)
        return true
    }

    private fun join(address: String, port: Int, name: String, avatar: String, clientId: String) {
        stopAll()
        destination = address to port
        hello = LudoMsg.Hello(LudoWire.PROTOCOL, name.trim().take(LudoSettings.MAX_NAME).ifEmpty { "Friend" }, clientId, avatar)
        table = countedTable(viewModelScope, random, records, stats, guestLink)
        _friends.value = LudoFriendsUi(step = LudoFriendsStep.Connecting)
        joining = viewModelScope.launch { connect(first = true) }
    }

    /** This phone asks; the host rolls and moves, and says so. */
    private val guestLink = object : LudoLink {
        override val isHost get() = false
        override fun ask(step: Int, token: Int?) { link?.send(LudoMsg.Ask(step, token)) }
        override fun onEmote(emote: LudoEmote) { link?.send(LudoMsg.Emote(emote.seat, emote.index)) }
        override fun onRoll(step: Int, value: Int) = Unit
        override fun onMove(step: Int, token: Int) = Unit
        override fun onEnded() = Unit
    }

    private suspend fun connect(first: Boolean) {
        val (address, port) = destination ?: return
        val deadline = System.currentTimeMillis() + if (first) 0 else RECONNECT_MS
        while (true) {
            val c = orNullOnFailure { LudoRooms.connect(address, port, viewModelScope, onMessage = ::onHostMessage, onClosed = ::onLost) }
            if (c != null) {
                link = c
                c.send(hello)
                return
            }
            if (System.currentTimeMillis() >= deadline) return end(if (first) LudoProblem.CantReach else LudoProblem.Lost)
            delay(RETRY_MS)
        }
    }

    private fun onLost() {
        link = null
        val s = _friends.value
        if (s.isHost || s.step !in setOf(LudoFriendsStep.Connecting, LudoFriendsStep.Waiting, LudoFriendsStep.Playing)) return
        _friends.update { it.copy(reconnecting = true) }
        joining?.cancel()
        joining = viewModelScope.launch { connect(first = false) }
    }

    internal fun onHostMessage(msg: LudoMsg) {
        when (msg) {
            is LudoMsg.Rejected -> end(
                when (msg.reason) {
                    LudoMsg.Reason.Version -> LudoProblem.Version
                    LudoMsg.Reason.Full -> LudoProblem.Full
                    LudoMsg.Reason.Started -> LudoProblem.Started
                    LudoMsg.Reason.Bad -> LudoProblem.Bad
                },
            )
            LudoMsg.Closed -> end(LudoProblem.Closed)
            is LudoMsg.Lobby -> _friends.update {
                it.copy(step = LudoFriendsStep.Waiting, seats = msg.seats, mySeat = msg.yourSeat, rules = msg.rules, hostName = msg.hostName, reconnecting = false)
            }
            is LudoMsg.Table -> {
                _friends.update {
                    it.copy(step = LudoFriendsStep.Playing, seats = msg.seats, mySeat = msg.yourSeat, rules = msg.state.rules, hostName = msg.hostName, reconnecting = false)
                }
                table.hear(LudoHeard.State(msg.state, LudoWire.tableSeats(msg.seats, msg.yourSeat)))
            }
            is LudoMsg.Seats -> {
                val me = _friends.value.mySeat ?: return
                if (msg.seats.size != _friends.value.seats.size) return
                _friends.update { it.copy(seats = msg.seats) }
                table.setSeats(LudoWire.tableSeats(msg.seats, me))
            }
            is LudoMsg.Roll -> table.hear(LudoHeard.Roll(msg.step, msg.value))
            is LudoMsg.Move -> table.hear(LudoHeard.Move(msg.step, msg.token))
            is LudoMsg.Emote -> table.hearEmote(LudoEmote(msg.seat, msg.index))
            else -> Unit
        }
    }

    companion object {
        /** After this long the computer rolls or moves for a player who hasn't. */
        const val TURN_MS = 40_000L
        const val RETRY_MS = 2_000L
        const val RECONNECT_MS = 90_000L
    }
}
