package com.akagames.app.games.spades

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.akagames.app.data.GameRecordStore
import com.akagames.app.games.lan.orNullOnFailure
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlin.random.Random

/** The steps of playing with friends. */
enum class FriendsStep {
    /** Not playing with friends: the usual Spades screens. */
    Off,
    /** Host or join. */
    Choose,
    /** The host's lobby: friends join and the host seats them. */
    Hosting,
    /** Looking for tables on the Wi-Fi, or typing an address. */
    Finding,
    Connecting,
    /** Joined: waiting for the host to seat you and start. */
    Waiting,
    Playing,
    /** The table closed or couldn't be joined; [FriendsUi.message] says why. */
    Ended,
}

/**
 * Everything the friends screens show. [seats] are the table's real seats (the host in 0) and
 * [mySeat] is this phone's; [table] is the game turned so this phone's player is at the bottom.
 */
data class FriendsUi(
    val step: FriendsStep = FriendsStep.Off,
    val isHost: Boolean = false,
    val hostName: String = "",
    /** What friends type to join the host's table. */
    val joinCode: String? = null,
    val seats: List<Seat> = List(4) { Seat.Empty },
    val mySeat: Int? = null,
    /** Friends who have joined but aren't seated: (client id, name); the ids are only known to the host. */
    val waiting: List<Pair<String, String>> = emptyList(),
    /** The client id in each seat (the host only), for moving friends between seats. */
    val seatIds: List<String?> = List(4) { null },
    val target: Int = SpadesRules.DEFAULT_TARGET,
    val found: List<FoundTable> = emptyList(),
    val table: SpadesUiState? = null,
    val message: String? = null,
    /** The connection to the host dropped and the phone is trying again. */
    val reconnecting: Boolean = false,
)

/**
 * Spades with friends on the same Wi-Fi: hosting a table ([SpadesHostTable] behind a
 * [SpadesServer]) or joining one. The table screen drives it through [SpadesTableActions], like
 * the game against the computer.
 */
class SpadesFriendsViewModel(
    private val records: GameRecordStore,
    private val random: Random,
    /** Null where there is no Android network discovery (tests); friends can still type the address. */
    private val discovery: SpadesDiscovery?,
) : ViewModel(), SpadesTableActions {
    private val _state = MutableStateFlow(FriendsUi())
    val state: StateFlow<FriendsUi> = _state.asStateFlow()

    override var trickMillis: Long = SpadesViewModel.TRICK_MS
        private set
    private var thinkMillis: Long = SpadesViewModel.THINK_MS

    // Hosting
    private var host: SpadesHostTable? = null
    private var server: SpadesServer? = null
    private var hostWatch: Job? = null
    /** The port the host's table listens on, once open. */
    internal var hostPort: Int? = null
        private set

    // Joining
    private var link: SpadesConnection? = null
    private var joinJob: Job? = null
    private var target: Pair<String, Int>? = null
    private var myName = ""
    /** The picture this phone plays under (see [SpadesAvatar]); set before hosting or joining. */
    private var avatar = ""
    private var clientId = ""
    private var lastTable: SpadesMsg.Table? = null

    /** Whether a win was already counted for the game on the table. */
    private var counted = false

    fun open() {
        if (_state.value.step == FriendsStep.Off) _state.value = FriendsUi(step = FriendsStep.Choose)
    }

    /** Leaves the table (closing it for everyone when hosting) and goes back to the usual game. */
    fun close() {
        stopAll()
        _state.value = FriendsUi()
    }

    /** Leaves the table and goes back to choosing to host or join. */
    fun back() {
        stopAll()
        _state.value = FriendsUi(step = FriendsStep.Choose)
    }

    private fun stopAll() {
        host?.close()
        host = null
        hostWatch?.cancel()
        server?.stop()
        server = null
        joinJob?.cancel()
        link?.close(SpadesMsg.Leave)
        link = null
        lastTable = null
        discovery?.stop()
    }

    override fun onCleared() {
        stopAll()
    }

    fun setSpeed(thinkMillis: Long, trickMillis: Long) {
        this.thinkMillis = thinkMillis
        this.trickMillis = trickMillis
        host?.thinkMillis = thinkMillis
        host?.trickMillis = trickMillis
    }

    // ---------------------------------------------------------------------------------------------
    // Hosting
    // ---------------------------------------------------------------------------------------------

    /** Opens a table on this phone, named after [name], playing to [target] with [house] rules. */
    fun host(name: String, target: Int, house: SpadesHouseRules, cpu: CpuStyle) {
        stopAll()
        val hostName = name.trim().ifEmpty { "Host" }
        val srv = SpadesServer(viewModelScope, onMessage = { key, msg -> host?.onMessage(key, msg) }, onGone = { host?.onGone(it) })
        val table = SpadesHostTable(
            hostName, viewModelScope, random,
            send = { key, msg -> srv.send(key, msg) },
            drop = { srv.drop(it) },
            thinkMillis = thinkMillis,
            trickMillis = trickMillis,
        ).also {
            it.target = target
            it.house = house
            it.cpu = cpu
            it.hostAvatar = avatar
        }
        host = table
        server = srv
        counted = false
        _state.value = FriendsUi(step = FriendsStep.Hosting, isHost = true, hostName = hostName, mySeat = 0, target = target)
        hostWatch = viewModelScope.launch {
            launch {
                val port = orNullOnFailure { srv.start() } ?: run {
                    _state.value = FriendsUi(step = FriendsStep.Ended, message = "Couldn't open a table on this phone. Check that Wi-Fi or the hotspot is on.")
                    return@launch
                }
                hostPort = port
                val address = SpadesNet.localAddress()
                _state.update { it.copy(joinCode = address?.let { a -> SpadesNet.joinCode(a, port) }) }
                discovery?.advertise("$hostName's table", port)
            }
            table.view.collect { v -> showHost(v) }
        }
    }

    private fun showHost(v: SpadesHostTable.View) {
        val g = v.game
        _state.update { s ->
            s.copy(
                step = if (g != null) FriendsStep.Playing else FriendsStep.Hosting,
                seats = v.seats,
                waiting = v.waiting,
                seatIds = v.seatIds,
                table = g?.let { table(SpadesSeatView.forSeat(it, 0), v.seats, v.deal, canContinue = true, previous = s.table) },
            )
        }
        if (g == null) counted = false
        countWin()
    }

    fun seatFriend(seat: Int, clientId: String) = host?.seatFriend(seat, clientId)
    fun seatCpu(seat: Int) = host?.seatCpu(seat)
    fun clearSeat(seat: Int) = host?.clearSeat(seat)

    /** Sets this phone's picture, and shows it at the table if hosting or seated at one. */
    fun setAvatar(value: String) {
        if (value == avatar) return
        avatar = value
        host?.let { it.hostAvatar = value; it.refresh() }
        link?.takeIf { clientId.isNotEmpty() }?.send(SpadesMsg.Hello(SpadesWire.PROTOCOL, myName, clientId, value))
    }

    fun setRules(target: Int, house: SpadesHouseRules, cpu: CpuStyle) {
        val h = host ?: return
        if (h.started) return
        h.target = target
        h.house = house
        h.cpu = cpu
        _state.update { it.copy(target = target) }
    }

    fun start() {
        counted = false
        host?.start()
    }

    fun rematch() {
        counted = false
        host?.rematch()
    }

    /** The host takes everyone back to the lobby. */
    fun toLobby() = host?.toLobby()

    // ---------------------------------------------------------------------------------------------
    // Joining
    // ---------------------------------------------------------------------------------------------

    /** Looks for tables on the Wi-Fi. */
    fun find() {
        stopAll()
        _state.value = FriendsUi(step = FriendsStep.Finding)
        discovery?.browse { tables -> _state.update { if (it.step == FriendsStep.Finding) it.copy(found = tables) else it } }
    }

    fun join(table: FoundTable, name: String, clientId: String) = join(table.host, table.port, name, clientId)

    /** Joins by the address the host's screen shows; false if [code] isn't an address. */
    fun join(code: String, name: String, clientId: String): Boolean {
        val (h, p) = SpadesNet.parse(code) ?: return false
        join(h, p, name, clientId)
        return true
    }

    private fun join(address: String, port: Int, name: String, clientId: String) {
        discovery?.stopBrowsing()
        joinJob?.cancel()
        // Back at the same table, the game that ended there has been counted.
        if (target != address to port) counted = false
        target = address to port
        myName = name.trim().ifEmpty { "Friend" }
        this.clientId = clientId
        lastTable = null
        _state.value = FriendsUi(step = FriendsStep.Connecting)
        joinJob = viewModelScope.launch { connect(first = true) }
    }

    /** Connects (or reconnects) to the host; on a lost connection keeps trying for a while. */
    private suspend fun connect(first: Boolean) {
        val (address, port) = target ?: return
        val deadline = System.currentTimeMillis() + if (first) 0 else RECONNECT_MS
        while (true) {
            val connection = orNullOnFailure {
                SpadesNet.connect(address, port, viewModelScope, onMessage = ::onHostMessage, onClosed = ::onLost)
            }
            if (connection != null) {
                link = connection
                connection.send(SpadesMsg.Hello(SpadesWire.PROTOCOL, myName, clientId, avatar))
                return
            }
            if (System.currentTimeMillis() >= deadline) {
                end(if (first) "Couldn't reach the table. Check that you're on the same Wi-Fi (or the host's hotspot) and try again." else "Lost the connection to the table.")
                return
            }
            delay(RETRY_MS)
        }
    }

    private fun onLost() {
        link = null
        val s = _state.value
        if (s.step == FriendsStep.Ended || s.step == FriendsStep.Off || s.isHost) return
        _state.update { it.copy(reconnecting = true) }
        joinJob?.cancel()
        joinJob = viewModelScope.launch { connect(first = false) }
    }

    private fun end(message: String) {
        stopAll()
        _state.value = FriendsUi(step = FriendsStep.Ended, message = message)
    }

    private fun onHostMessage(msg: SpadesMsg) {
        when (msg) {
            is SpadesMsg.Rejected -> end(msg.reason)
            is SpadesMsg.Closed -> end(msg.reason)
            is SpadesMsg.Lobby -> {
                lastTable = null
                counted = false
                _state.update {
                    it.copy(
                        step = FriendsStep.Waiting,
                        seats = msg.seats,
                        mySeat = msg.yourSeat,
                        waiting = msg.waiting.map { n -> "" to n },
                        target = msg.target,
                        hostName = (msg.seats[0] as? Seat.Friend)?.name.orEmpty(),
                        table = null,
                        reconnecting = false,
                    )
                }
            }
            is SpadesMsg.Table -> {
                lastTable = msg
                _state.update {
                    it.copy(
                        step = FriendsStep.Playing,
                        hostName = msg.hostName,
                        table = table(msg.game, msg.players, msg.deal, canContinue = false, previous = it.table),
                        reconnecting = false,
                    )
                }
                countWin()
            }
            else -> Unit
        }
    }

    // ---------------------------------------------------------------------------------------------
    // The table
    // ---------------------------------------------------------------------------------------------

    private fun table(game: SpadesState, seats: List<Seat>, deal: Int, canContinue: Boolean, previous: SpadesUiState?): SpadesUiState =
        SpadesUiState(
            game = game,
            wins = previous?.wins,
            deal = deal,
            players = SpadesWire.players(seats),
            inLobby = false,
            canUndo = false,
            withFriends = true,
            canContinue = canContinue,
        )

    /** Adds a win to the game records once, when the game ends with this phone's team ahead. */
    private fun countWin() {
        val t = _state.value.table ?: return
        // A game going on is a new one: after a rematch, too.
        if (t.game.phase != SpadesPhase.GameOver) counted = false
        if (counted || t.game.phase != SpadesPhase.GameOver) return
        counted = true
        if (t.game.winner != 0) return
        val game = t.game
        viewModelScope.launch {
            val wins = records.increment(SpadesGame.ID)
            _state.update { s -> if (s.table?.game == game) s.copy(table = s.table.copy(wins = wins)) else s }
        }
    }

    override fun bid(value: Int) {
        host?.let { return it.bid(value) }
        val g = _state.value.table?.game ?: return
        if (SpadesRules.bid(g, 0, value) !== g) link?.send(SpadesMsg.Bid(value))
    }

    override fun play(card: Card) {
        host?.let { return it.play(card) }
        val g = _state.value.table?.game ?: return
        if (SpadesRules.play(g, 0, card) !== g) link?.send(SpadesMsg.Play(card))
    }

    override fun undo() = Unit

    override fun nextHand() {
        host?.nextHand()
    }

    companion object {
        const val RETRY_MS = 2_000L
        /** How long a phone keeps trying to get back to the table. */
        const val RECONNECT_MS = 90_000L
    }
}
