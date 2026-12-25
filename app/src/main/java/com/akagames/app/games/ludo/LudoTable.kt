package com.akagames.app.games.ludo

import com.akagames.app.games.spades.Player
import com.akagames.app.games.spades.SpadesPlayers
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.channels.BufferOverflow
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import kotlin.random.Random

/** Who plays a seat, as this phone sees it: someone holding it, its computer, or another phone. */
enum class LudoBy { Here, Computer, Away }

data class LudoSeat(val player: Player, val by: LudoBy, val connected: Boolean = true)

enum class LudoPace(val label: String, val roll: Long, val hop: Long, val think: Long, val note: Long) {
    Quick("Quick", 450, 85, 220, 550),
    Normal("Normal", 750, 135, 550, 850),
    Slow("Slow", 1_000, 190, 1_100, 1_300),
}

enum class LudoPhase {
    /** Nothing set up yet. */
    Idle,
    /** Someone is to roll, or to choose a token. */
    Ready,
    Rolling,
    /** The roll led to nothing, and that is being shown. */
    Showing,
    Moving,
    Over,
}

/** What is to be seen moving; [id] tells one from the next. */
sealed interface LudoMotion {
    val id: Int

    data class Roll(override val id: Int, val seat: Int, val value: Int, val millis: Long) : LudoMotion

    data class Walk(override val id: Int, val before: LudoState, val move: LudoMove, val hopMillis: Long) : LudoMotion {
        val walkMillis get() = move.hops * hopMillis
        val millis get() = walkMillis + if (move.captured.isNotEmpty()) BACK_MILLIS else 0
    }

    companion object {
        /** How long a captured token takes to get back to its yard. */
        const val BACK_MILLIS = 420L
    }
}

data class LudoEmote(val seat: Int, val index: Int) {
    companion object {
        val ALL = listOf("😂", "👏", "😎", "🎉", "😮", "😢", "😡", "🙏")
        const val LAUGH = 0
        const val COOL = 2
        const val PARTY = 3
        const val WOW = 4
        const val SAD = 5
        const val ANGRY = 6
    }
}

data class LudoUi(
    val state: LudoState = LudoState.new(LudoRules(), 2),
    val seats: List<LudoSeat> = emptyList(),
    val phase: LudoPhase = LudoPhase.Idle,
    val motion: LudoMotion? = null,
    /** The side of the die that is up, and who rolled it. */
    val shown: Int = 6,
    val shownBy: Int = 0,
    val outcome: LudoOutcome = LudoOutcome.Choose,
    val paused: Boolean = false,
    /** This phone has asked the host to roll or move, and is waiting to see it. */
    val asked: Boolean = false,
) {
    val seat get() = seats.getOrNull(state.turn)

    /** The one seat this phone plays, or null when people share it. */
    val mySeat get() = seats.indices.singleOrNull { seats[it].by == LudoBy.Here }
    private val mine get() = phase == LudoPhase.Ready && !paused && !asked && seat?.by == LudoBy.Here
    val canRoll get() = mine && state.die == null
    val canMove get() = mine && state.die != null
}

/** How a table with friends on other phones passes things on. */
interface LudoLink {
    val isHost: Boolean

    /** The host's table has just begun to show this. */
    fun onRoll(step: Int, value: Int)
    fun onMove(step: Int, token: Int)

    /** The game was ended early: everyone needs the final state. */
    fun onEnded()
    fun onEmote(emote: LudoEmote)

    /** A guest's wish; the host answers by doing it. [token] is null for a roll. */
    fun ask(step: Int, token: Int?)
}

/** What a guest's table hears from the host. */
sealed interface LudoHeard {
    data class Roll(val step: Int, val value: Int) : LudoHeard
    data class Move(val step: Int, val token: Int) : LudoHeard
    data class State(val state: LudoState, val seats: List<LudoSeat>) : LudoHeard
}

/**
 * One game being played: rolls, moves, the computer's turns and the time it all takes. With friends,
 * the host's table decides everything and the others show the same rolls and moves after it.
 *
 * Nothing runs while a person thinks. Everything happens on [scope]'s thread, the main one in the app.
 */
class LudoTable(
    private val scope: CoroutineScope,
    private val random: Random,
    private val link: LudoLink? = null,
    /** Every move as it is made here, for the statistics; [LudoMove.state] may be over. */
    private val onMove: (LudoUi, LudoMove) -> Unit = { _, _ -> },
    private val onOver: (LudoUi) -> Unit = {},
) {
    private val _ui = MutableStateFlow(LudoUi())
    val ui: StateFlow<LudoUi> = _ui.asStateFlow()
    private val state get() = _ui.value.state

    private val _emotes = MutableSharedFlow<LudoEmote>(extraBufferCapacity = 8, onBufferOverflow = BufferOverflow.DROP_OLDEST)
    val emotes: SharedFlow<LudoEmote> = _emotes.asSharedFlow()
    private val lastEmote = mutableMapOf<Int, Long>()

    var pace = LudoPace.Normal
    var level = LudoLevel.Medium
        private set
    /** Moves by itself when there is only one way to. */
    var auto = true
    /** Friends: how long someone may take before the computer plays for them. */
    var turnMillis: Long? = null
    /** The die, for tests to load. */
    internal var dice: () -> Int = { random.nextInt(1, 7) }
    /** How long everything takes, for tests in a hurry. */
    internal var slowness = 1f

    private var job: Job? = null
    private var answer: CompletableDeferred<Int>? = null
    /** A friend's wish for the next step, come in while this phone is still showing the last one. */
    private var early: Triple<Int, Int, Int?>? = null
    private var starter = 0
    private var motions = 0

    /** The roll or move being shown, for a phone that joins in the middle of it. */
    var running: LudoHeard? = null
        private set
    private var heard = Channel<LudoHeard>(Channel.UNLIMITED)
    private var behind = 0

    // ---------------------------------------------------------------------------------------------
    // Setting up
    // ---------------------------------------------------------------------------------------------

    fun start(rules: LudoRules, seats: List<LudoSeat>, first: Int, level: LudoLevel, starter: Int = 0) {
        this.level = level
        this.starter = starter % seats.size
        begin(LudoState.new(rules, seats.size, first, this.starter), seats)
    }

    /** Again with the same people; the next one starts. */
    fun rematch() = again(starter + 1)

    fun restart() = again(starter)

    private fun again(who: Int) {
        val s = _ui.value
        if (s.seats.isEmpty()) return
        start(s.state.rules, s.seats, s.state.colours[0], level, who)
    }

    fun restore(save: LudoSave) {
        level = save.level
        starter = save.starter
        begin(save.state, save.seats)
    }

    fun snapshot(): LudoSave? = _ui.value.takeIf { it.phase != LudoPhase.Idle && !it.state.isOver && !it.state.untouched }?.let { LudoSave(it.state, it.seats, level, starter) }

    private fun begin(state: LudoState, seats: List<LudoSeat>) {
        job?.cancel()
        early = null
        running = null
        _ui.value = LudoUi(state, seats, LudoPhase.Ready, shown = state.die ?: 6, shownBy = state.turn)
        job = scope.launch { play() }
    }

    fun stop() {
        job?.cancel()
        job = null
        running = null
        _ui.value = LudoUi()
    }

    fun pause() { _ui.update { if (it.phase == LudoPhase.Idle || it.phase == LudoPhase.Over) it else it.copy(paused = true) } }

    fun resume() { _ui.update { it.copy(paused = false) } }

    fun changeLevel(l: LudoLevel) { level = l }

    /** Someone came, went or lost their connection. */
    fun setSeats(seats: List<LudoSeat>) {
        _ui.update { it.copy(seats = seats) }
        // Whoever is being waited for may be the computer now.
        answer?.complete(LOOK_AGAIN)
    }

    // ---------------------------------------------------------------------------------------------
    // The player's hand
    // ---------------------------------------------------------------------------------------------

    fun roll(): Boolean = _ui.value.canRoll && wish(null)

    fun move(token: Int): Boolean = _ui.value.let { it.canMove && token in it.state.movable() } && wish(token)

    private fun wish(token: Int?): Boolean {
        if (link == null || link.isHost) return askFrom(state.turn, state.step, token)
        _ui.update { it.copy(asked = true) }
        link.ask(state.step, token)
        return true
    }

    /** [seat] wants to roll ([token] null) or to move; false if it isn't the moment for it. */
    fun askFrom(seat: Int, step: Int, token: Int?): Boolean {
        val s = state
        if (step == s.step + 1 && running != null) { early = Triple(seat, step, token); return true }
        val waiting = answer?.takeIf { it.isActive } ?: return false
        if (seat != s.turn || step != s.step || !fits(token)) return false
        return waiting.complete(token ?: ROLL)
    }

    private fun fits(token: Int?) = if (token == null) state.die == null else token in state.movable()

    // ---------------------------------------------------------------------------------------------
    // Playing (on this phone, or as the host)
    // ---------------------------------------------------------------------------------------------

    private suspend fun play() {
        while (!state.isOver) {
            _ui.first { !it.paused }
            // A friend whose phone has dropped out may be back at any moment: the computer only fills in.
            if (_ui.value.seats.withIndex().none { (i, s) -> (s.by != LudoBy.Computer || !s.connected) && i !in state.finished }) {
                // Only computers are left: no need to watch them out.
                _ui.update { it.copy(state = it.state.finishNow()) }
                link?.onEnded()
                break
            }
            val s = state
            val choice = decide(s)
            if (choice == LOOK_AGAIN || _ui.value.paused) continue
            if (choice == ROLL) dice().let { v ->
                running = LudoHeard.Roll(s.step, v)
                link?.onRoll(s.step, v)
                showRoll(v)
            } else {
                running = LudoHeard.Move(s.step, choice)
                link?.onMove(s.step, choice)
                showMove(choice)
            }
            running = null
        }
        over()
    }

    private suspend fun decide(s: LudoState): Int {
        val movable = s.movable()
        // Tokens standing together are the same move.
        if (s.die != null && auto && movable.map { s.tokens[s.turn][it] }.distinct().size == 1) {
            wait(pace.hop)
            return movable.first()
        }
        if (_ui.value.seats[s.turn].by == LudoBy.Computer) {
            wait(pace.think)
            // Someone may have come back to this seat meanwhile.
            return if (_ui.value.seats[s.turn].by == LudoBy.Computer) computer(s) else LOOK_AGAIN
        }
        early?.let { (seat, step, token) ->
            early = null
            if (seat == s.turn && step == s.step && fits(token)) return token ?: ROLL
        }
        val waiting = CompletableDeferred<Int>()
        answer = waiting
        try {
            val limit = turnMillis ?: return waiting.await()
            return withTimeoutOrNull(limit) { waiting.await() } ?: computer(s)
        } finally {
            answer = null
        }
    }

    private fun computer(s: LudoState) = if (s.die == null) ROLL else LudoAi.choose(s, level, random)

    private suspend fun showRoll(value: Int) {
        val s = state
        val r = s.roll(value)
        _ui.update { it.copy(phase = LudoPhase.Rolling, shown = value, shownBy = s.turn, asked = false, motion = LudoMotion.Roll(++motions, s.turn, value, pace.roll)) }
        wait(pace.roll)
        if (r.outcome != LudoOutcome.Choose) {
            _ui.update { it.copy(phase = LudoPhase.Showing, outcome = r.outcome) }
            wait(pace.note)
        }
        _ui.update { it.copy(phase = LudoPhase.Ready, state = r.state) }
    }

    private suspend fun showMove(token: Int) {
        val s = state
        val m = s.move(token)
        val walk = LudoMotion.Walk(++motions, s, m, pace.hop)
        _ui.update { it.copy(phase = LudoPhase.Moving, asked = false, motion = walk) }
        wait(walk.millis)
        _ui.update { it.copy(phase = LudoPhase.Ready, state = m.state) }
        onMove(_ui.value, m)
        if (link == null || link.isHost) react(m)
    }

    private fun over() {
        if (_ui.value.phase == LudoPhase.Over) return
        _ui.update { it.copy(phase = LudoPhase.Over, asked = false) }
        onOver(_ui.value)
    }

    /** Like delay, but a phone that has fallen behind the host catches up without it. */
    private suspend fun wait(millis: Long) { if (behind <= 2) delay((millis * slowness).toLong()) }

    // ---------------------------------------------------------------------------------------------
    // Following the host
    // ---------------------------------------------------------------------------------------------

    fun hear(h: LudoHeard) {
        if (job?.isActive != true) job = scope.launch { follow() }
        behind++
        heard.trySend(h)
    }

    private suspend fun follow() {
        for (h in heard) {
            behind--
            when (h) {
                is LudoHeard.Roll -> if (h.step == state.step && state.die == null && !state.isOver) showRoll(h.value)
                is LudoHeard.Move -> if (h.step == state.step && h.token in state.movable()) showMove(h.token)
                is LudoHeard.State -> {
                    val old = _ui.value
                    // Already past it: the host was still showing what this phone has seen.
                    val known = old.phase != LudoPhase.Idle && old.state.step == h.state.step + 1 && running(old.state, h.state)
                    _ui.update {
                        if (known) it.copy(seats = h.seats, asked = false)
                        else it.copy(state = h.state, seats = h.seats, phase = if (!h.state.isOver) LudoPhase.Ready else if (it.phase == LudoPhase.Idle) LudoPhase.Over else it.phase, asked = false, shown = h.state.die ?: it.shown)
                    }
                }
            }
            if (state.isOver) over()
        }
    }

    /** Whether [now] can have come from [before] in one step of the same game. */
    private fun running(now: LudoState, before: LudoState) = now.colours == before.colours && before.step > 0 && now.rules == before.rules

    // ---------------------------------------------------------------------------------------------
    // Emoji
    // ---------------------------------------------------------------------------------------------

    /** This phone's player sends one. */
    fun emote(index: Int): Boolean {
        val me = _ui.value.mySeat ?: return false
        return showEmote(LudoEmote(me, index))
    }

    /** Shows an emoji and passes it on; false if that seat has only just sent one. */
    fun showEmote(e: LudoEmote): Boolean {
        val now = System.nanoTime() / 1_000_000
        if (e.index !in LudoEmote.ALL.indices || e.seat !in _ui.value.seats.indices) return false
        if (now - (lastEmote[e.seat] ?: -EMOTE_EVERY) < EMOTE_EVERY) return false
        lastEmote[e.seat] = now
        // A guest's own shows at once; the host leaves that phone out when passing it on.
        _emotes.tryEmit(e)
        link?.onEmote(e)
        return true
    }

    /** A guest hears of someone else's. */
    fun hearEmote(e: LudoEmote) { if (e.index in LudoEmote.ALL.indices) _emotes.tryEmit(e) }

    /** The computer players have feelings too, now and then. */
    private fun react(m: LudoMove) {
        val seats = _ui.value.seats
        fun feel(seat: Int, vararg what: Int) {
            if (seats[seat].by == LudoBy.Computer && random.nextInt(100) < 45) showEmote(LudoEmote(seat, what.random(random)))
        }
        if (m.captured.isNotEmpty()) {
            feel(m.seat, LudoEmote.LAUGH, LudoEmote.COOL)
            m.captured.map { it.seat }.distinct().forEach { feel(it, LudoEmote.SAD, LudoEmote.ANGRY, LudoEmote.WOW) }
        } else if (m.home) feel(m.seat, LudoEmote.PARTY, LudoEmote.COOL)
    }

    companion object {
        private const val ROLL = -1
        private const val LOOK_AGAIN = -2
        const val EMOTE_EVERY = 900L

        fun computerSeats(you: Player, players: Int, random: Random): List<LudoSeat> {
            val cast = SpadesPlayers.cast.shuffled(random)
            return List(players) { if (it == 0) LudoSeat(you, LudoBy.Here) else LudoSeat(cast[it], LudoBy.Computer) }
        }

        fun guest(seat: Int) = Player("Player ${seat + 1}", null, 0, "guest$seat")

        fun phoneSeats(you: Player, players: Int): List<LudoSeat> = List(players) { LudoSeat(if (it == 0) you else guest(it), LudoBy.Here) }
    }
}

/** Nobody has rolled yet. */
private val LudoState.untouched get() = step == 0

/** A game put aside: enough to carry on exactly where it was. */
data class LudoSave(val state: LudoState, val seats: List<LudoSeat>, val level: LudoLevel, val starter: Int) {
    fun write(): Map<String, String> = mapOf(
        "game" to LudoCodec.write(state),
        "seats" to seats.joinToString(",") { if (it.by == LudoBy.Computer) it.player.id else "" },
        "level" to level.name,
        "starter" to starter.toString(),
    )

    fun about(): String {
        val who = if (seats.any { it.by == LudoBy.Computer }) "vs computer" else "on this phone"
        return "${state.rules.mode.title}, ${seats.size} players $who"
    }

    companion object {
        fun read(map: Map<String, String>, you: Player): LudoSave? {
            val state = LudoCodec.read(map["game"])?.takeIf { !it.isOver } ?: return null
            val who = map["seats"]?.split(',')?.takeIf { it.size == state.players } ?: return null
            val seats = who.mapIndexed { i, id ->
                if (id.isEmpty()) LudoSeat(if (i == 0) you else LudoTable.guest(i), LudoBy.Here)
                else LudoSeat(SpadesPlayers.byId(id) ?: return null, LudoBy.Computer)
            }
            val level = LudoLevel.entries.firstOrNull { it.name == map["level"] } ?: LudoLevel.Medium
            return LudoSave(state, seats, level, map["starter"]?.toIntOrNull()?.takeIf { it in seats.indices } ?: 0)
        }
    }
}
