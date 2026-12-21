package com.akagames.app.games.hazari

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.akagames.app.data.GameRecordStore
import com.akagames.app.games.spades.Card
import com.akagames.app.games.spades.Player
import com.akagames.app.games.spades.SpadesPlayers
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlin.random.Random

/** Someone at the table as this phone shows them. */
data class HazariSeat(val player: Player, val computer: Boolean, val connected: Boolean = true)

/**
 * What the Hazari table screen shows. [game] is seen from this phone: seat 0 is always you, the
 * other hands are hidden in a game with friends. [draft] is your arrangement in progress.
 */
data class HazariUiState(
    val game: HazariState? = null,
    val seats: List<HazariSeat> = emptyList(),
    val draft: HazariDraft = HazariDraft(),
    val canUndo: Boolean = false,
    /** Auto-arrange or a hint is being worked out. */
    val thinking: Boolean = false,
    /** Set after Hint when your groups already match the suggestion. */
    val hintMatches: Boolean = false,
    /** When the arrangement timer runs out (System.currentTimeMillis), if there is one. */
    val timerEndsAt: Long? = null,
    val wins: Int? = null,
    val withFriends: Boolean = false,
    /** Whether this phone deals the next hand (with friends only the host does). */
    val canDeal: Boolean = true,
) {
    fun name(seat: Int) = seats.getOrNull(seat)?.player?.name ?: ""
}

/** What the table screen asks of the game. */
interface HazariActions {
    fun tapCard(card: Card)
    fun tapZone(zone: Int)
    fun drop(card: Card, zone: Int, onto: Card?)
    fun sortBy(sort: HazariSort)
    fun undo()
    fun autoArrange()
    fun hint()
    fun clearDraft()
    fun up()
    fun play()
    fun nextDeal()
}

/** Where a game in progress is kept between visits (see SavedGame). */
interface HazariSaver {
    fun save(values: Map<String, String>, about: String)
    fun clear()
}

/**
 * The part shared by a game against the computer and a game with friends: your arrangement while
 * you build it (with Undo, Auto-arrange, Hint and the timer). Subclasses send UP, PLAY and Next deal.
 */
abstract class HazariSeatModel(protected val compute: CoroutineDispatcher) : ViewModel(), HazariActions {
    protected val _ui = MutableStateFlow(HazariUiState())
    val ui: StateFlow<HazariUiState> = _ui.asStateFlow()

    private val undoStack = ArrayDeque<HazariDraft>()
    private var draftKey: String? = null
    private var timer: Job? = null
    private var helper: Job? = null
    var sortPreference = HazariSort.Rank
    var autoArrangePreference = false
    var clock: () -> Long = System::currentTimeMillis

    protected abstract fun submitLock(arrangement: HazariArrangement)
    protected abstract fun submitPlay()
    protected abstract fun submitNextDeal()

    private fun key(g: HazariState) = "${g.dealNumber}:${HazariDeck.codes(g.hands[0].sortedWith(HazariDeck.byRank))}"

    private fun arranging(g: HazariState? = _ui.value.game) = g != null && g.phase == HazariPhase.Arranging && !g.locked[0]

    /** Shows [game] (seen from this phone) and starts a fresh draft when a new deal arrives. */
    protected fun showGame(game: HazariState?, change: (HazariUiState) -> HazariUiState = { it }, restoreDraft: HazariDraft? = null) {
        _ui.update { change(it).copy(game = game) }
        if (game != null && arranging(game) && draftKey != key(game)) startDraft(game, restoreDraft)
        if (!arranging(game)) {
            timer?.cancel()
            helper?.cancel()
            undoStack.clear()
            _ui.update { it.copy(timerEndsAt = null, canUndo = false, thinking = false) }
        }
    }

    protected fun forgetDraft() {
        draftKey = null
        timer?.cancel()
        helper?.cancel()
        undoStack.clear()
    }

    private fun startDraft(g: HazariState, restore: HazariDraft?) {
        draftKey = key(g)
        undoStack.clear()
        val hand = g.hands[0]
        val draft = restore?.takeIf { it.hand.toSet() == hand.toSet() }?.copy(rules = g.rules) ?: HazariDrafts.start(hand, sortPreference, rules = g.rules)
        _ui.update { it.copy(draft = draft, canUndo = false, hintMatches = false) }
        if (restore == null && autoArrangePreference) autoArrange(recordUndo = false)
        timer?.cancel()
        if (g.arrangeSeconds > 0) {
            val ends = clock() + g.arrangeSeconds * 1_000L
            _ui.update { it.copy(timerEndsAt = ends) }
            val k = draftKey
            timer = viewModelScope.launch {
                delay(g.arrangeSeconds * 1_000L)
                if (draftKey == k && arranging()) timeUp()
            }
        } else {
            _ui.update { it.copy(timerEndsAt = null) }
        }
    }

    /** The timer ran out: lock what you have if it's legal, otherwise the suggested groups. */
    private suspend fun timeUp() {
        val d = _ui.value.draft
        if (d.valid) { submitLock(d.arrangement); return }
        val game = _ui.value.game ?: return
        val arr = withContext(compute) { HazariAi.suggest(game.hands[0], game.deals, game.rules) }
        if (arranging()) submitLock(arr)
    }

    private fun edit(recordUndo: Boolean = true, change: (HazariDraft) -> HazariDraft) {
        if (!arranging()) return
        val before = _ui.value.draft
        val after = change(before)
        if (after == before) return
        val moved = after.groups != before.groups || after.tray != before.tray
        if (moved && recordUndo) {
            undoStack.addLast(before.copy(selected = null, hint = emptyList(), hintGroup = -1))
            if (undoStack.size > 60) undoStack.removeFirst()
        }
        _ui.update { it.copy(draft = after, canUndo = undoStack.isNotEmpty(), hintMatches = if (moved) false else it.hintMatches) }
    }

    override fun tapCard(card: Card) = edit { HazariDrafts.tapCard(it, card) }
    override fun tapZone(zone: Int) = edit { HazariDrafts.tapZone(it, zone) }
    override fun drop(card: Card, zone: Int, onto: Card?) = edit { HazariDrafts.move(it, card, zone, onto) }
    override fun sortBy(sort: HazariSort) {
        sortPreference = sort
        _ui.update { it.copy(draft = HazariDrafts.withSort(it.draft, sort)) }
    }

    override fun clearDraft() = edit { HazariDrafts.clear(it) }

    override fun undo() {
        if (!arranging()) return
        val back = undoStack.removeLastOrNull() ?: return
        _ui.update { it.copy(draft = HazariDrafts.withSort(back, it.draft.sort), canUndo = undoStack.isNotEmpty(), hintMatches = false) }
    }

    private fun withSuggestion(action: (HazariArrangement) -> Unit) {
        val game = _ui.value.game ?: return
        if (!arranging(game) || helper?.isActive == true) return
        val hand = game.hands[0]
        val k = draftKey
        helper = viewModelScope.launch {
            _ui.update { it.copy(thinking = true) }
            try {
                val arr = withContext(compute) { HazariAi.suggest(hand, game.deals, game.rules) }
                if (draftKey == k) action(arr)
            } finally {
                _ui.update { it.copy(thinking = false) }
            }
        }
    }

    private fun autoArrange(recordUndo: Boolean) = withSuggestion { arr -> edit(recordUndo) { HazariDrafts.apply(it, arr) } }

    override fun autoArrange() = autoArrange(recordUndo = true)

    override fun hint() = withSuggestion { arr ->
        val d = HazariDrafts.hint(_ui.value.draft, arr)
        _ui.update { it.copy(draft = d, hintMatches = d.hintGroup < 0) }
    }

    override fun up() {
        val d = _ui.value.draft
        if (!arranging() || !d.valid) return
        submitLock(d.arrangement)
    }

    override fun play() = submitPlay()
    override fun nextDeal() = submitNextDeal()

    override fun onCleared() {
        timer?.cancel()
        helper?.cancel()
    }
}

/**
 * A match against three computer players. Seat 0 is you; the computer seats arrange and play by
 * themselves (see [HazariTable]). The match is saved after every change, so it can be resumed even
 * if the app is closed unexpectedly; it is cleared once the match is over.
 */
class HazariViewModel(
    private val records: GameRecordStore,
    private val random: Random,
    private val saver: HazariSaver? = null,
    compute: CoroutineDispatcher = Dispatchers.Default,
    private val saveDelayMillis: Long = 400,
) : HazariSeatModel(compute) {
    private var level = HazariLevel.Medium
    var autoPlayMine = false
    private var recordedMatch: HazariState? = null
    private var saveJob: Job? = null

    private val table = HazariTable(
        scope = viewModelScope,
        random = random,
        autoArrange = { it != HazariRules.YOU },
        autoPlay = { it != HazariRules.YOU || autoPlayMine },
        level = { level },
        onChange = ::onGame,
        compute = compute,
    )

    init {
        viewModelScope.launch { records.markPlayed(HazariGame.ID) }
    }

    /** Not observable: screens should read [ui] instead, so they redraw when a match starts or resumes. */
    val inMatch: Boolean get() = _ui.value.game != null

    /** Exposed for tests: the true table. */
    val game: HazariState? get() = table.state

    fun setTiming(timing: HazariTiming) {
        table.timing = timing
    }

    fun setLevel(l: HazariLevel) {
        level = l
    }

    /** Three computer players picked at random from the app's cast, around you. */
    fun pickOpponents(): List<Player> = SpadesPlayers.cast.shuffled(random).take(3)

    /** A new match. */
    fun start(you: Player, opponents: List<Player>, level: HazariLevel, target: Int, arrangeSeconds: Int, rules: HazariRuleSet = HazariRuleSet.STANDARD) {
        this.level = level
        recordedMatch = null
        forgetDraft()
        val seats = listOf(HazariSeat(you, computer = false)) + opponents.map { HazariSeat(it, computer = true) }
        _ui.update { HazariUiState(seats = seats) }
        table.start(HazariRules.newMatch(random, target, arrangeSeconds, rules = rules))
    }

    /** Carries on with a saved match; false if [values] can't be used. */
    fun resume(values: Map<String, String>, you: Player): Boolean {
        val game = HazariSave.read(values) ?: return false
        if (game.phase == HazariPhase.MatchOver) return false
        val opponents = (1..3).map { SpadesPlayers.byId(values["p$it"]) ?: return false }
        level = HazariLevel.entries.firstOrNull { it.name == values["level"] } ?: HazariLevel.Medium
        recordedMatch = null
        forgetDraft()
        val draft = values["draft"]?.let { readDraft(it, game.hands[0]) }
        val seats = listOf(HazariSeat(you, computer = false)) + opponents.map { HazariSeat(it, computer = true) }
        _ui.update { HazariUiState(seats = seats) }
        pendingDraft = draft
        table.start(game)
        return true
    }

    private var pendingDraft: HazariDraft? = null

    /** Back to Hazari's menu; the match stays saved to resume. */
    fun leaveMatch() {
        flushSave()
        table.stop()
        forgetDraft()
        _ui.update { HazariUiState() }
    }

    fun updateYou(you: Player) {
        _ui.update { s -> if (s.seats.isEmpty()) s else s.copy(seats = listOf(s.seats[0].copy(player = you)) + s.seats.drop(1)) }
    }

    private fun onGame(state: HazariState) {
        val restore = pendingDraft
        pendingDraft = null
        showGame(state, restoreDraft = restore)
        if (state.phase == HazariPhase.MatchOver) {
            saveJob?.cancel()
            saver?.clear()
            if (recordedMatch == null) {
                recordedMatch = state
                if (HazariRules.YOU in state.winners) {
                    viewModelScope.launch {
                        val wins = records.increment(HazariGame.ID)
                        _ui.update { it.copy(wins = wins) }
                    }
                }
            }
        } else {
            scheduleSave()
        }
    }

    private fun scheduleSave() {
        if (saver == null) return
        saveJob?.cancel()
        saveJob = viewModelScope.launch {
            delay(saveDelayMillis)
            flushSave()
        }
    }

    /** Writes the match now (also called when leaving). */
    fun flushSave() {
        saveJob?.cancel()
        val (values, about) = snapshot() ?: return
        saver?.save(values, about)
    }

    /** The match as saved-game values, or null when there is none in progress. */
    fun snapshot(): Pair<Map<String, String>, String>? {
        val g = table.state ?: return null
        if (g.phase == HazariPhase.MatchOver) return null
        val ui = _ui.value
        if (ui.seats.size != 4) return null
        val values = HazariSave.write(g) + mapOf(
            "p1" to ui.seats[1].player.id,
            "p2" to ui.seats[2].player.id,
            "p3" to ui.seats[3].player.id,
            "level" to level.name,
        ) + (if (g.phase == HazariPhase.Arranging && !g.locked[0]) mapOf("draft" to writeDraft(ui.draft)) else emptyMap())
        return values to HazariSave.about(g, ui.seats.map { it.player.name })
    }

    private fun writeDraft(d: HazariDraft) = (d.groups + listOf(d.tray)).joinToString("|") { HazariDeck.codes(it) }

    private fun readDraft(text: String, hand: List<Card>): HazariDraft? {
        val parts = text.split('|')
        if (parts.size != 5) return null
        val zones = parts.map { HazariDeck.parseList(it) ?: return null }
        val all = zones.flatten()
        if (all.size != 13 || all.toSet() != hand.toSet()) return null
        if ((0..3).any { zones[it].size > HazariArrangements.SIZES[it] }) return null
        return HazariDrafts.withSort(HazariDraft(hand = hand, groups = zones.take(4), tray = zones[4], sort = sortPreference), sortPreference)
    }

    override fun submitLock(arrangement: HazariArrangement) {
        table.lock(HazariRules.YOU, arrangement)
    }

    override fun submitPlay() {
        table.play(HazariRules.YOU)
    }

    override fun submitNextDeal() {
        table.nextDeal()
    }

    /** Re-checks whose turn it is (after the Auto-play setting changes). */
    fun refresh() = table.drive()

    override fun onCleared() {
        flushSave()
        table.stop()
        super.onCleared()
    }
}
