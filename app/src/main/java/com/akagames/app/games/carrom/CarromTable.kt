package com.akagames.app.games.carrom

import androidx.compose.runtime.withFrameNanos
import com.akagames.app.games.spades.Player
import com.akagames.app.games.spades.SpadesPlayers
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.channels.BufferOverflow
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlin.coroutines.CoroutineContext
import kotlin.math.PI
import kotlin.random.Random

/** Who plays a seat: someone holding this phone, the computer (on this phone), or another phone. */
enum class SeatKind { Here, Computer, Away }

data class CarromSeat(val player: Player, val kind: SeatKind, val connected: Boolean = true) {
    companion object {
        /** The other people on one phone. */
        fun guest(seat: Int) = Player("Player ${seat + 1}", null, 0, "guest$seat")
    }
}

enum class CarromPhase {
    /** Nothing set up yet. */
    Idle,

    /** The player whose turn it is places the striker and aims. */
    Aiming,

    /** The shot is running. */
    Moving,

    /** On a friend's phone: the shot is over and the host's decision is on its way. */
    Waiting,
    Over,
}

/** The shot being lined up, as the player making it sees it. */
data class CarromAim(
    val x: Double = CarromBoard.CENTRE,
    val angle: Double = -PI / 2,
    val power: Double = 0.0,
    /** The striker is being pulled back. */
    val pulling: Boolean = false,
    /** A coin is in the way of the striker here. */
    val blocked: Boolean = false,
)

/** What the referee just said, and who about. [id] grows, so the same call twice is still news. */
data class CarromNews(val id: Int, val calls: List<CarromCall>, val seat: Int)

data class CarromUi(
    val match: CarromMatch = CarromMatch(CarromRules()),
    val seats: List<CarromSeat> = emptyList(),
    val phase: CarromPhase = CarromPhase.Idle,
    val paused: Boolean = false,
    val aim: CarromAim = CarromAim(),
    val news: CarromNews? = null,
    val level: CarromLevel = CarromLevel.Easy,
) {
    val seat get() = seats.getOrNull(match.turn)

    /** Someone holding this phone may place and shoot now. */
    val canAim get() = phase == CarromPhase.Aiming && !paused && seat?.kind == SeatKind.Here

    /**
     * The same without the shot being lined up, which changes with every touch of the finger: for
     * whatever does not show it, so that aiming redraws the aim and not the whole screen.
     */
    fun steady() = if (aim == NO_AIM) this else copy(aim = NO_AIM)

    /** The seat this phone plays, when it is only one: with several people here there is no "you". */
    val mySeat: Int? get() = seats.indices.singleOrNull { seats[it].kind == SeatKind.Here }

    private companion object {
        val NO_AIM = CarromAim()
    }
}

/** A piece on its way down a pocket. [age] is in seconds. */
data class Sinking(val piece: Int, val pocket: Int, val x: Double, val y: Double, val age: Float)

/** Everything that moves, for drawing one frame. */
class TableFrame(
    val x: FloatArray,
    val y: FloatArray,
    val on: BooleanArray,
    val sinking: List<Sinking> = emptyList(),
    /** Pieces just put back on the board, and how long ago in seconds. */
    val returning: Map<Int, Float> = emptyMap(),
)

/** Moments to hear and feel. */
sealed interface CarromFx {
    data class Strike(val power: Double) : CarromFx
    data class Hit(val speed: Double, val cushion: Boolean) : CarromFx
    data class Pocket(val piece: Int) : CarromFx
    data class Call(val news: CarromNews, val match: CarromMatch, val turnPassed: Boolean) : CarromFx
}

/** How a table on the network is told what happens here. */
interface CarromLink {
    /** The host decides what each shot meant; a friend's phone waits to hear. */
    val isHost: Boolean

    /** A shot has just been played on this phone. */
    fun onShot(seat: Int, number: Int, shot: CarromShot)

    fun onAim(seat: Int, number: Int, aim: CarromAim)

    /** The host has judged a shot. */
    fun onJudged()
}

/**
 * One table: the board, the match and whoever sits round it. It runs the physics in real time, asks
 * the computer for its shots, lets [CarromReferee] judge each one and passes the turn on. The screen,
 * a saved game and friends' phones all go through here, so they all play by the same rules.
 */
class CarromTable(
    private val scope: CoroutineScope,
    private val random: Random,
    /** Where the animation runs and what wakes it for each frame. */
    private val frames: CoroutineContext,
    /** Where the computer thinks. */
    private val compute: CoroutineContext,
    private val link: CarromLink? = null,
    private val onVerdict: (before: CarromMatch, seat: Int, sunk: List<Int>, verdict: CarromVerdict) -> Unit = { _, _, _, _ -> },
) {
    class Snapshot(val match: CarromMatch, val world: CarromWorld, val seats: List<CarromSeat>, val first: Int, val level: CarromLevel)

    private val _ui = MutableStateFlow(CarromUi())
    val ui: StateFlow<CarromUi> = _ui.asStateFlow()
    private val _frame = MutableStateFlow(frameOf(CarromWorld()))
    val frame: StateFlow<TableFrame> = _frame.asStateFlow()
    private val _fx = MutableSharedFlow<CarromFx>(extraBufferCapacity = 64, onBufferOverflow = BufferOverflow.DROP_OLDEST)
    val fx: SharedFlow<CarromFx> = _fx.asSharedFlow()

    var pace = CarromPace.Normal

    /** With friends: how long a player may take before the computer plays the shot for them. */
    var turnMillis: Long? = null

    /** The board. While a shot runs it moves; [rest] is how it was before. */
    private var world = CarromWorld()
    private var rest = CarromWorld()
    private var running: CarromShot? = null
    private val sunk = mutableListOf<Int>()
    private var first = 0
    private var newsId = 0

    /** Runs the shot, then the referee; one at a time. */
    private var play: Job? = null
    private var think: Job? = null
    private var clock: Job? = null

    /** Friends' phones: what the host has said that is still to be shown, in order. */
    private val inbox = ArrayDeque<() -> Unit>()

    val isBusy: Boolean get() = play?.isActive == true || think?.isActive == true

    // ---------------------------------------------------------------------------------------------
    // Starting and stopping
    // ---------------------------------------------------------------------------------------------

    fun start(rules: CarromRules, seats: List<CarromSeat>, level: CarromLevel, first: Int = 0) {
        stop()
        this.first = first
        world = CarromWorld.rack(rules.mode.hasQueen, random)
        open(CarromReferee.newMatch(rules, seats.size, first), seats, level)
    }

    /** The same match again; the other side breaks. */
    fun rematch() {
        val u = _ui.value
        if (u.phase == CarromPhase.Idle) return
        start(u.match.rules, u.seats, u.level, (first + 1) % u.match.players)
    }

    /** The same match from the start, with the same side breaking. */
    fun restart() {
        val u = _ui.value
        if (u.phase != CarromPhase.Idle) start(u.match.rules, u.seats, u.level, first)
    }

    fun restore(s: Snapshot) {
        stop()
        first = s.first
        world = s.world.copy()
        open(s.match, s.seats, s.level)
    }

    /** The game as it stands; a shot still running is played out first. Null when there is none in progress. */
    fun snapshot(): Snapshot? {
        val u = _ui.value
        if (u.phase == CarromPhase.Idle || u.match.isOver) return null
        var match = u.match
        val w = world.copy()
        if (u.phase == CarromPhase.Moving) {
            val fell = sunk + w.settle().filterIsInstance<PhysicsEvent.Sunk>().map { it.piece }
            match = CarromReferee.judge(match, w, fell).match
            if (match.isOver) return null
        }
        return Snapshot(match, w, u.seats, first, u.level)
    }

    fun stop() {
        play?.cancel(); think?.cancel(); clock?.cancel()
        inbox.clear()
        sunk.clear()
        running = null
        _ui.value = CarromUi()
    }

    /** Freezes everything, in the middle of a shot too. */
    fun pause() {
        val u = _ui.value
        if (u.paused || u.phase == CarromPhase.Idle || u.phase == CarromPhase.Over) return
        play?.cancel(); think?.cancel(); clock?.cancel()
        _ui.update { it.copy(paused = true, aim = it.aim.copy(pulling = false, power = 0.0)) }
    }

    fun resume() {
        if (!_ui.value.paused) return
        _ui.update { it.copy(paused = false) }
        if (_ui.value.phase == CarromPhase.Moving) run() else beginTurn()
    }

    private fun open(match: CarromMatch, seats: List<CarromSeat>, level: CarromLevel) {
        running = null
        sunk.clear()
        rest = world.copy()
        _frame.value = frameOf(world)
        _ui.value = CarromUi(match, seats, CarromPhase.Aiming, aim = freshAim(match), level = level)
        beginTurn()
    }

    /** People come and go at a table with friends. */
    fun setSeats(seats: List<CarromSeat>) {
        val before = _ui.value
        if (before.phase == CarromPhase.Idle || before.seats == seats) return
        _ui.update { it.copy(seats = seats) }
        if (before.phase == CarromPhase.Aiming && before.seat?.kind != _ui.value.seat?.kind) beginTurn()
    }

    fun setLevel(level: CarromLevel) = _ui.update { it.copy(level = level) }

    // ---------------------------------------------------------------------------------------------
    // Lining up a shot
    // ---------------------------------------------------------------------------------------------

    private fun freshAim(match: CarromMatch, x: Double = CarromBoard.CENTRE): CarromAim {
        val at = CarromReferee.nearestPlace(world, match.side(), x)
        return CarromAim(x = at ?: x, blocked = at == null)
    }

    /** Slides the striker along the base line. It can pass over coins but not be shot from there. */
    fun place(x: Double) {
        if (!_ui.value.canAim) return
        val low = CarromBoard.CENTRE - CarromBoard.BASE_REACH
        val at = x.coerceIn(low, low + CarromBoard.BASE_REACH * 2)
        _ui.update { it.copy(aim = it.aim.copy(x = at, blocked = !CarromReferee.canPlace(world, it.match.side(), at))) }
        tellAim()
    }

    /** Lets go of the slider: a striker left on a coin moves to the nearest free place. */
    fun placed() {
        val u = _ui.value
        if (!u.canAim || !u.aim.blocked) return
        CarromReferee.nearestPlace(world, u.match.side(), u.aim.x)?.let { place(it) }
    }

    fun aim(angle: Double, power: Double) {
        val u = _ui.value
        if (!u.canAim || u.aim.blocked) return
        _ui.update { it.copy(aim = it.aim.copy(angle = angle, power = power.coerceIn(0.0, 1.0), pulling = true)) }
        tellAim()
    }

    fun cancelAim() {
        _ui.update { it.copy(aim = it.aim.copy(power = 0.0, pulling = false)) }
        if (_ui.value.canAim) tellAim()
    }

    /** Shoots with the aim as it is; false if that isn't allowed. */
    fun release(): Boolean {
        val u = _ui.value
        if (!u.canAim || !u.aim.pulling) return false
        return fire(CarromShot(u.aim.x, u.aim.angle, u.aim.power))
    }

    private fun tellAim() {
        val u = _ui.value
        link?.onAim(u.match.turn, u.match.shots, u.aim)
    }

    /** Where the striker would go, for the aiming line. As the player shooting sees it. */
    fun preview(aim: CarromAim): AimPreview = aimPreview(rest.seenFrom(_ui.value.match.side()), aim.x, CarromBoard.BASE_Y, aim.angle)

    private fun beginTurn() {
        think?.cancel(); clock?.cancel()
        val u = _ui.value
        if (u.phase != CarromPhase.Aiming || u.paused) return
        if (link != null && !link.isHost) return
        if (u.seat?.kind == SeatKind.Computer) return think()
        val limit = turnMillis ?: return
        // Time's up: the computer plays this one, so the others aren't left waiting.
        clock = scope.launch { delay(limit); think() }
    }

    private fun think() {
        think?.cancel()
        think = scope.launch(frames) {
            val u = _ui.value
            val board = world.copy()
            val started = withFrameNanos { it }
            val seed = random.nextInt()
            val shot = withContext(compute) { CarromAi.choose(u.match, board, u.level, Random(seed), cancelled = { !isActive }) }
            val spent = (withFrameNanos { it } - started) / 1_000_000
            delay((pace.thinkMillis - spent).coerceAtLeast(0))
            // Slides the striker over, then pulls back, for everyone to see.
            val from = _ui.value.aim.x
            animate(pace.thinkMillis / 2) { t -> show(CarromAim(from + (shot.x - from) * t, shot.angle)) }
            animate(pace.thinkMillis * 2 / 3) { t -> show(CarromAim(shot.x, shot.angle, shot.power * t, pulling = true)) }
            fire(shot)
        }
    }

    private fun show(aim: CarromAim) {
        _ui.update { it.copy(aim = aim) }
        tellAim()
    }

    private suspend fun animate(millis: Long, step: (Double) -> Unit) {
        val start = withFrameNanos { it }
        while (true) {
            val t = ((withFrameNanos { it } - start) / 1e6 / millis.coerceAtLeast(1)).coerceIn(0.0, 1.0)
            step(t * t * (3 - 2 * t))
            if (t >= 1.0) return
        }
    }

    // ---------------------------------------------------------------------------------------------
    // The shot
    // ---------------------------------------------------------------------------------------------

    private fun fire(shot: CarromShot, tell: Boolean = true): Boolean {
        val u = _ui.value
        if (u.phase != CarromPhase.Aiming || u.paused || !CarromReferee.isLegal(u.match, world, shot)) return false
        clock?.cancel()
        rest = world.copy()
        sunk.clear()
        running = shot
        world.shoot(u.match.side(), shot)
        _ui.update { it.copy(phase = CarromPhase.Moving, aim = it.aim.copy(x = shot.x, pulling = false), news = null) }
        _fx.tryEmit(CarromFx.Strike(shot.power))
        if (tell) link?.onShot(u.match.turn, u.match.shots, shot)
        run()
        // Last, because the computer's own turn is the one that got us here.
        think?.cancel()
        return true
    }

    private fun run() {
        play?.cancel()
        play = scope.launch(frames) {
            move()
            delay(BEAT)
            settled()
        }
    }

    private suspend fun move() {
        val events = mutableListOf<PhysicsEvent>()
        val px = DoubleArray(Pieces.COUNT)
        val py = DoubleArray(Pieces.COUNT)
        var sinking = _frame.value.sinking
        var last = withFrameNanos { it }
        var owed = 0.0
        while (world.moving || sinking.isNotEmpty()) {
            val now = withFrameNanos { it }
            // Follows the clock, not the frames; after a real stall it carries on instead of jumping.
            val dt = ((now - last) / 1e9).coerceIn(0.0, MAX_CATCH_UP)
            last = now
            owed += dt
            world.x.copyInto(px); world.y.copyInto(py)
            while (owed >= CarromWorld.DT) {
                world.x.copyInto(px); world.y.copyInto(py)
                if (world.moving) world.step(events)
                owed -= CarromWorld.DT
            }
            sinking = sinking.map { it.copy(age = it.age + dt.toFloat()) }.filter { it.age < SINK_SECONDS }
            var hit = 0.0
            var cushion = 0.0
            for (e in events) when (e) {
                is PhysicsEvent.Hit -> if (e.b < 0) cushion = maxOf(cushion, e.speed) else hit = maxOf(hit, e.speed)
                is PhysicsEvent.Sunk -> {
                    sunk += e.piece
                    sinking = sinking + Sinking(e.piece, e.pocket, e.x, e.y, 0f)
                    _fx.tryEmit(CarromFx.Pocket(e.piece))
                }
            }
            if (hit > QUIET) _fx.tryEmit(CarromFx.Hit(hit, cushion = false))
            if (cushion > QUIET) _fx.tryEmit(CarromFx.Hit(cushion, cushion = true))
            events.clear()
            // Between the last two steps, so the motion is even at any frame rate.
            val t = owed / CarromWorld.DT
            _frame.value = TableFrame(
                FloatArray(Pieces.COUNT) { (px[it] + (world.x[it] - px[it]) * t).toFloat() },
                FloatArray(Pieces.COUNT) { (py[it] + (world.y[it] - py[it]) * t).toFloat() },
                world.on.copyOf(),
                sinking,
            )
        }
    }

    private suspend fun settled() {
        if (link != null && !link.isHost) {
            _ui.update { it.copy(phase = CarromPhase.Waiting) }
            readInbox()
            return
        }
        val before = _ui.value.match
        val fell = sunk.toList()
        val verdict = CarromReferee.judge(before, world, fell)
        onVerdict(before, before.turn, fell, verdict)
        accept(verdict.match, verdict.calls, verdict.returned.toSet())
        link?.onJudged()
        showReturning(verdict.returned)
    }

    /** The match after a shot, and the next turn. */
    private fun accept(match: CarromMatch, calls: List<CarromCall>, returned: Set<Int>) {
        val before = _ui.value
        running = null
        sunk.clear()
        rest = world.copy()
        val news = CarromNews(++newsId, calls, before.match.turn)
        val passed = match.turn != before.match.turn
        _frame.value = frameOf(world, returned.associateWith { 0f })
        _ui.update {
            it.copy(
                match = match,
                phase = if (match.isOver) CarromPhase.Over else CarromPhase.Aiming,
                // Another shot starts from where the last one did.
                aim = freshAim(match, if (passed) CarromBoard.CENTRE else before.aim.x),
                news = news,
            )
        }
        _fx.tryEmit(CarromFx.Call(news, match, passed))
        beginTurn()
    }

    /** Coins put back drop onto the board from above. */
    private suspend fun showReturning(pieces: List<Int>) {
        if (pieces.isEmpty()) return
        val start = withFrameNanos { it }
        while (_ui.value.phase != CarromPhase.Moving) {
            val age = (withFrameNanos { it } - start) / 1e9f
            if (_ui.value.phase == CarromPhase.Moving) return
            _frame.value = frameOf(world, if (age >= RETURN_SECONDS) emptyMap() else pieces.associateWith { age })
            if (age >= RETURN_SECONDS) return
        }
    }

    // ---------------------------------------------------------------------------------------------
    // Friends' phones
    // ---------------------------------------------------------------------------------------------

    /** Host: a friend's phone has played its shot. False if it wasn't theirs to play. */
    fun shotFrom(seat: Int, number: Int, shot: CarromShot): Boolean {
        val u = _ui.value
        if (u.match.turn != seat || u.match.shots != number || u.seat?.kind != SeatKind.Away) return false
        return fire(shot).also { if (it) think?.cancel() }
    }

    /** Someone else is lining up a shot. */
    fun aimFrom(seat: Int, number: Int, aim: CarromAim) {
        val u = _ui.value
        if (u.phase != CarromPhase.Aiming || u.match.turn != seat || u.match.shots != number || u.seat?.kind == SeatKind.Here || think?.isActive == true) return
        _ui.update { it.copy(aim = aim) }
    }

    /** Host: what a phone needs to show the table: the board before any running shot, and that shot. */
    fun shared(): Triple<CarromMatch, CarromWorld, CarromShot?> = Triple(_ui.value.match, rest, running)

    /** Friend's phone: another player's shot, from the host. */
    fun hearShot(number: Int, shot: CarromShot) = hear {
        val u = _ui.value
        if (u.phase == CarromPhase.Aiming && u.match.shots == number) fire(shot, tell = false)
    }

    /** Friend's phone: where things stand, from the host. This always wins over what the phone worked out itself. */
    fun hearState(match: CarromMatch, board: CarromWorld, calls: List<CarromCall>, returned: Set<Int>, seats: List<CarromSeat>, level: CarromLevel) {
        // Too far behind (the phone was asleep): forget the shots in between.
        if (inbox.size > 5) { inbox.clear(); play?.cancel(); _ui.update { it.copy(phase = CarromPhase.Waiting) } }
        hear {
            val u = _ui.value
            world = board.copy()
            if (u.phase == CarromPhase.Idle || calls.isEmpty() || match.shots <= u.match.shots) {
                val same = u.phase != CarromPhase.Idle && match == u.match && u.phase == CarromPhase.Aiming
                rest = world.copy()
                running = null
                sunk.clear()
                _frame.value = frameOf(world)
                _ui.value = CarromUi(
                    match, seats, if (match.isOver) CarromPhase.Over else CarromPhase.Aiming,
                    aim = if (same) u.aim else freshAim(match), level = level,
                )
            } else {
                _ui.update { it.copy(seats = seats) }
                accept(match, calls, returned)
                if (returned.isNotEmpty()) scope.launch(frames) { showReturning(returned.toList()) }
            }
        }
    }

    private fun hear(what: () -> Unit) {
        inbox.addLast(what)
        readInbox()
    }

    private fun readInbox() {
        while (inbox.isNotEmpty() && _ui.value.phase != CarromPhase.Moving) inbox.removeFirst()()
    }

    private fun frameOf(w: CarromWorld, returning: Map<Int, Float> = emptyMap()) =
        TableFrame(FloatArray(Pieces.COUNT) { w.x[it].toFloat() }, FloatArray(Pieces.COUNT) { w.y[it].toFloat() }, w.on.copyOf(), returning = returning)

    companion object {
        /** A breath between the last coin stopping and the call, in ms. */
        const val BEAT = 220L
        const val SINK_SECONDS = 0.32f
        const val RETURN_SECONDS = 0.4f
        private const val MAX_CATCH_UP = 0.1

        /** Touches softer than this make no sound. */
        private const val QUIET = 25.0

        /** You against the computer, with a computer partner when there are four. */
        fun computerSeats(you: Player, players: Int, random: Random): List<CarromSeat> {
            val cast = SpadesPlayers.cast.shuffled(random)
            return List(players) { if (it == 0) CarromSeat(you, SeatKind.Here) else CarromSeat(cast[it], SeatKind.Computer) }
        }

        fun phoneSeats(you: Player, players: Int): List<CarromSeat> = List(players) { CarromSeat(if (it == 0) you else CarromSeat.guest(it), SeatKind.Here) }
    }
}
