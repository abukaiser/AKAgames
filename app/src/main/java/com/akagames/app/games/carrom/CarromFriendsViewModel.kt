package com.akagames.app.games.carrom

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.akagames.app.data.GameRecordStore
import com.akagames.app.games.lan.orNullOnFailure
import com.akagames.app.games.spades.FoundTable
import com.akagames.app.games.spades.Seat
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlin.coroutines.CoroutineContext
import kotlin.random.Random

/** The steps of playing with friends, as in the card games. */
enum class CarromFriendsStep { Menu, Hosting, Joining, Connecting, Waiting, Playing, Ended }

enum class CarromProblem(val text: String) {
    NoNetwork("This phone isn't on a Wi-Fi network or hotspot. Connect everyone to the same one, then try again."),
    CantHost("The room couldn't be opened on this phone. Please try again."),
    CantReach("Couldn't reach that room. Check that both phones are on the same Wi-Fi and the room is still open."),
    Lost("The connection to the room was lost."),
    Closed("The host closed the room."),
    Full("That room is full."),
    Started("That match has already started."),
    Version("The two phones have different versions of AKAgames. Update both, then try again."),
    Bad("The room didn't accept this phone."),
    BadCode("That isn't a room code. It has five digits and is on the host's screen."),
}

data class CarromFriendsUi(
    val step: CarromFriendsStep = CarromFriendsStep.Menu,
    val isHost: Boolean = false,
    val hostName: String = "",
    /** What friends type to join; null until the room is open. */
    val code: String? = null,
    val address: String? = null,
    val seats: List<Seat> = emptyList(),
    val mySeat: Int? = null,
    val rules: CarromRules = CarromRules(),
    val found: List<FoundTable> = emptyList(),
    val problem: CarromProblem? = null,
    val reconnecting: Boolean = false,
)

/**
 * Carrom with friends on the same Wi-Fi or one phone's hotspot: hosting a [CarromRoom] or joining one.
 * There is no internet server. The board on this phone is a [CarromTable] like any other match's.
 */
class CarromFriendsViewModel(
    private val records: GameRecordStore,
    private val stats: CarromStatsStore,
    private val random: Random,
    /** Null where there is no network discovery (tests); friends can still type the code. */
    private val discovery: CarromDiscovery?,
    private val frames: CoroutineContext = carromFrames(),
    private val compute: CoroutineContext = Dispatchers.Default,
    private val localAddress: () -> String? = CarromNet::localAddress,
) : ViewModel() {
    private val _friends = MutableStateFlow(CarromFriendsUi())
    val friends: StateFlow<CarromFriendsUi> = _friends.asStateFlow()

    /** The board while a match is on. A new one for each room. */
    var table = CarromTable(viewModelScope, random, frames, compute)
        private set

    private var room: CarromRoom? = null
    private var server: CarromServer? = null
    private var hosting: Job? = null
    internal var hostPort: Int? = null
        private set

    internal var link: CarromConnection? = null
        private set
    private var joining: Job? = null
    private var destination: Pair<String, Int>? = null
    private var hello = CarromMsg.Hello(CarromWire.PROTOCOL, "", "")
    private var pace = CarromPace.Normal

    /** The match (by its host's count of shots) that this phone has already counted. */
    private var counted = false

    /** Leaves the room, closing it for everyone when hosting, and goes back to creating or joining one. */
    fun back() {
        stopAll()
        _friends.value = CarromFriendsUi()
    }

    private fun stopAll() {
        room?.close(); room = null
        hosting?.cancel()
        server?.stop(); server = null
        hostPort = null
        joining?.cancel()
        link?.close(CarromMsg.Leave); link = null
        discovery?.stop()
        table.stop()
        counted = false
    }

    override fun onCleared() = stopAll()

    fun setPace(p: CarromPace) {
        pace = p
        table.pace = p
    }

    private fun end(problem: CarromProblem) {
        stopAll()
        _friends.value = CarromFriendsUi(step = CarromFriendsStep.Ended, problem = problem)
    }

    // ---------------------------------------------------------------------------------------------
    // Hosting
    // ---------------------------------------------------------------------------------------------

    fun host(name: String, avatar: String, players: Int, rules: CarromRules, level: CarromLevel, turnMillis: Long = TURN_MS) {
        stopAll()
        val srv = CarromServer(viewModelScope, onMessage = { key, msg -> room?.onMessage(key, msg) }, onGone = { room?.onGone(it) })
        val r = CarromRoom(name, avatar, players, rules, level, send = { k, m -> srv.send(k, m) }, drop = { srv.drop(it) })
        r.table = CarromTable(viewModelScope, random, frames, compute, r) { before, seat, sunk, verdict ->
            r.noteVerdict(verdict)
            viewModelScope.launch { recordShot(records, stats, before, seat, 0, sunk, verdict) }
        }.also { it.pace = pace; it.turnMillis = turnMillis }
        table = r.table
        room = r
        server = srv
        _friends.value = CarromFriendsUi(CarromFriendsStep.Hosting, isHost = true, hostName = r.hostName, mySeat = 0, rules = rules, seats = r.view.value.seats)
        hosting = viewModelScope.launch {
            launch {
                val port = orNullOnFailure { srv.start() } ?: run { end(CarromProblem.CantHost); return@launch }
                hostPort = port
                val address = localAddress()
                _friends.update {
                    if (address == null) it.copy(problem = CarromProblem.NoNetwork)
                    else it.copy(code = CarromNet.roomCode(address, port), address = "$address:$port", problem = null)
                }
                discovery?.advertise(r.hostName, port)
            }
            r.view.collect { v ->
                if (v.started) discovery?.stopAdvertising()
                _friends.update { it.copy(step = if (v.started) CarromFriendsStep.Playing else CarromFriendsStep.Hosting, seats = v.seats) }
            }
        }
    }

    fun seatCpu(seat: Int) { room?.seatCpu(seat) }
    fun makePartner(seat: Int) { room?.makePartner(seat) }
    fun startMatch() { room?.start() }
    fun rematch() { room?.rematch() }

    // ---------------------------------------------------------------------------------------------
    // Joining
    // ---------------------------------------------------------------------------------------------

    fun browse() {
        stopAll()
        _friends.value = CarromFriendsUi(step = CarromFriendsStep.Joining)
        discovery?.browse { rooms -> _friends.update { if (it.step == CarromFriendsStep.Joining) it.copy(found = rooms) else it } }
    }

    fun join(found: FoundTable, name: String, avatar: String, clientId: String) = join(found.host, found.port, name, avatar, clientId)

    /** Joins by the code (or address) on the host's screen; false if [code] can't be one. */
    fun join(code: String, name: String, avatar: String, clientId: String): Boolean {
        val own = localAddress()
        val to = CarromNet.parse(code, own)
        if (to == null) {
            val problem = if (own == null && code.trim().all { it.isDigit() }) CarromProblem.NoNetwork else CarromProblem.BadCode
            _friends.update { it.copy(problem = problem) }
            return false
        }
        join(to.first, to.second, name, avatar, clientId)
        return true
    }

    private fun join(address: String, port: Int, name: String, avatar: String, clientId: String) {
        stopAll()
        destination = address to port
        hello = CarromMsg.Hello(CarromWire.PROTOCOL, name.trim().take(CarromSettings.MAX_NAME).ifEmpty { "Friend" }, clientId, avatar)
        table = CarromTable(viewModelScope, random, frames, compute, guestLink)
        _friends.value = CarromFriendsUi(step = CarromFriendsStep.Connecting)
        joining = viewModelScope.launch { connect(first = true) }
    }

    /** This phone's own shots and aim go to the host; its table waits for the host's word on each. */
    private val guestLink = object : CarromLink {
        override val isHost get() = false
        private var lastAim = 0L

        override fun onShot(seat: Int, number: Int, shot: CarromShot) { link?.send(CarromMsg.Shot(seat, number, shot)) }

        override fun onAim(seat: Int, number: Int, aim: CarromAim) {
            // Others only watch: about fifteen times a second is plenty.
            val now = System.nanoTime() / 1_000_000
            if (aim.pulling && now - lastAim < 66) return
            lastAim = now
            link?.send(CarromMsg.Aim(seat, number, aim))
        }

        override fun onJudged() = Unit
    }

    private suspend fun connect(first: Boolean) {
        val (address, port) = destination ?: return
        val deadline = System.currentTimeMillis() + if (first) 0 else RECONNECT_MS
        while (true) {
            val c = orNullOnFailure { CarromNet.connect(address, port, viewModelScope, onMessage = ::onHostMessage, onClosed = ::onLost) }
            if (c != null) {
                link = c
                c.send(hello)
                return
            }
            if (System.currentTimeMillis() >= deadline) return end(if (first) CarromProblem.CantReach else CarromProblem.Lost)
            delay(RETRY_MS)
        }
    }

    private fun onLost() {
        link = null
        val s = _friends.value
        if (s.isHost || s.step !in setOf(CarromFriendsStep.Connecting, CarromFriendsStep.Waiting, CarromFriendsStep.Playing)) return
        _friends.update { it.copy(reconnecting = true) }
        joining?.cancel()
        joining = viewModelScope.launch { connect(first = false) }
    }

    internal fun onHostMessage(msg: CarromMsg) {
        when (msg) {
            is CarromMsg.Rejected -> end(
                when (msg.reason) {
                    CarromMsg.Reason.Version -> CarromProblem.Version
                    CarromMsg.Reason.Full -> CarromProblem.Full
                    CarromMsg.Reason.Started -> CarromProblem.Started
                    CarromMsg.Reason.Bad -> CarromProblem.Bad
                },
            )
            CarromMsg.Closed -> end(CarromProblem.Closed)
            is CarromMsg.Lobby -> _friends.update {
                it.copy(step = CarromFriendsStep.Waiting, seats = msg.seats, mySeat = msg.yourSeat, rules = msg.rules, hostName = msg.hostName, reconnecting = false)
            }
            is CarromMsg.Table -> {
                _friends.update {
                    it.copy(step = CarromFriendsStep.Playing, seats = msg.seats, mySeat = msg.yourSeat, rules = msg.match.rules, hostName = msg.hostName, reconnecting = false)
                }
                count(msg)
                table.hearState(msg.match, msg.world, msg.calls, msg.returned.toSet(), CarromWire.tableSeats(msg.seats, msg.yourSeat), CarromLevel.Medium)
            }
            is CarromMsg.Shot -> table.hearShot(msg.number, msg.shot)
            is CarromMsg.Aim -> table.aimFrom(msg.seat, msg.number, msg.aim)
            else -> Unit
        }
    }

    /** A guest's statistics count the match, not each coin: the host is the one who judges the shots. */
    private fun count(msg: CarromMsg.Table) {
        if (!msg.match.isOver) { counted = false; return }
        if (counted) return
        counted = true
        val team = CarromMatch.teamOf(msg.yourSeat)
        viewModelScope.launch {
            if (msg.match.winner == team) records.increment(CarromGame.ID)
            stats.update { it.afterMatch(msg.match, team) }
        }
    }

    companion object {
        /** After this long the computer plays the shot for a player who hasn't. */
        const val TURN_MS = 45_000L
        const val RETRY_MS = 2_000L
        const val RECONNECT_MS = 90_000L
    }
}
