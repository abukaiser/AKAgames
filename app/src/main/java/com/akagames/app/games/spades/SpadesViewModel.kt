package com.akagames.app.games.spades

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

/** [deal] counts the deals since the screen opened, so the table can animate each new one. */
/** [players] are seated 0–3 (you first); each new game seats three new computer players. */
data class SpadesUiState(
    val game: SpadesState,
    val wins: Int? = null,
    val deal: Int = 0,
    val players: List<Player> = SpadesPlayers.deal(Random(0)),
) {
    fun name(seat: Int) = players[seat].name
}

/**
 * A Spades game against three computer players. The computer seats bid and play by themselves, a
 * moment apart, and each finished trick stays on the table briefly before it is collected.
 */
class SpadesViewModel(
    private val records: GameRecordStore,
    private val random: Random,
    thinkMillis: Long = THINK_MS,
    trickMillis: Long = TRICK_MS,
) : ViewModel() {
    /** How long a computer player takes to bid or play. */
    var thinkMillis: Long = thinkMillis
        private set

    /** How long a finished trick stays on the table before it is collected. */
    var trickMillis: Long = trickMillis
        private set

    /** The target for new games, from the game's settings. */
    private var target = SpadesRules.DEFAULT_TARGET

    private val _state = MutableStateFlow(SpadesUiState(SpadesRules.newGame(random), players = SpadesPlayers.deal(random)))
    val state: StateFlow<SpadesUiState> = _state.asStateFlow()

    private var driver: Job? = null

    /** Exposed for tests: true while the computer players are taking their turns. */
    val isBusy: Boolean get() = driver?.isActive == true

    init {
        viewModelScope.launch { records.markPlayed(SpadesGame.ID) }
        drive()
    }

    private val game get() = _state.value.game

    private fun set(next: SpadesState) = _state.update { it.copy(game = next) }

    /** Lets the computer seats act until it is your turn or the hand is over. */
    private fun drive() {
        driver?.cancel()
        driver = viewModelScope.launch {
            while (true) {
                val s = game
                when {
                    s.trickComplete -> { delay(trickMillis); set(SpadesRules.collectTrick(game)) }
                    s.phase == SpadesPhase.Bidding && s.turn != SpadesRules.YOU -> {
                        delay(thinkMillis); set(SpadesRules.bid(game, s.turn, SpadesAi.bid(game, s.turn)))
                    }
                    s.phase == SpadesPhase.Playing && s.turn != SpadesRules.YOU -> {
                        delay(thinkMillis); set(SpadesRules.play(game, s.turn, SpadesAi.choose(game, s.turn)))
                    }
                    else -> break
                }
            }
            if (game.phase == SpadesPhase.GameOver && game.winner == 0) {
                val final = game
                val wins = records.increment(SpadesGame.ID)
                _state.update { if (it.game === final) it.copy(wins = wins) else it }
            }
        }
    }

    fun bid(value: Int) {
        val next = SpadesRules.bid(game, SpadesRules.YOU, value)
        if (next === game) return
        set(next)
        drive()
    }

    fun play(card: Card) {
        val next = SpadesRules.play(game, SpadesRules.YOU, card)
        if (next === game) return
        set(next)
        drive()
    }

    fun nextHand() {
        if (game.phase != SpadesPhase.HandOver) return
        _state.update { it.copy(game = SpadesRules.nextHand(game, random), deal = it.deal + 1) }
        drive()
    }

    /** A new game, to [target] points (the target from the settings by default). */
    fun restart(target: Int = this.target) {
        driver?.cancel()
        this.target = target
        _state.update { SpadesUiState(SpadesRules.newGame(random, target), deal = it.deal + 1, players = SpadesPlayers.deal(random)) }
        drive()
    }

    /** Game speed: takes effect from the next move. */
    fun setSpeed(thinkMillis: Long, trickMillis: Long) {
        this.thinkMillis = thinkMillis
        this.trickMillis = trickMillis
    }

    /**
     * The target for new games. A game where you haven't bid yet starts again at once with it;
     * a game in progress keeps its own target.
     */
    fun setTarget(target: Int) {
        this.target = target
        val g = game
        val fresh = g.handNumber == 1 && g.phase == SpadesPhase.Bidding && g.bids[SpadesRules.YOU] == null
        if (fresh && g.target != target) restart(target)
    }

    companion object {
        const val THINK_MS = 650L
        const val TRICK_MS = 1_100L
    }
}
