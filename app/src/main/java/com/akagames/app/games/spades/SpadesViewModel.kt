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

/**
 * [deal] counts the deals since the screen opened, so the table can animate each new one.
 * [players] are seated 0–3 (you, West, North, East). [inLobby] shows the player selection instead
 * of the table. [canUndo] is true while your last bid or card can be taken back.
 */
data class SpadesUiState(
    val game: SpadesState,
    val wins: Int? = null,
    val deal: Int = 0,
    val players: List<Player> = SpadesPlayers.deal(Random(0)),
    val inLobby: Boolean = true,
    val canUndo: Boolean = false,
    /** A game with friends: no Undo, and speech bubbles only for computer players. */
    val withFriends: Boolean = false,
    /** Whether this phone may deal the next hand (with friends, only the host does). */
    val canContinue: Boolean = true,
) {
    fun name(seat: Int) = players[seat].name
}

/** What the table screen asks of the game: the game against the computer, or a game with friends. */
interface SpadesTableActions {
    /** How long a finished trick stays on the table before it is collected. */
    val trickMillis: Long
    fun bid(value: Int)
    fun play(card: Card)
    fun undo()
    fun nextHand()
}

/** Where finished games are added to the Stats table. */
fun interface SpadesStatsSink {
    suspend fun record(players: List<Player>, youWon: Boolean)
}

/**
 * A Spades game against three computer players. It opens on the player selection; [start] deals.
 * The computer seats bid and play by themselves, a moment apart, and each finished trick stays on
 * the table briefly before it is collected.
 */
class SpadesViewModel(
    private val records: GameRecordStore,
    private val random: Random,
    thinkMillis: Long = THINK_MS,
    trickMillis: Long = TRICK_MS,
    private val stats: SpadesStatsSink? = null,
) : ViewModel(), SpadesTableActions {
    /** How long a computer player takes to bid or play. */
    var thinkMillis: Long = thinkMillis
        private set

    /** How long a finished trick stays on the table before it is collected. */
    override var trickMillis: Long = trickMillis
        private set

    private var cpu = CpuStyle()
    private var target = SpadesRules.DEFAULT_TARGET
    private var house = SpadesHouseRules()

    private val _state = MutableStateFlow(SpadesUiState(SpadesRules.newGame(random)))
    val state: StateFlow<SpadesUiState> = _state.asStateFlow()

    private var driver: Job? = null

    /** The table as it was just before your last bid or card, for Undo (this hand only). */
    private var undoTo: SpadesState? = null

    /** Exposed for tests: true while the computer players are taking their turns. */
    val isBusy: Boolean get() = driver?.isActive == true

    init {
        viewModelScope.launch { records.markPlayed(SpadesGame.ID) }
    }

    private val game get() = _state.value.game

    private fun set(next: SpadesState) = _state.update { it.copy(game = next, canUndo = canUndo(next)) }

    private fun canUndo(g: SpadesState) = undoTo?.let { it.handNumber == g.handNumber } == true &&
        (g.phase == SpadesPhase.Bidding || g.phase == SpadesPhase.Playing)

    /** Lets the computer seats act until it is your turn or the hand is over. */
    private fun drive() {
        driver?.cancel()
        if (_state.value.inLobby) return
        driver = viewModelScope.launch {
            while (true) {
                val s = game
                val players = _state.value.players
                when {
                    s.trickComplete -> { delay(trickMillis); set(SpadesRules.collectTrick(game)) }
                    s.phase == SpadesPhase.Bidding && s.turn != SpadesRules.YOU -> {
                        delay(thinkMillis); set(SpadesRules.bid(game, s.turn, SpadesAi.bid(game, s.turn, cpu)))
                    }
                    s.phase == SpadesPhase.Playing && s.turn != SpadesRules.YOU -> {
                        delay(thinkMillis)
                        val card = SpadesAi.choose(game, s.turn, players[s.turn].stars, if (cpu.pro) null else random)
                        set(SpadesRules.play(game, s.turn, card))
                    }
                    else -> break
                }
            }
            if (game.phase == SpadesPhase.GameOver) {
                val final = game
                val youWon = final.winner == 0
                stats?.record(_state.value.players, youWon)
                if (youWon) {
                    val wins = records.increment(SpadesGame.ID)
                    _state.update { if (it.game === final) it.copy(wins = wins) else it }
                }
            }
        }
    }

    /** Deals a new game with these players (you, West, North, East) and rules, and leaves the lobby. */
    fun start(players: List<Player>, target: Int = this.target, house: SpadesHouseRules = this.house) {
        driver?.cancel()
        this.target = target
        this.house = house
        undoTo = null
        _state.update { SpadesUiState(SpadesRules.newGame(random, target, house), deal = it.deal + 1, players = players, inLobby = false) }
        drive()
    }

    /** Carries on with a [game] that was saved, at the same table with the same [players]. */
    fun resume(game: SpadesState, players: List<Player>) {
        driver?.cancel()
        target = game.target
        house = game.house
        undoTo = null
        _state.update { SpadesUiState(game, deal = it.deal + 1, players = players, inLobby = false) }
        drive()
    }

    /** The game in progress, to save when you leave; null in the lobby or once the game is over. */
    fun snapshot(): Pair<Map<String, String>, String>? {
        val ui = _state.value
        if (ui.inLobby || ui.game.phase == SpadesPhase.GameOver) return null
        return SpadesSave.write(ui.game, ui.players) to SpadesSave.about(ui.game, ui.players)
    }

    /** Back to the player selection; the game in progress is dropped. */
    fun toLobby() {
        driver?.cancel()
        undoTo = null
        _state.update { it.copy(inLobby = true, canUndo = false) }
    }

    override fun bid(value: Int) {
        val before = game
        val next = SpadesRules.bid(before, SpadesRules.YOU, value)
        if (next === before) return
        undoTo = before
        set(next)
        drive()
    }

    override fun play(card: Card) {
        val before = game
        val next = SpadesRules.play(before, SpadesRules.YOU, card)
        if (next === before) return
        undoTo = before
        set(next)
        drive()
    }

    /** Takes back your last bid or card (and whatever the others did since) within this hand. */
    override fun undo() {
        val back = undoTo ?: return
        if (!canUndo(game)) return
        driver?.cancel()
        undoTo = null
        set(back)
        drive()
    }

    override fun nextHand() {
        if (game.phase != SpadesPhase.HandOver) return
        undoTo = null
        _state.update { it.copy(game = SpadesRules.nextHand(game, random), deal = it.deal + 1, canUndo = false) }
        drive()
    }

    /** A new game at the same table, to [target] points (the last one by default). */
    fun restart(target: Int = this.target) = start(_state.value.players, target, house)

    /** Game speed: takes effect from the next move. */
    fun setSpeed(thinkMillis: Long, trickMillis: Long) {
        this.thinkMillis = thinkMillis
        this.trickMillis = trickMillis
    }

    /** How the computer players bid and play; takes effect from their next move. */
    fun setCpu(style: CpuStyle) {
        cpu = style
    }

    companion object {
        const val THINK_MS = 650L
        const val TRICK_MS = 1_100L
    }
}
