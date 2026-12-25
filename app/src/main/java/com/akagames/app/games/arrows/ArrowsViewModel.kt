package com.akagames.app.games.arrows

import android.os.Build
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.akagames.app.data.GameRecordStore
import com.akagames.app.data.SavedGame
import kotlin.coroutines.CoroutineContext
import kotlin.coroutines.EmptyCoroutineContext
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * [game] is null until the level to play is known. [hint] is the arrow a hint is showing. [last]
 * is the latest tap that moved an arrow, numbered by [taps], so the board can animate each one.
 */
data class ArrowsUi(
    val game: ArrowsState? = null,
    val hint: Int? = null,
    val last: ArrowTap? = null,
    val taps: Int = 0,
    /** Counts the levels started, so a level played again draws itself in again. */
    val round: Int = 0,
)

class ArrowsViewModel(
    private val records: GameRecordStore,
    /** Where levels are made: packing and hardening a Hard board takes long enough to freeze the screen. */
    private val maker: CoroutineContext = offScreen(),
) : ViewModel() {
    private val _state = MutableStateFlow(ArrowsUi())
    val state: StateFlow<ArrowsUi> = _state.asStateFlow()
    private var hintJob: Job? = null

    /** The level being opened, if it isn't there yet. */
    private var opening: Job? = null

    /** The level after the one on screen, made while that is played so that Next opens it at once. */
    private var ahead: Triple<ArrowsDifficulty, Int, Deferred<ArrowsLevel>>? = null

    init {
        viewModelScope.launch { records.markPlayed(ArrowOutGame.ID) }
    }

    /** Starts level [number] of [difficulty] afresh. */
    fun play(difficulty: ArrowsDifficulty, number: Int) {
        opening?.cancel()
        opening = viewModelScope.launch { begin(ArrowsState(level(difficulty, number.coerceAtLeast(1)))) }
    }

    /** Level [number] of [difficulty]: the one on screen or the one made ahead if it is either, or else made now. */
    private suspend fun level(difficulty: ArrowsDifficulty, number: Int): ArrowsLevel {
        _state.value.game?.level?.let { if (it.difficulty == difficulty && it.number == number) return it }
        ahead?.let { (d, n, made) -> if (d == difficulty && n == number) return made.await() }
        return withContext(maker) { ArrowsRules.level(difficulty, number) }
    }

    private fun begin(game: ArrowsState) {
        hintJob?.cancel()
        _state.update { ArrowsUi(game, taps = it.taps, round = it.round + 1) }
        val d = game.level.difficulty
        val next = game.level.number + 1
        if (ahead?.let { it.first == d && it.second == next } == true) return
        ahead?.third?.cancel()
        ahead = Triple(d, next, viewModelScope.async(maker) { ArrowsRules.level(d, next) })
    }

    /** Opens the level to play, unless one is already open. */
    fun open(difficulty: ArrowsDifficulty, number: Int) {
        if (_state.value.game == null && opening?.isActive != true) play(difficulty, number)
    }

    /** Starts the current level again. */
    fun retry() {
        val g = _state.value.game ?: return
        play(g.level.difficulty, g.level.number)
    }

    fun tap(cell: Int) {
        val g = _state.value.game ?: return
        val result = ArrowsRules.tap(g, cell)
        if (result is ArrowTap.Missed) return
        _state.update {
            val keepHint = it.hint?.takeIf { h -> result !is ArrowTap.Out || result.arrow.id != h }
            it.copy(game = result.state, last = result, taps = it.taps + 1, hint = keepHint)
        }
    }

    /** Shows an arrow that can leave now, for a few seconds. */
    fun hint() {
        val g = _state.value.game ?: return
        val (arrow, next) = ArrowsRules.hint(g) ?: return
        hintJob?.cancel()
        _state.update { it.copy(game = next, hint = arrow.id) }
        hintJob = viewModelScope.launch {
            delay(HINT_MS)
            _state.update { if (it.hint == arrow.id) it.copy(hint = null) else it }
        }
    }

    /** The level in progress, to save when you leave; null if there is none. */
    fun snapshot(): Pair<Map<String, String>, String>? {
        val g = _state.value.game ?: return null
        if (!g.started || g.over) return null
        val values = mapOf(
            "difficulty" to g.level.difficulty.key,
            "level" to g.level.number.toString(),
            "maker" to MAKER.toString(),
            "gone" to SavedGame.ints(g.gone.sorted()),
            "hearts" to g.hearts.toString(),
            "hints" to g.hintsLeft.toString(),
        )
        return values to "${g.level.difficulty.label} level ${g.level.number}, ${g.left} ${if (g.left == 1) "arrow" else "arrows"} left"
    }

    /** Carries on with a saved level; false if [v] is not one. A save that doesn't fit its level starts the level afresh. */
    fun resume(v: Map<String, String>): Boolean {
        val d = ArrowsDifficulty.byKey(v["difficulty"]) ?: return false
        val number = v["level"]?.toIntOrNull()?.takeIf { it >= 1 } ?: return false
        // Saved before the levels were made the way they are now: the same level, afresh.
        if (v["maker"]?.toIntOrNull() != MAKER) {
            play(d, number)
            return true
        }
        val gone = SavedGame.ints(v["gone"])?.toSet() ?: return false
        val hearts = v["hearts"]?.toIntOrNull()?.takeIf { it in 1..d.hearts } ?: return false
        val hints = v["hints"]?.toIntOrNull()?.takeIf { it in 0..d.hints } ?: return false
        opening?.cancel()
        opening = viewModelScope.launch {
            val start = ArrowsState(level(d, number))
            val fits = gone.all { id -> start.level.arrows.any { it.id == id } }
            begin(if (fits) start.copy(gone = gone, hearts = hearts, hintsLeft = hints) else start)
        }
        return true
    }

    companion object {
        const val HINT_MS = 4_000L

        /** Which way of making levels a save comes from; 2 is the harder levels of 1.1.39, 3 the tighter Hard of 1.1.45, 4 the walls, locks and ice of 1.1.46. */
        const val MAKER = 4

        /** Off the main thread on a phone; Robolectric's tests expect a level as soon as it is asked for. */
        private fun offScreen(): CoroutineContext = if (Build.FINGERPRINT == "robolectric") EmptyCoroutineContext else Dispatchers.Default
    }
}
