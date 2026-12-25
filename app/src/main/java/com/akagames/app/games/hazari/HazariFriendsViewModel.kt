package com.akagames.app.games.hazari

import androidx.lifecycle.viewModelScope
import com.akagames.app.data.GameRecordStore
import com.akagames.app.games.lan.orNullOnFailure
import com.akagames.app.games.spades.FoundTable
import com.akagames.app.games.spades.Seat
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlin.random.Random

/** The steps of playing Hazari with friends. */
enum class FriendsStep {
    /** Not playing with friends: Hazari's usual pages. */
    Off,
    /** Create a room or join one. */
    Menu,
    /** The host's lobby: friends join while the host waits. */
    Hosting,
    /** Looking for rooms nearby, or typing a room code. */
    Joining,
    Connecting,
    /** In a friend's room, waiting for the host to start. */
    Waiting,
    Playing,
    /** The room closed or couldn't be joined; [FriendsUi.problem] says why. */
    Ended,
}

/** Why a room ended or couldn't be joined (the screen says it in the chosen language). */
enum class FriendsProblem { NoNetwork, CantHost, CantReach, Lost, Closed, Full, Started, Version, Bad, BadCode }

/** Everything the friends pages show. [seats] are the room's real seats (the host is 0). */
data class FriendsUi(
    val step: FriendsStep = FriendsStep.Off,
    val isHost: Boolean = false,
    val hostName: String = "",
    /** What friends type to join; null until the room is open (or without a Wi-Fi address). */
    val roomCode: String? = null,
    /** The host's full address, for networks where the short code can't work. */
    val address: String? = null,
    val seats: List<Seat> = List(4) { Seat.Empty },
    val mySeat: Int? = null,
    val target: Int = HazariRules.DEFAULT_TARGET,
    /** The room's house rules, from the host. */
    val rules: HazariRuleSet = HazariRuleSet.STANDARD,
    val found: List<FoundTable> = emptyList(),
    val problem: FriendsProblem? = null,
    /** The connection to the host dropped and this phone is trying again. */
    val reconnecting: Boolean = false,
)

/**
 * Hazari with friends on the same Wi-Fi (or one phone's hotspot): hosting a room ([HazariHost]
 * behind a [HazariServer]) or joining one. There is no internet server; this is all on the local
 * network. The table screen drives it through [HazariActions], like a game against the computer.
 */
class HazariFriendsViewModel(
    private val records: GameRecordStore,
    private val random: Random,
    /** Null where there is no Android network discovery (tests); friends can still type the code. */
    private val discovery: HazariDiscovery?,
    compute: CoroutineDispatcher = Dispatchers.Default,
    /** This phone's address on the Wi-Fi; replaceable in tests. */
    private val localAddress: () -> String? = HazariNet::localAddress,
) : HazariSeatModel(compute) {
    private val _friends = MutableStateFlow(FriendsUi())
    val friends: StateFlow<FriendsUi> = _friends.asStateFlow()

    private var timing = HazariTiming()

    // Hosting
    private var host: HazariHost? = null
    private var server: HazariServer? = null
    private var hostWatch: Job? = null
    internal var hostPort: Int? = null
        private set

    // Joining
    private var link: HazariConnection? = null
    private var joinJob: Job? = null
    private var destination: Pair<String, Int>? = null
    private var myName = ""
    private var avatar = ""
    private var clientId = ""

    /** The finished match a win was already counted for. */
    private var counted: HazariState? = null

    val isHost get() = host != null

    fun open() {
        if (_friends.value.step == FriendsStep.Off) _friends.value = FriendsUi(step = FriendsStep.Menu)
    }

    /** Leaves the room (closing it for everyone when hosting) and goes back to Hazari's home page. */
    fun close() {
        stopAll()
        _friends.value = FriendsUi()
    }

    /** Leaves the room and goes back to choosing to create or join one. */
    fun back() {
        stopAll()
        _friends.value = FriendsUi(step = FriendsStep.Menu)
    }

    private fun stopAll() {
        host?.close()
        host = null
        hostWatch?.cancel()
        server?.stop()
        server = null
        hostPort = null
        joinJob?.cancel()
        link?.close(HazariMsg.Leave)
        link = null
        discovery?.stop()
        counted = null
        forgetDraft()
        _ui.value = HazariUiState()
    }

    override fun onCleared() {
        stopAll()
        super.onCleared()
    }

    fun setTiming(t: HazariTiming) {
        timing = t
        host?.timing = t
    }

    // ---------------------------------------------------------------------------------------------
    // Hosting
    // ---------------------------------------------------------------------------------------------

    /** Opens a room on this phone. */
    fun host(name: String, avatar: String, target: Int, level: HazariLevel, arrangeSeconds: Int, rules: HazariRuleSet = HazariRuleSet.STANDARD) {
        stopAll()
        this.avatar = avatar
        val srv = HazariServer(viewModelScope, onMessage = { key, msg -> host?.onMessage(key, msg) }, onGone = { host?.onGone(it) })
        val room = HazariHost(
            name, viewModelScope, random,
            send = { key, msg -> srv.send(key, msg) },
            drop = { srv.drop(it) },
            timing = timing,
            compute = compute,
        ).also {
            it.target = target
            it.level = level
            it.arrangeSeconds = arrangeSeconds
            it.rules = rules
            it.hostAvatar = avatar
        }
        host = room
        server = srv
        _friends.value = FriendsUi(step = FriendsStep.Hosting, isHost = true, hostName = room.hostName, mySeat = 0, target = target, rules = rules, seats = room.seats())
        hostWatch = viewModelScope.launch {
            launch {
                val port = orNullOnFailure { srv.start() } ?: run {
                    end(FriendsProblem.CantHost)
                    return@launch
                }
                hostPort = port
                val address = localAddress()
                if (address == null) {
                    _friends.update { it.copy(problem = FriendsProblem.NoNetwork) }
                } else {
                    _friends.update { it.copy(roomCode = HazariNet.roomCode(address, port), address = "$address:$port", problem = null) }
                }
                discovery?.advertise(room.hostName, port)
            }
            room.view.collect { v -> showHost(v) }
        }
    }

    private fun showHost(v: HazariHost.View) {
        val g = v.game
        _friends.update { it.copy(step = if (g != null) FriendsStep.Playing else FriendsStep.Hosting, seats = v.seats) }
        if (g != null) discovery?.stopAdvertising()
        showGame(g?.let { HazariView.forSeat(it, 0) }, change = { it.copy(seats = HazariWire.seatsForTable(v.seats), withFriends = true, canDeal = true) })
        countWin()
    }

    /** Gives [seat] to the computer (sending away the friend there), before the game starts. */
    fun seatCpu(seat: Int) {
        host?.seatCpu(seat)
    }

    fun startGame() {
        host?.start()
    }

    fun rematch() {
        counted = null
        host?.rematch()
    }

    // ---------------------------------------------------------------------------------------------
    // Joining
    // ---------------------------------------------------------------------------------------------

    /** Shows the join page and looks for rooms nearby. */
    fun browse() {
        stopAll()
        _friends.value = FriendsUi(step = FriendsStep.Joining)
        discovery?.browse { rooms -> _friends.update { if (it.step == FriendsStep.Joining) it.copy(found = rooms) else it } }
    }

    fun join(room: FoundTable, name: String, avatar: String, clientId: String) = join(room.host, room.port, name, avatar, clientId)

    /** Joins by the room code (or address) the host's screen shows; false if [code] can't be used. */
    fun join(code: String, name: String, avatar: String, clientId: String): Boolean {
        val own = localAddress()
        val target = HazariNet.parse(code, own)
        if (target == null) {
            val problem = if (own == null && code.trim().all { it.isDigit() }) FriendsProblem.NoNetwork else FriendsProblem.BadCode
            _friends.update { it.copy(problem = problem) }
            return false
        }
        join(target.first, target.second, name, avatar, clientId)
        return true
    }

    private fun join(address: String, port: Int, name: String, avatar: String, clientId: String) {
        discovery?.stopBrowsing()
        joinJob?.cancel()
        destination = address to port
        myName = name.trim().take(HazariSettings.MAX_NAME).ifEmpty { "Friend" }
        this.avatar = avatar
        this.clientId = clientId
        counted = null
        _friends.value = FriendsUi(step = FriendsStep.Connecting)
        joinJob = viewModelScope.launch { connect(first = true) }
    }

    /** Connects (or reconnects) to the host; after a lost connection keeps trying for a while. */
    private suspend fun connect(first: Boolean) {
        val (address, port) = destination ?: return
        val deadline = System.currentTimeMillis() + if (first) 0 else RECONNECT_MS
        while (true) {
            val connection = orNullOnFailure {
                HazariNet.connect(address, port, viewModelScope, onMessage = ::onHostMessage, onClosed = ::onLost)
            }
            if (connection != null) {
                link = connection
                connection.send(HazariMsg.Hello(HazariWire.PROTOCOL, myName, clientId, avatar))
                return
            }
            if (System.currentTimeMillis() >= deadline) {
                end(if (first) FriendsProblem.CantReach else FriendsProblem.Lost)
                return
            }
            delay(RETRY_MS)
        }
    }

    private fun onLost() {
        link = null
        val s = _friends.value
        if (s.step == FriendsStep.Ended || s.step == FriendsStep.Off || s.isHost) return
        _friends.update { it.copy(reconnecting = true) }
        joinJob?.cancel()
        joinJob = viewModelScope.launch { connect(first = false) }
    }

    private fun end(problem: FriendsProblem) {
        stopAll()
        _friends.value = FriendsUi(step = FriendsStep.Ended, problem = problem)
    }

    /** Handles a message from the host (exposed for tests). */
    internal fun onHostMessage(msg: HazariMsg) {
        when (msg) {
            is HazariMsg.Rejected -> end(
                when (msg.reason) {
                    HazariMsg.Reason.Version -> FriendsProblem.Version
                    HazariMsg.Reason.Full -> FriendsProblem.Full
                    HazariMsg.Reason.Started -> FriendsProblem.Started
                    HazariMsg.Reason.Bad -> FriendsProblem.Bad
                },
            )
            HazariMsg.Closed -> end(FriendsProblem.Closed)
            is HazariMsg.Lobby -> {
                _friends.update {
                    it.copy(
                        step = FriendsStep.Waiting,
                        seats = msg.seats,
                        mySeat = msg.yourSeat,
                        target = msg.target,
                        rules = msg.rules,
                        hostName = msg.hostName,
                        reconnecting = false,
                    )
                }
                showGame(null)
            }
            is HazariMsg.Table -> {
                _friends.update { it.copy(step = FriendsStep.Playing, hostName = msg.hostName, reconnecting = false) }
                showGame(msg.game, change = { it.copy(seats = HazariWire.seatsForTable(msg.seats), withFriends = true, canDeal = false) })
                countWin()
            }
            else -> Unit
        }
    }

    /** Adds a win to the game records once, when a match ends with this phone among the winners. */
    private fun countWin() {
        val g = _ui.value.game ?: return
        if (g.phase != HazariPhase.MatchOver) {
            counted = null
            return
        }
        if (counted != null) return
        counted = g
        if (HazariRules.YOU !in g.winners) return
        viewModelScope.launch {
            val wins = records.increment(HazariGame.ID)
            _ui.update { it.copy(wins = wins) }
        }
    }

    // ---------------------------------------------------------------------------------------------
    // Moves
    // ---------------------------------------------------------------------------------------------

    override fun submitLock(arrangement: HazariArrangement) {
        host?.let { it.lock(arrangement); return }
        val g = _ui.value.game ?: return
        if (g.phase == HazariPhase.Arranging && !g.locked[0] && HazariArrangements.isValid(g.hands[0], arrangement, g.rules)) {
            link?.send(HazariMsg.Lock(arrangement))
        }
    }

    override fun submitPlay() {
        host?.let { it.play(); return }
        val g = _ui.value.game ?: return
        if (HazariRules.canPlay(g, 0)) link?.send(HazariMsg.Play)
    }

    override fun submitNextDeal() {
        host?.nextDeal()
    }

    companion object {
        const val RETRY_MS = 2_000L
        /** How long a phone keeps trying to get back into the room. */
        const val RECONNECT_MS = 90_000L
    }
}
