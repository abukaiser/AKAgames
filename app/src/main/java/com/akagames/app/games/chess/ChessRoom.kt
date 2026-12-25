package com.akagames.app.games.chess

import com.akagames.app.games.spades.SpadesAvatar
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlin.random.Random

/**
 * The room a host runs for a friend on the same Wi-Fi. The host's phone is the referee: it alone keeps the
 * game and the clocks, checks every move, and tells the friend's phone how things stand after each change.
 * A friend who drops out finds the game as it was; the clocks stand still until they are back.
 *
 * Nothing here touches the network, so it can be tested: [send] delivers a message to one phone and
 * [drop] closes its connection.
 */
class ChessRoom(
    hostName: String,
    private val hostAvatar: String,
    val time: ChessTime,
    private val random: Random,
    private val now: () -> Long,
    private val date: () -> Long,
    private val send: (key: Int, msg: ChessMsg) -> Unit,
    private val drop: (key: Int) -> Unit = {},
) {
    private data class Guest(val clientId: String, val person: ChessPerson, val key: Int?)

    /** [awaySince] is when the friend's phone was lost, by [now]. */
    data class View(
        val host: ChessPerson,
        val guest: ChessPerson?,
        val state: ChessState?,
        val awaySince: Long? = null,
        /** The friend said goodbye (rather than losing the connection) and can't come back to this room. */
        val guestLeft: Boolean = false,
    )

    private val host = ChessPerson(hostName.trim().ifEmpty { "Host" }, hostAvatar)
    private var guest: Guest? = null
    private var state: ChessState? = null
    private var awaySince: Long? = null
    private var since = 0L

    /** The number of moves at each side's last draw offer: one offer a move is enough. */
    private val offeredAt = mutableMapOf<ChessSide, Int>()

    private val _view = MutableStateFlow(View(host, null, null))
    val view: StateFlow<View> = _view.asStateFlow()

    private fun sideOf(isHost: Boolean) = state!!.hostSide.let { if (isHost) it else it.other }
    private val playing get() = state?.game?.isOver == false

    private fun publish(refused: Boolean = false) {
        val s = state
        _view.value = View(host, guest?.person, s, awaySince, guestLeft = guest?.clientId?.isEmpty() == true)
        val key = guest?.key ?: return
        if (s != null) send(key, ChessMsg.State(s.copy(clock = s.clock?.let { c -> c.stop(now()).copy(running = c.running) }), refused))
    }

    private fun lobby() { guest?.let { g -> g.key?.let { send(it, ChessMsg.Lobby(host, g.person, time)) } } }

    // ---------------------------------------------------------------------------------------------
    // From the friend's phone
    // ---------------------------------------------------------------------------------------------

    fun onMessage(key: Int, msg: ChessMsg) {
        if (msg is ChessMsg.Hello) return hello(key, msg)
        // Anyone else has no say, nor has an old connection of the friend's.
        if (guest?.key != key) return
        if (msg == ChessMsg.Leave) return left()
        val s = state ?: return
        val number = when (msg) {
            is ChessMsg.Move -> msg.number
            is ChessMsg.Resign -> msg.number
            is ChessMsg.OfferDraw -> msg.number
            is ChessMsg.AnswerDraw -> msg.number
            is ChessMsg.Again -> msg.number
            else -> return
        }
        val done = number == s.number && when (msg) {
            // A move sent twice, or for a position that is gone, has the wrong count.
            is ChessMsg.Move -> msg.ply == s.game.plies && move(false, msg.move)
            is ChessMsg.Resign -> resign(false)
            is ChessMsg.OfferDraw -> msg.ply == s.game.plies && offerDraw(false)
            is ChessMsg.AnswerDraw -> answerDraw(false, msg.yes)
            is ChessMsg.Again -> s.game.isOver.also { if (it) { state = s.copy(guestWantsMore = true); publish() } }
            else -> false
        }
        // Not allowed, or too late: put that phone right.
        if (!done) publish(refused = true)
    }

    /** The connection ended without a goodbye: the friend keeps the place for when they come back. */
    fun onGone(key: Int) {
        val g = guest?.takeIf { it.key == key } ?: return
        if (state == null) { guest = null; return publish() }
        guest = g.copy(person = g.person.copy(connected = false), key = null)
        awaySince = now()
        if (playing) state = state!!.let { it.copy(clock = it.clock?.stop(now())) }
        publish()
    }

    private fun hello(key: Int, msg: ChessMsg.Hello) {
        fun reject(why: ChessMsg.Reason) { send(key, ChessMsg.Rejected(why)); drop(key) }
        if (msg.version != ChessWire.PROTOCOL) return reject(ChessMsg.Reason.Version)
        if (msg.clientId.isBlank()) return reject(ChessMsg.Reason.Bad)
        val known = guest
        if (known != null && known.clientId != msg.clientId) return reject(if (state != null) ChessMsg.Reason.Started else ChessMsg.Reason.Full)
        if (known == null && state != null) return reject(ChessMsg.Reason.Started)
        known?.key?.takeIf { it != key }?.let(drop)
        val name = msg.name.trim().take(ChessSettings.MAX_NAME).ifEmpty { "Friend" }
        guest = Guest(msg.clientId, ChessPerson(name, SpadesAvatar.clean(msg.avatar)), key)
        awaySince = null
        if (playing) state = state!!.let { it.copy(clock = it.clock?.run(it.game.turn, now())) }
        lobby()
        publish()
    }

    private fun left() {
        val key = guest?.key
        if (playing) finish(state!!.game.finish(EndReason.Abandoned, sideOf(true)))
        guest = if (state == null) null else guest?.let { it.copy(person = it.person.copy(connected = false), key = null, clientId = "") }
        key?.let(drop)
        publish()
    }

    // ---------------------------------------------------------------------------------------------
    // The game, for either player. Each returns whether it was allowed.
    // ---------------------------------------------------------------------------------------------

    /** Starts the first game with the colours drawn by lot, or another with them changed over. */
    fun start(): Boolean {
        val s = state
        if (guest?.key == null || playing) return false
        val side = s?.hostSide?.other ?: if (random.nextBoolean()) ChessSide.White else ChessSide.Black
        offeredAt.clear()
        since = now()
        state = ChessState((s?.number ?: 0) + 1, ChessGame.from(), side, time, ChessClock.of(time)?.run(ChessSide.White, now()), null, false, date(), 0)
        publish()
        return true
    }

    fun move(byHost: Boolean, move: ChessMove): Boolean {
        tick()
        val s = state ?: return false
        if (s.game.isOver || s.game.turn != sideOf(byHost) || awaySince != null) return false
        val next = s.game.play(move) ?: return false
        // Moving instead of answering turns a draw offer down; your own offer stays open for the answer.
        val draw = s.drawBy.takeIf { it == sideOf(byHost) }
        if (next.isOver) return finish(next)
        state = s.copy(game = next, clock = s.clock?.run(next.turn, now()), drawBy = draw)
        publish()
        return true
    }

    fun resign(byHost: Boolean): Boolean = playing && finish(state!!.game.finish(EndReason.Resignation, sideOf(!byHost)))

    fun offerDraw(byHost: Boolean): Boolean {
        val s = state ?: return false
        val side = sideOf(byHost)
        if (s.game.isOver || s.drawBy == side || offeredAt[side] == s.game.plies) return false
        // Both have offered: that is an agreement.
        if (s.drawBy != null) return answerDraw(byHost, true)
        offeredAt[side] = s.game.plies
        state = s.copy(drawBy = side)
        publish()
        return true
    }

    fun answerDraw(byHost: Boolean, yes: Boolean): Boolean {
        val s = state ?: return false
        if (s.game.isOver || s.drawBy != sideOf(!byHost)) return false
        if (yes) return finish(s.game.finish(EndReason.Agreement, null))
        state = s.copy(drawBy = null)
        publish()
        return true
    }

    /** The host takes the win when the friend has been gone for [CLAIM_MS]. */
    fun claim(): Boolean {
        val gone = awaySince ?: return false
        return playing && now() - gone >= CLAIM_MS && finish(state!!.game.finish(EndReason.Abandoned, sideOf(true)))
    }

    /** Looks whether a clock has run out. Called several times a second. */
    fun tick() {
        val s = state ?: return
        val side = s.clock?.running ?: return
        if (!s.game.isOver && s.clock.left(side, now()) <= 0) finish(s.game.flag(side))
    }

    private fun finish(game: ChessGame): Boolean {
        state = state!!.let { it.copy(game = game, clock = it.clock?.stop(now()), drawBy = null, millis = now() - since) }
        publish()
        return true
    }

    /** Ends the room. Leaving in the middle of a game gives it up. */
    fun close() {
        if (playing) finish(state!!.game.finish(EndReason.Abandoned, sideOf(false)))
        guest?.key?.let { send(it, ChessMsg.Closed); drop(it) }
        guest = null
    }

    companion object {
        /** How long the friend has to come back before the host may take the win. */
        const val CLAIM_MS = 60_000L
    }
}
