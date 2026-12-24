package com.akagames.app.games.chess

import android.os.SystemClock
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.akagames.app.data.GameRecordStore
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlin.random.Random

/** What the board shows, whoever is playing. */
data class ChessTableUi(
    /** Goes up with every new game. 0 before the first. */
    val number: Int = 0,
    val game: ChessGame = ChessGame.from(),
    val mySide: ChessSide = ChessSide.White,
    val time: ChessTime = ChessTime.None,
    /** Its [ChessClock.since] is on this phone's own clock. */
    val clock: ChessClock? = null,
    /** The computer's level; null against a friend. */
    val level: ChessLevel? = null,
    val thinking: Boolean = false,
    val hint: ChessMove? = null,
    /** How often a hint has been shown. */
    val hintNo: Int = 0,
    val hinting: Boolean = false,
    val paused: Boolean = false,
    val startedAt: Long = 0,
    /** How long the finished game took. */
    val millis: Long = 0,
) {
    val myTurn get() = !game.isOver && game.turn == mySide
    val canMove get() = number > 0 && myTurn && !paused

    /** Something to take back: at least one move of your own. */
    val canUndo get() = number > 0 && !game.isOver && level != null && game.plies > (if (mySide == ChessSide.White) 0 else 1)
}

/** Chess against the computer. The game lives here, so it survives rotation. Everything works without a network. */
class ChessViewModel(
    private val records: GameRecordStore,
    private val archive: ChessArchive,
    private val brain: ChessBrain,
    private val random: Random,
    /** A clock that only goes forward. */
    private val now: () -> Long = SystemClock::elapsedRealtime,
    private val date: () -> Long = System::currentTimeMillis,
    /** The least time between your move and the answer, so the board can be followed. */
    private val pause: Long = 450,
) : ViewModel() {
    private val _ui = MutableStateFlow(ChessTableUi())
    val ui: StateFlow<ChessTableUi> = _ui.asStateFlow()

    /** The clock as it stood after each move, for taking moves back. */
    private var clocks = listOf<ChessClock>()
    private var played = 0L
    private var since = 0L
    private var myName = "You"
    private var thinking: Job? = null
    private var hinting: Job? = null
    private var flag: Job? = null
    val engine get() = brain.name

    init {
        viewModelScope.launch { records.markPlayed(ChessClub.ID) }
    }

    fun start(level: ChessLevel, playAs: PlayAs, time: ChessTime, name: String) {
        val side = when (playAs) { PlayAs.White -> ChessSide.White; PlayAs.Black -> ChessSide.Black; PlayAs.Random -> if (random.nextBoolean()) ChessSide.White else ChessSide.Black }
        begin(ChessSave(ChessGame.from(), side, level, time, listOfNotNull(ChessClock.of(time)), date(), 0), name)
    }

    /** The same game from the beginning. */
    fun restart() {
        val s = _ui.value
        begin(ChessSave(ChessGame.from(), s.mySide, s.level ?: return, s.time, listOfNotNull(ChessClock.of(s.time)), date(), 0), myName)
    }

    fun restore(save: ChessSave, name: String) = begin(save, name)

    private fun begin(s: ChessSave, name: String) {
        cancel()
        myName = name
        clocks = s.clocks
        played = s.millis
        since = now()
        _ui.value = ChessTableUi(_ui.value.number + 1, s.game, s.mySide, s.time, s.clocks.lastOrNull(), s.level, startedAt = s.startedAt)
        proceed()
    }

    private fun cancel() {
        thinking?.cancel(); hinting?.cancel(); flag?.cancel()
    }

    /** Sets the clock of whoever is to move going, and the computer thinking if that is it. */
    private fun proceed() {
        val s = _ui.value
        if (s.game.isOver || s.paused || s.number == 0) return
        val clock = s.clock?.run(s.game.turn, now())
        _ui.update { it.copy(clock = clock, thinking = !it.myTurn) }
        flag?.cancel()
        if (clock != null) flag = viewModelScope.launch {
            val side = s.game.turn
            while (true) {
                val left = clock.left(side, now())
                if (left <= 0) break
                delay(left)
            }
            thinking?.cancel(); hinting?.cancel()
            _ui.update { it.copy(game = it.game.flag(side), clock = clock.stop(now()), thinking = false, hinting = false, hint = null) }
            ended()
        }
        if (!s.myTurn) thinking = viewModelScope.launch {
            val began = now()
            val move = brain.choose(s.game, s.level!!, clock?.left(s.game.turn, now()))
            // On a short clock the computer doesn't dawdle.
            val least = if (clock == null) pause else minOf(pause, clock.left(s.game.turn, now()) / 20)
            delay((least - (now() - began)).coerceAtLeast(0))
            if (move != null) commit(move)
        }
    }

    /** Plays [move] for you; false if it isn't legal or not your turn. */
    fun move(move: ChessMove): Boolean = _ui.value.canMove && commit(move)

    private fun commit(move: ChessMove): Boolean {
        val s = _ui.value
        val clock = s.clock?.stop(now())
        if (clock != null && clock.left(s.game.turn, 0) <= 0) return false
        val next = s.game.play(move) ?: return false
        hinting?.cancel(); flag?.cancel()
        if (clock != null) clocks = clocks.take(s.game.plies + 1) + clock
        _ui.update { it.copy(game = next, clock = clock, thinking = false, hinting = false, hint = null) }
        if (next.isOver) ended() else proceed()
        return true
    }

    /** Takes back your last move, and the computer's answer if it has given one. */
    fun undo() {
        val s = _ui.value
        if (!s.canUndo || s.paused) return
        cancel()
        val to = s.game.plies - if (s.myTurn) 2 else 1
        clocks = clocks.take(to + 1)
        _ui.update { it.copy(game = it.game.back(to), clock = clocks.lastOrNull(), thinking = false, hinting = false, hint = null) }
        proceed()
    }

    /** Asks the engine for the best move and shows it; you still play it yourself. */
    fun hint() {
        val s = _ui.value
        if (!s.canMove || s.hinting) return
        // It is there already: point to it once more.
        if (s.hint != null) { _ui.update { it.copy(hintNo = it.hintNo + 1) }; return }
        _ui.update { it.copy(hinting = true) }
        hinting = viewModelScope.launch {
            val move = brain.hint(s.game)
            _ui.update { it.copy(hint = move, hintNo = it.hintNo + 1, hinting = false) }
        }
    }

    private fun ended() {
        played += now() - since
        val s = _ui.updateAndGetMillis()
        val r = ChessRecord(s.startedAt, s.mySide, myName, rivalName(s.level!!), s.level, s.time, s.game.end!!, s.game.uci(), s.millis)
        viewModelScope.launch { archive.add(r) }
        brain.close()
    }

    private fun MutableStateFlow<ChessTableUi>.updateAndGetMillis(): ChessTableUi { update { it.copy(millis = played) }; return value }

    /** Stops the clocks and the engine, while something covers the board or the app is out of sight. */
    fun pause() {
        val s = _ui.value
        if (s.number == 0 || s.game.isOver || s.paused) return
        cancel()
        played += now() - since
        _ui.update { it.copy(paused = true, clock = it.clock?.stop(now()), thinking = false, hinting = false) }
        brain.close()
    }

    fun resume() {
        if (!_ui.value.paused) return
        since = now()
        _ui.update { it.copy(paused = false) }
        proceed()
    }

    /** The game to save, or null when there is nothing worth keeping. */
    fun snapshot(): ChessSave? {
        val s = _ui.value
        if (s.number == 0 || s.game.isOver || s.game.plies == 0) return null
        val clock = s.clock?.stop(now())
        return ChessSave(
            s.game, s.mySide, s.level ?: return null, s.time, if (clock == null) emptyList() else clocks.take(s.game.plies) + clock,
            s.startedAt, if (s.paused) played else played + now() - since,
        )
    }

    /** Puts the game away. */
    fun stop() {
        cancel()
        brain.close()
        _ui.value = ChessTableUi()
    }

    override fun onCleared() {
        cancel()
        brain.close()
    }

    companion object {
        fun rivalName(level: ChessLevel) = "Computer (${level.label})"
    }
}
