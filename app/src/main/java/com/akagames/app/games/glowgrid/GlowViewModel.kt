package com.akagames.app.games.glowgrid

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.akagames.app.data.GameRecordStore
import com.akagames.app.data.SavedGame
import com.akagames.app.data.ScoreDirection
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlin.random.Random

/**
 * The round being played. [last] is the latest move, numbered by [plays], for the board to animate.
 * [round] counts the rounds started. [newBest] is set at the end of a Classic round that beat the best.
 */
data class GlowUi(
    val game: GlowState,
    val undosLeft: Int = GlowViewModel.UNDOS,
    val canUndo: Boolean = false,
    val last: GlowMove? = null,
    val plays: Int = 0,
    val round: Int = 0,
    val newBest: Boolean = false,
)

class GlowViewModel(private val records: GameRecordStore, private val random: Random) : ViewModel() {
    /** A round, and the moves that can be taken back. */
    private class Table(val game: GlowState, val undosLeft: Int, val past: List<GlowState>)

    private val _state = MutableStateFlow(GlowUi(GlowRules.classic(random.nextLong())))
    val state: StateFlow<GlowUi> = _state.asStateFlow()
    private var past = emptyList<GlowState>()

    /** The other mode's round, kept as it was so that switching back and forth loses nothing. */
    private var aside: Table? = null

    init {
        viewModelScope.launch { records.markPlayed(GlowGridGame.ID) }
    }

    /** True if either mode has a round in progress, which leaving would lose. */
    val anyActive get() = _state.value.game.active || aside?.game?.active == true

    fun play(slot: Int, col: Int, row: Int): GlowMove? {
        val g = _state.value.game
        val move = GlowRules.play(g, slot, col, row) ?: return null
        past = (past + g).takeLast(_state.value.undosLeft)
        _state.update { it.copy(game = move.state, last = move, plays = it.plays + 1, canUndo = past.isNotEmpty() && !move.state.over) }
        if (move.state.over) finish(move.state)
        return move
    }

    private fun finish(g: GlowState) {
        viewModelScope.launch {
            if (g.mode == GlowMode.Classic) {
                if (bank()) _state.update { if (it.game === g) it.copy(newBest = true) else it }
            } else if (g.won) {
                records.submitResult(GlowGridGame.QUEST_RECORD, g.level, ScoreDirection.HigherIsBetter)
            }
        }
    }

    /** Keeps the Classic score so far if it is the best yet: at the end, on starting again and on leaving. */
    suspend fun bank(): Boolean {
        val g = listOfNotNull(_state.value.game, aside?.game).firstOrNull { it.mode == GlowMode.Classic } ?: return false
        return g.score > 0 && records.submitResult(GlowGridGame.ID, g.score, ScoreDirection.HigherIsBetter)
    }

    fun undo() {
        val back = past.lastOrNull() ?: return
        if (_state.value.game.over) return
        past = past.dropLast(1)
        _state.update { it.copy(game = back, undosLeft = it.undosLeft - 1, last = null, canUndo = past.isNotEmpty() && it.undosLeft > 1) }
    }

    /** A new round of the same mode: the next Quest level if this one was cleared, or the same one again. */
    fun restart() {
        val g = _state.value.game
        if (g.mode == GlowMode.Classic) {
            if (!g.over) viewModelScope.launch { bankScore(g.score) }
            begin(GlowRules.classic(random.nextLong()))
        } else {
            begin(GlowRules.quest(if (g.won) g.level + 1 else g.level, random.nextLong()))
        }
    }

    private suspend fun bankScore(score: Int) {
        if (score > 0) records.submitResult(GlowGridGame.ID, score, ScoreDirection.HigherIsBetter)
    }

    /** Changes to [mode], putting the other round aside; Quest opens at [questLevel] the first time. */
    fun choose(mode: GlowMode, questLevel: Int) {
        val now = _state.value
        if (now.game.mode == mode) return
        val back = aside
        aside = Table(now.game, now.undosLeft, past)
        if (back != null) {
            begin(back.game, back.undosLeft, back.past)
        } else {
            begin(if (mode == GlowMode.Classic) GlowRules.classic(random.nextLong()) else GlowRules.quest(questLevel.coerceAtLeast(1), random.nextLong()))
        }
    }

    private fun begin(game: GlowState, undos: Int = UNDOS, earlier: List<GlowState> = emptyList()) {
        past = earlier
        _state.update { GlowUi(game, undos, earlier.isNotEmpty() && !game.over, plays = it.plays, round = it.round + 1) }
    }

    /** Both modes' rounds in progress, to save when you leave; null if there is none. */
    fun snapshot(): Pair<Map<String, String>, String>? {
        val now = _state.value
        val tables = listOfNotNull(Table(now.game, now.undosLeft, past), aside).filter { it.game.active }
        if (tables.isEmpty()) return null
        val values = tables.fold(mapOf("mode" to tables.first().game.mode.key)) { m, t -> m + write(t) }
        val about = tables.joinToString(", and ") { t ->
            if (t.game.mode == GlowMode.Classic) "Classic with ${t.game.score} points" else "Quest level ${t.game.level}"
        }
        return values to about
    }

    /** Carries on with saved rounds; false if [v] has none that make sense. */
    fun resume(v: Map<String, String>): Boolean {
        val tables = GlowMode.entries.mapNotNull { read(v, it) }
        val first = tables.firstOrNull { it.game.mode.key == v["mode"] } ?: return false
        aside = tables.firstOrNull { it !== first }
        begin(first.game, first.undosLeft)
        return true
    }

    private fun write(t: Table): Map<String, String> {
        val g = t.game
        val k = g.mode.key
        return mapOf(
            "$k.colors" to g.colors.joinToString(""),
            "$k.gems" to g.gems.toString(),
            "$k.tray" to SavedGame.ints(g.tray.flatMap { listOf(it?.shape ?: -1, it?.color ?: 0) }),
            "$k.seed" to g.seed.toString(),
            "$k.numbers" to SavedGame.ints(listOf(g.level, g.score, g.streak, g.idle, g.moves, t.undosLeft)),
        )
    }

    private fun read(v: Map<String, String>, mode: GlowMode): Table? {
        val k = mode.key
        val colors = v["$k.colors"]?.map { it - '0' }?.takeIf { c -> c.size == GRID * GRID && c.all { it in 0..GlowPiece.COLORS } } ?: return null
        val gems = v["$k.gems"]?.toLongOrNull() ?: return null
        val seed = v["$k.seed"]?.toLongOrNull() ?: return null
        val tray = SavedGame.ints(v["$k.tray"])?.takeIf { it.size == 6 }?.chunked(2)?.map { (shape, color) ->
            if (shape == -1) null
            else if (shape in GlowShapes.all.indices && color in 1..GlowPiece.COLORS) GlowPiece(shape, color)
            else return null
        } ?: return null
        val n = SavedGame.ints(v["$k.numbers"])?.takeIf { it.size == 6 && it.all { x -> x >= 0 } } ?: return null
        val game = GlowState(mode, colors, gems, tray, seed, n[0], n[1], n[2], n[3], n[4])
        // Gems sit in filled squares, and only a round still being played is ever saved.
        if (gems and game.board.inv() != 0L || !game.active) return null
        return Table(game, n[5].coerceAtMost(UNDOS), emptyList())
    }

    companion object {
        const val UNDOS = 3
    }
}
