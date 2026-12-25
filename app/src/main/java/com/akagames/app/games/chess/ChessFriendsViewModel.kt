package com.akagames.app.games.chess

import android.os.SystemClock
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.akagames.app.data.GameRecordStore
import com.akagames.app.games.lan.orNullOnFailure
import com.akagames.app.games.spades.FoundTable
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlin.random.Random

/** The steps of playing with a friend, as in the app's other games. */
enum class ChessFriendsStep { Menu, Hosting, Joining, Connecting, Waiting, Playing, Ended }

enum class ChessProblem(val text: String) {
    NoNetwork("This phone isn't on a Wi-Fi network or hotspot. Connect both phones to the same one, then try again."),
    CantHost("The room couldn't be opened on this phone. Please try again."),
    CantReach("Couldn't reach that room. Check that both phones are on the same Wi-Fi and the room is still open."),
    Lost("The connection to the room was lost. If the room is still open, join it again with the same code: your game is waiting there."),
    Closed("The host closed the room."),
    Full("Somebody else is already in that room."),
    Started("A game has already started in that room."),
    Version("The two phones have different versions of AKAgames. Update both, then try again."),
    Bad("The room didn't accept this phone."),
    BadCode("That isn't a room code. It has five digits and is on the host's screen."),
}

data class ChessFriendsUi(
    val step: ChessFriendsStep = ChessFriendsStep.Menu,
    val isHost: Boolean = false,
    val me: ChessPerson = ChessPerson(""),
    /** The other player, once there is one. */
    val rival: ChessPerson? = null,
    /** What the friend types to join; null until the room is open. */
    val code: String? = null,
    val address: String? = null,
    val time: ChessTime = ChessTime.None,
    val found: List<FoundTable> = emptyList(),
    val problem: ChessProblem? = null,
    val reconnecting: Boolean = false,
    val table: ChessTableUi = ChessTableUi(),
    val drawBy: ChessSide? = null,
    /** The guest has asked for another game. */
    val wantsMore: Boolean = false,
    /** The other phone has left for good; what is on the board stays. */
    val rivalLeft: Boolean = false,
    /** When the friend's phone was lost, by this phone's clock (host only). */
    val awaySince: Long? = null,
)

/**
 * Chess with a friend on the same Wi-Fi or one phone's hotspot: hosting a [ChessRoom] or joining one.
 * There is no internet server; the host's phone is the referee, as in the app's other games.
 */
class ChessFriendsViewModel(
    private val records: GameRecordStore,
    private val archive: ChessArchive,
    private val random: Random,
    /** Null where there is no network discovery (tests); friends can still type the code. */
    private val discovery: ChessDiscovery?,
    private val now: () -> Long = SystemClock::elapsedRealtime,
    private val date: () -> Long = System::currentTimeMillis,
    private val localAddress: () -> String? = ChessNet::localAddress,
) : ViewModel() {
    private val _ui = MutableStateFlow(ChessFriendsUi())
    val ui: StateFlow<ChessFriendsUi> = _ui.asStateFlow()

    private var room: ChessRoom? = null
    private var server: ChessServer? = null
    private var hosting: Job? = null
    internal var hostPort: Int? = null
        private set

    internal var link: ChessConnection? = null
        private set
    private var joining: Job? = null
    private var destination: Pair<String, Int>? = null
    private var hello = ChessMsg.Hello(ChessWire.PROTOCOL, "", "")

    /** A guest's own move, shown at once and on its way to the host until the host's word arrives. */
    private var pending: ChessMsg.Move? = null
    private var last: ChessState? = null
    private var counted: Long? = null

    /** Leaves the room, closing it when hosting, and goes back to creating or joining one. */
    fun back() {
        stopAll()
        _ui.value = ChessFriendsUi()
    }

    private fun stopAll() {
        room?.close()
        // The host's own result, if closing the room gave the game up.
        room?.view?.value?.state?.let(::count)
        room = null
        hosting?.cancel()
        server?.stop(); server = null
        hostPort = null
        joining?.cancel()
        // A guest who walks away gives the game up too; the host will say so, but nobody will be listening.
        last?.takeIf { link != null && !it.game.isOver }?.let { s -> count(s.copy(game = s.game.finish(EndReason.Abandoned, s.hostSide), millis = date() - s.startedAt)) }
        link?.close(ChessMsg.Leave); link = null
        discovery?.stop()
        pending = null
        last = null
    }

    override fun onCleared() = stopAll()

    private fun end(problem: ChessProblem) {
        link = null
        stopAll()
        _ui.value = ChessFriendsUi(step = ChessFriendsStep.Ended, problem = problem)
    }

    // ---------------------------------------------------------------------------------------------
    // Hosting
    // ---------------------------------------------------------------------------------------------

    fun host(name: String, avatar: String, time: ChessTime) {
        stopAll()
        val srv = ChessServer(viewModelScope, onMessage = { key, msg -> room?.onMessage(key, msg) }, onGone = { room?.onGone(it) })
        val r = ChessRoom(name, avatar, time, random, now, date, send = { k, m -> srv.send(k, m) }, drop = { srv.drop(it) })
        room = r
        server = srv
        _ui.value = ChessFriendsUi(ChessFriendsStep.Hosting, isHost = true, me = r.view.value.host, time = time)
        hosting = viewModelScope.launch {
            launch {
                val port = orNullOnFailure { srv.start() } ?: run { end(ChessProblem.CantHost); return@launch }
                hostPort = port
                val address = localAddress()
                _ui.update {
                    if (address == null) it.copy(problem = ChessProblem.NoNetwork)
                    else it.copy(code = ChessNet.roomCode(address, port), address = "$address:$port", problem = null)
                }
                discovery?.advertise(r.view.value.host.name, port)
            }
            launch { while (true) { delay(TICK_MS); r.tick() } }
            r.view.collect { v ->
                if (v.state != null) discovery?.stopAdvertising()
                v.state?.let(::count)
                _ui.update {
                    it.copy(
                        step = if (v.state != null) ChessFriendsStep.Playing else ChessFriendsStep.Hosting,
                        rival = v.guest, awaySince = v.awaySince, table = v.state?.let { s -> table(s, s.hostSide, s.game) } ?: it.table,
                        drawBy = v.state?.drawBy, wantsMore = v.state?.guestWantsMore == true, rivalLeft = v.guestLeft || v.state?.game?.end?.reason == EndReason.Abandoned && v.guest?.connected == false,
                    )
                }
            }
        }
    }

    private fun table(s: ChessState, side: ChessSide, game: ChessGame) =
        ChessTableUi(s.number, game, side, s.time, s.clock, startedAt = s.startedAt, millis = s.millis)

    /** Starts the first game, or the next one when a game is over. The host's to do. */
    fun start() { room?.start() }

    // ---------------------------------------------------------------------------------------------
    // Playing
    // ---------------------------------------------------------------------------------------------

    fun move(move: ChessMove): Boolean {
        room?.let { return it.move(true, move) }
        val t = _ui.value.table
        val c = link ?: return false
        if (_ui.value.reconnecting || pending != null || !t.canMove) return false
        val next = t.game.play(move) ?: return false
        val msg = ChessMsg.Move(t.number, t.game.plies, move)
        pending = msg
        c.send(msg)
        // The host decides how it ended, if it did.
        _ui.update { it.copy(table = t.copy(game = next, clock = t.clock?.run(next.turn, now()))) }
        return true
    }

    fun resign() { room?.resign(true) ?: link?.send(ChessMsg.Resign(_ui.value.table.number)) }
    fun offerDraw() { room?.offerDraw(true) ?: link?.send(ChessMsg.OfferDraw(_ui.value.table.number, _ui.value.table.game.plies)) }
    fun answerDraw(yes: Boolean) { room?.answerDraw(true, yes) ?: link?.send(ChessMsg.AnswerDraw(_ui.value.table.number, yes)) }

    /** The host starts the next game; the guest asks for one. */
    fun again() { room?.start() ?: link?.send(ChessMsg.Again(_ui.value.table.number)) }

    /** The host takes the win from a friend who doesn't come back. */
    fun claim() { room?.claim() }

    /** Each phone keeps its own statistics, and counts a game once. */
    private fun count(s: ChessState) {
        val end = s.game.end ?: return
        if (counted == s.startedAt) return
        counted = s.startedAt
        val u = _ui.value
        val rival = u.rival?.name ?: return
        val r = ChessRecord(s.startedAt, if (u.isHost) s.hostSide else s.hostSide.other, u.me.name, rival, null, s.time, end, s.game.uci(), s.millis)
        // Outlives this screen, for a game that ends because someone left it.
        keep { archive.add(r) }
    }

    /** Where results are written; the app gives a scope that outlives the screen. */
    var keep: (suspend () -> Unit) -> Unit = { job -> viewModelScope.launch { job() } }

    // ---------------------------------------------------------------------------------------------
    // Joining
    // ---------------------------------------------------------------------------------------------

    fun browse() {
        stopAll()
        _ui.value = ChessFriendsUi(step = ChessFriendsStep.Joining)
        discovery?.browse { rooms -> _ui.update { if (it.step == ChessFriendsStep.Joining) it.copy(found = rooms) else it } }
    }

    fun join(found: FoundTable, name: String, avatar: String, clientId: String) = join(found.host, found.port, name, avatar, clientId)

    /** Joins by the code (or address) on the host's screen; false if [code] can't be one. */
    fun join(code: String, name: String, avatar: String, clientId: String): Boolean {
        val own = localAddress()
        val to = ChessNet.parse(code, own)
        if (to == null) {
            val problem = if (own == null && code.trim().all { it.isDigit() }) ChessProblem.NoNetwork else ChessProblem.BadCode
            _ui.update { it.copy(problem = problem) }
            return false
        }
        join(to.first, to.second, name, avatar, clientId)
        return true
    }

    private fun join(address: String, port: Int, name: String, avatar: String, clientId: String) {
        stopAll()
        destination = address to port
        val shown = name.trim().take(ChessSettings.MAX_NAME).ifEmpty { "Friend" }
        hello = ChessMsg.Hello(ChessWire.PROTOCOL, shown, clientId, avatar)
        _ui.value = ChessFriendsUi(step = ChessFriendsStep.Connecting, me = ChessPerson(shown, avatar))
        joining = viewModelScope.launch { connect(first = true) }
    }

    private suspend fun connect(first: Boolean) {
        val (address, port) = destination ?: return
        val deadline = now() + if (first) 0 else RECONNECT_MS
        while (true) {
            // A line of its own: a message from a connection given up on must not count.
            var mine: ChessConnection? = null
            val c = orNullOnFailure {
                ChessNet.connect(address, port, viewModelScope, onMessage = { if (mine == null || link === mine) onHostMessage(it) }, onClosed = { if (mine == null || link === mine) onLost() })
            }
            if (c != null) {
                mine = c
                link = c
                c.send(hello)
                return
            }
            if (now() >= deadline) return end(if (first) ChessProblem.CantReach else ChessProblem.Lost)
            delay(RETRY_MS)
        }
    }

    private fun onLost() {
        link = null
        val u = _ui.value
        if (u.isHost || u.rivalLeft || u.step !in setOf(ChessFriendsStep.Connecting, ChessFriendsStep.Waiting, ChessFriendsStep.Playing)) return
        // Time stands still until the host is back, as it does over there.
        _ui.update { it.copy(reconnecting = true, table = it.table.copy(clock = it.table.clock?.stop(now()))) }
        joining?.cancel()
        joining = viewModelScope.launch { connect(first = false) }
    }

    private fun onHostMessage(msg: ChessMsg) {
        when (msg) {
            is ChessMsg.Rejected -> end(
                when (msg.reason) {
                    ChessMsg.Reason.Version -> ChessProblem.Version
                    ChessMsg.Reason.Full -> ChessProblem.Full
                    ChessMsg.Reason.Started -> ChessProblem.Started
                    ChessMsg.Reason.Bad -> ChessProblem.Bad
                },
            )
            ChessMsg.Closed ->
                // A finished game stays on the screen; otherwise there is nothing left to show.
                if (last?.game?.isOver == true) {
                    link?.close(); link = null
                    _ui.update { it.copy(rivalLeft = true, reconnecting = false) }
                } else end(ChessProblem.Closed)
            is ChessMsg.Lobby -> _ui.update {
                it.copy(
                    step = if (it.step == ChessFriendsStep.Playing) it.step else ChessFriendsStep.Waiting,
                    me = msg.guest, rival = msg.host, time = msg.time,
                    // In a game it is over only once the game itself has arrived; see [heard].
                    reconnecting = it.step == ChessFriendsStep.Playing && it.reconnecting,
                )
            }
            is ChessMsg.State -> heard(msg)
            else -> Unit
        }
    }

    private fun heard(msg: ChessMsg.State) {
        val s = msg.state
        val before = _ui.value
        val mine = pending
        last = s
        val open = mine != null && !msg.refused && !s.game.isOver && s.number == mine.number && s.game.plies == mine.ply
        if (!open) pending = null
        // Our move was lost with the old connection: send it again. The host tells doubles apart.
        if (open && before.reconnecting) link?.send(mine!!)
        // The host sends time left; from here it counts down on this phone.
        val clock = s.clock?.let { c -> if (c.running != null) c.copy(since = now()) else c }
        val table = table(s.copy(clock = clock), s.hostSide.other, if (open) s.game.play(mine!!.move) ?: s.game else s.game)
        _ui.update {
            it.copy(step = ChessFriendsStep.Playing, table = table, drawBy = s.drawBy, wantsMore = s.guestWantsMore, reconnecting = false, time = s.time)
        }
        count(s)
    }

    init {
        viewModelScope.launch { records.markPlayed(ChessClub.ID) }
    }

    companion object {
        const val TICK_MS = 100L
        const val RETRY_MS = 2_000L
        const val RECONNECT_MS = 90_000L
    }
}
