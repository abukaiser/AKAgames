package com.akagames.app.games.carrom

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.VolumeOff
import androidx.compose.material.icons.automirrored.filled.VolumeUp
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.changedToUpIgnoreConsumed
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.setProgress
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.akagames.app.games.spades.Portrait
import com.akagames.app.games.spades.RoundIconButton
import com.akagames.app.games.spades.tablePanel
import com.akagames.app.games.spades.tableSp
import com.akagames.app.sound.Sfx
import com.akagames.app.theme.LocalReducedMotion
import com.akagames.app.ui.AkaIcons
import com.akagames.app.ui.GameHaptics
import com.akagames.app.ui.GameSound
import kotlinx.coroutines.delay
import kotlin.math.PI
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.random.Random

/** What the buttons around the table do. */
internal class PlayActions(
    val onMenu: () -> Unit,
    val onResume: () -> Unit,
    val onRestart: (() -> Unit)?,
    val onSettings: () -> Unit,
    val onHelp: () -> Unit,
    val onQuit: () -> Unit,
    val onPlayAgain: (() -> Unit)?,
    val onSound: () -> Unit,
)

/**
 * The table: who is playing and the scores on top, the board in the middle, and the striker's slider,
 * the power and the buttons underneath. [seated] is the seat this phone is held by, or null when
 * people share it; the board then turns to whoever is next.
 */
@Composable
internal fun CarromPlay(
    table: CarromTable,
    /** The table as it is now, the aim with it. Only what shows the aim reads it as it changes. */
    live: State<CarromUi>,
    frame: State<TableFrame>,
    settings: CarromSettings,
    actions: PlayActions,
    /** Friends: the menu is open over a match that carries on. */
    menuOpen: Boolean = live.value.paused,
    quitLabel: String = "Quit match",
) {
    val ui by rememberSteady(live)
    if (ui.seats.size != ui.match.players) return
    val shared = ui.mySeat == null
    // With the phone flat between two people it is the whole screen that turns, and the board stays put.
    val facing = shared && settings.seating == Seating.Facing && ui.match.players == 2
    val viewer = if (shared) ui.match.turn else ui.mySeat!!
    val side = ui.match.side(viewer)
    val quarters = rememberTurning(side, snap = facing || LocalReducedMotion.current)

    Box(Modifier.fillMaxSize().graphicsLayer { rotationZ = if (facing && ui.match.turn == 1) 180f else 0f }) {
        BoxWithConstraints(Modifier.fillMaxSize().padding(horizontal = 6.dp, vertical = 4.dp)) {
            val wide = maxWidth > maxHeight
            val low = maxHeight < 620.dp
            val tall = maxHeight
            if (wide) {
                Row(Modifier.fillMaxSize(), verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Players(ui, viewer = ui.mySeat ?: 0, coins = settings.coins, low = true)
                        Controls(table, ui, live, settings, actions, low)
                    }
                    Spacer(Modifier.width(8.dp))
                    Board(table, ui, live, frame, settings, side, quarters, Modifier.size(tall))
                }
            } else {
                // Lying between two people, the board stays exactly where it is when the rest turns round it,
                // so what is above it must be as tall as what is below.
                var below by remember { mutableIntStateOf(0) }
                val above = if (facing) with(LocalDensity.current) { below.toDp() } else 0.dp
                Column(Modifier.fillMaxSize(), horizontalAlignment = Alignment.CenterHorizontally) {
                    Box(Modifier.heightIn(min = above)) { Players(ui, viewer = ui.mySeat ?: 0, coins = settings.coins, low = low, large = tall > 760.dp) }
                    BoxWithConstraints(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
                        Board(table, ui, live, frame, settings, side, quarters, Modifier.size(minOf(maxWidth, maxHeight)))
                    }
                    Box(Modifier.onSizeChanged { below = it.height }) { Controls(table, ui, live, settings, actions, low) }
                }
            }
        }
        if (menuOpen && ui.phase != CarromPhase.Over) PauseMenu(ui, actions, quitLabel)
        if (ui.phase == CarromPhase.Over) ResultPanel(ui, actions, quitLabel)
    }
}

/** [live] without the aim: it only changes when something other than the aim does. */
@Composable
internal fun rememberSteady(live: State<CarromUi>): State<CarromUi> = remember(live) { derivedStateOf { live.value.steady() } }

/** What [turnText] says now, changing only when the words do. */
@Composable
private fun rememberTurnText(live: State<CarromUi>): State<String> = remember(live) { derivedStateOf { turnText(live.value) } }

/** The side at the bottom of the screen, turning over to the next one the short way round. */
@Composable
private fun rememberTurning(side: Int, snap: Boolean): () -> Float {
    val turned = remember { Animatable(side.toFloat()) }
    LaunchedEffect(side, snap) {
        val now = turned.value
        // The nearest angle that shows this side; 4 quarters is all the way round.
        val target = side + 4 * ((now - side) / 4f).let { kotlin.math.floor(it + 0.5f) }
        if (snap) turned.snapTo(target) else turned.animateTo(target, tween(650, easing = FastOutSlowInEasing))
    }
    return { turned.value }
}

// ---------------------------------------------------------------------------------------------
// The board
// ---------------------------------------------------------------------------------------------

@Composable
private fun Board(table: CarromTable, ui: CarromUi, live: State<CarromUi>, frame: State<TableFrame>, settings: CarromSettings, side: Int, quarters: () -> Float, modifier: Modifier) {
    val canAim = ui.canAim
    val beat = if (canAim && !LocalReducedMotion.current) {
        rememberInfiniteTransition(label = "striker").animateFloat(0f, 1f, infiniteRepeatable(tween(1100), RepeatMode.Restart), label = "beat")
    } else null
    val now by live
    val turn by rememberTurnText(live)
    val describe = "Carrom board. $turn"
    Box(
        modifier
            .testTag("carrom_board")
            .semantics { contentDescription = describe }
            .pointerInput(table) {
                val dead = 10.dp.toPx()
                val reach = min(135.dp.toPx(), size.width * 0.42f)
                awaitEachGesture {
                    val down = awaitFirstDown()
                    if (!now.canAim) return@awaitEachGesture
                    var letGo = false
                    try {
                        while (true) {
                            val change = awaitPointerEvent().changes.firstOrNull { it.id == down.id } ?: break
                            // Slingshot: the shot goes the opposite way to the pull, wherever on the board it began.
                            val pull = change.position - down.position
                            val length = pull.getDistance()
                            if (length > dead) table.aim(atan2(-pull.y, -pull.x).toDouble(), ((length - dead) / (reach - dead)).toDouble())
                            else if (now.aim.pulling) table.cancelAim()
                            change.consume()
                            if (change.changedToUpIgnoreConsumed()) { letGo = true; break }
                        }
                    } finally {
                        // The hand slipped off, or something came over the game: no shot.
                        if (!letGo) table.cancelAim()
                    }
                    if (letGo) table.release()
                }
            },
        contentAlignment = Alignment.Center,
    ) {
        BoardBox(settings.board, quarters, Modifier.fillMaxSize()) { px ->
            val pictures = rememberPieces(settings.coins, settings.striker, px)
            PiecesLayer(frame, pictures, quarters)
            if (ui.phase == CarromPhase.Aiming) {
                val from = ui.match.side()
                // Read while drawing: a moving finger redraws this layer and builds nothing again.
                val preview = remember(table, live, ui.match.shots, ui.match.turn) {
                    derivedStateOf { live.value.aim.let { if (it.pulling && !it.blocked) table.preview(it) else null } }
                }
                Canvas(Modifier.fillMaxSize()) {
                    drawAim(live.value.aim, preview.value, settings.guide, from, canAim, pictures, BoardSpace(size.minDimension, quarters()), beat?.value ?: 0f)
                }
            }
        }
        NewsBanner(ui)
    }
}

/** The referee's call, over the board for a moment, and "Your turn" when it passes to someone here. */
@Composable
private fun NewsBanner(ui: CarromUi) {
    val news = ui.news
    var shown by remember { mutableStateOf<Pair<String, Color>?>(null) }
    var visible by remember { mutableStateOf(false) }
    LaunchedEffect(news?.id) {
        if (news == null) { visible = false; return@LaunchedEffect }
        if (ui.match.isOver) return@LaunchedEffect
        val call = callText(news, ui)
        if (call != null) {
            shown = call
            visible = true
            delay(1500)
            visible = false
            delay(160)
        }
        if (ui.match.turn != news.seat && ui.seat?.kind == SeatKind.Here) {
            shown = (if (ui.mySeat != null) "Your turn" else "${ui.seat?.player?.name}'s turn") to Color.White
            visible = true
            delay(850)
            visible = false
        }
    }
    AnimatedVisibility(visible, enter = fadeIn(tween(140)) + scaleIn(tween(200), 0.8f), exit = fadeOut(tween(160))) {
        val (text, color) = shown ?: return@AnimatedVisibility
        Text(
            text,
            color = color,
            fontWeight = FontWeight.ExtraBold,
            fontSize = tableSp(18.dp),
            lineHeight = tableSp(23.dp),
            textAlign = TextAlign.Center,
            modifier = Modifier
                .padding(24.dp)
                .clip(RoundedCornerShape(14.dp))
                .background(Color(0xE6160B07))
                .border(1.5.dp, color.copy(alpha = 0.7f), RoundedCornerShape(14.dp))
                .padding(horizontal = 18.dp, vertical = 11.dp)
                .testTag("carrom_news")
                .semantics { liveRegion = LiveRegionMode.Polite },
        )
    }
}

/** What to say about a shot, or null when it speaks for itself. */
internal fun callText(news: CarromNews, ui: CarromUi): Pair<String, Color>? {
    val mode = ui.match.rules.mode
    val coins = ui.match.rules.foulCoins
    val extra = when {
        CarromCall.QueenReturned in news.calls && news.calls.first() != CarromCall.QueenReturned -> "\nThe Queen goes back"
        else -> ""
    }
    return when (news.calls.firstOrNull()) {
        CarromCall.StrikerFoul -> when {
            mode == CarromMode.Freestyle -> "Foul! Striker pocketed: −${CarromRules.FOUL_POINTS}"
            coins == 0 -> "Foul! Striker pocketed"
            coins == 1 -> "Foul! Striker pocketed: a coin goes back"
            else -> "Foul! Striker pocketed: $coins coins go back"
        } + extra to CarromRed
        CarromCall.QueenReturned -> "Queen not covered: it goes back" to CarromRed
        CarromCall.QueenTooEarly -> "Too early for the Queen: pocket a coin of yours first" to CarromRed
        CarromCall.QueenFirst -> "The Queen has to be covered before your last coin" to CarromRed
        CarromCall.WrongCoin -> "Foul! That was a rival's coin" to CarromRed
        CarromCall.PaidDebt -> "A penalty coin goes back" to CarromRed
        CarromCall.QueenCovered -> if (mode == CarromMode.Freestyle) "The Queen! +${CarromRules.QUEEN_POINTS}" to CarromGold else "Queen covered!" to CarromGold
        CarromCall.QueenPending -> "The Queen! Now cover it with one of your coins" to CarromGold
        else -> null
    }
}

internal fun turnText(ui: CarromUi): String {
    val name = ui.seat?.player?.name.orEmpty()
    return when (ui.phase) {
        CarromPhase.Idle -> ""
        CarromPhase.Over -> "The match is over"
        CarromPhase.Moving, CarromPhase.Waiting -> if (ui.match.turn == ui.mySeat) "Your shot…" else "$name's shot…"
        CarromPhase.Aiming -> when {
            ui.seat?.kind != SeatKind.Here -> "$name is aiming…"
            ui.aim.blocked -> "A coin is in the way: slide the striker"
            ui.aim.pulling -> "Let go to shoot, or back to the middle to cancel"
            ui.match.queen == QueenState.Pending -> "Cover the Queen with one of your coins"
            else -> "Slide the striker, then pull back on the board"
        }
    }
}

// ---------------------------------------------------------------------------------------------
// The players
// ---------------------------------------------------------------------------------------------

/** Both teams, the one on this phone on the left, with the score between them. */
@Composable
private fun Players(ui: CarromUi, viewer: Int, coins: CoinLook, low: Boolean, large: Boolean = false) {
    val mine = CarromMatch.teamOf(viewer)
    Row(Modifier.widthIn(max = 640.dp).fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        TeamPanel(ui, mine, viewer, coins, low, large, Modifier.weight(1f))
        Column(Modifier.padding(horizontal = 6.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            val free = ui.match.rules.mode == CarromMode.Freestyle
            Text(
                "${ui.match.score(mine)} : ${ui.match.score(1 - mine)}",
                color = Color.White, fontWeight = FontWeight.ExtraBold, fontSize = tableSp(if (low) 20.dp else if (large) 28.dp else 24.dp), maxLines = 1,
                modifier = Modifier.testTag("carrom_score").semantics { contentDescription = "Score ${ui.match.score(mine)} to ${ui.match.score(1 - mine)}" },
            )
            Text(if (free) "to ${ui.match.rules.target}" else "of 9", color = Soft, fontSize = tableSp(11.dp))
        }
        TeamPanel(ui, 1 - mine, viewer, coins, low, large, Modifier.weight(1f))
    }
}

@Composable
private fun TeamPanel(ui: CarromUi, team: Int, viewer: Int, coins: CoinLook, low: Boolean, large: Boolean, modifier: Modifier) {
    val active = ui.match.team == team && !ui.match.isOver
    val left = team == CarromMatch.teamOf(viewer)
    val seats = ui.seats.indices.filter { CarromMatch.teamOf(it) == team }.sortedBy { it != viewer }
    val pair = seats.size > 1
    val picture = if (low) { if (pair) 28.dp else 34.dp } else if (large) { if (pair) 42.dp else 58.dp } else if (pair) 36.dp else 46.dp
    Column(
        modifier
            .tablePanel(RoundedCornerShape(12.dp), if (active) 2.dp else 1.dp, if (active) CarromGold else Color.White.copy(alpha = 0.2f))
            .padding(6.dp)
            .testTag("carrom_team_$team"),
        horizontalAlignment = if (left) Alignment.Start else Alignment.End,
    ) {
        val name = @Composable {
            // With four, the name of whoever's turn it is; it changes as they take turns.
            val seat = seats.firstOrNull { it == ui.match.turn } ?: seats.first()
            val s = ui.seats[seat]
            Text(
                s.player.name, color = if (active) CarromGold else Color.White, fontWeight = FontWeight.Bold,
                fontSize = tableSp(13.dp), maxLines = 1, overflow = TextOverflow.Ellipsis,
            )
            if (!s.connected) Text("Away", color = CarromRed, fontSize = tableSp(10.dp))
            else Coins(ui, team, coins)
        }
        val pictures = @Composable {
            for (i in seats) {
                Box(Modifier.semantics(mergeDescendants = true) { contentDescription = ui.seats[i].player.name + if (ui.match.turn == i && active) ", playing now" else "" }) {
                    val turn = active && ui.match.turn == i
                    Portrait(ui.seats[i].player, picture, if (turn) CarromGold else Color.White.copy(alpha = 0.5f), if (turn) 3.dp else 1.5.dp)
                }
                Spacer(Modifier.width(4.dp))
            }
        }
        Row(verticalAlignment = Alignment.CenterVertically) {
            if (left) pictures()
            Column(Modifier.weight(1f).padding(horizontal = 3.dp), horizontalAlignment = if (left) Alignment.Start else Alignment.End) { name() }
            if (!left) pictures()
        }
    }
}

/** The team's colour and how many are left, or its Freestyle bar; with the Queen once they have it. */
@Composable
private fun Coins(ui: CarromUi, team: Int, look: CoinLook) {
    val m = ui.match
    if (m.rules.mode == CarromMode.Freestyle) {
        val part = (m.points[team].toFloat() / m.rules.target).coerceIn(0f, 1f)
        Box(Modifier.padding(top = 5.dp).fillMaxWidth().height(7.dp).clip(CircleShape).background(Color.White.copy(alpha = 0.18f))) {
            Box(Modifier.fillMaxWidth(part).height(7.dp).clip(CircleShape).background(CarromGold))
        }
        return
    }
    val queen = when (m.queen) {
        QueenState.CoveredBy0 -> team == 0
        QueenState.CoveredBy1 -> team == 1
        QueenState.Pending -> m.team == team
        QueenState.OnBoard -> false
    }
    val colour = if (team == 0) "white" else "black"
    Row(
        Modifier.clearAndSetSemantics { contentDescription = "${m.left[team]} $colour coins left" + if (queen) ", has the Queen" else "" },
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Image(painterResource(if (team == 0) look.white else look.black), null, Modifier.size(16.dp))
        Text("×${m.left[team]}", color = Color.White, fontWeight = FontWeight.Bold, fontSize = tableSp(13.dp), maxLines = 1, softWrap = false, modifier = Modifier.padding(start = 3.dp))
        if (queen) {
            Spacer(Modifier.width(3.dp))
            Image(painterResource(look.queen), null, Modifier.size(16.dp).graphicsLayer { alpha = if (m.queen == QueenState.Pending) 0.55f else 1f })
        }
    }
}

// ---------------------------------------------------------------------------------------------
// The controls
// ---------------------------------------------------------------------------------------------

@Composable
private fun Controls(table: CarromTable, ui: CarromUi, live: State<CarromUi>, settings: CarromSettings, actions: PlayActions, low: Boolean) {
    val turn by rememberTurnText(live)
    val blocked by remember(live) { derivedStateOf { live.value.let { it.aim.blocked && it.canAim } } }
    Column(Modifier.widthIn(max = 640.dp).fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(if (low) 2.dp else 6.dp)) {
        Text(
            turn, color = if (blocked) CarromRed else Color.White, fontWeight = FontWeight.SemiBold, fontSize = tableSp(14.dp),
            textAlign = TextAlign.Center, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.fillMaxWidth().testTag("carrom_turn"),
        )
        PowerMeter { live.value.let { if (it.phase == CarromPhase.Aiming && it.aim.pulling) it.aim.power.toFloat() else 0f } }
        Row(Modifier.fillMaxWidth().padding(bottom = if (low) 2.dp else 8.dp), verticalAlignment = Alignment.CenterVertically) {
            RoundIconButton(AkaIcons.Pause, "Pause", actions.onMenu)
            StrikerSlider(table, live, settings.striker, Modifier.weight(1f).padding(horizontal = 10.dp))
            RoundIconButton(if (settings.sound.on) Icons.AutoMirrored.Filled.VolumeUp else Icons.AutoMirrored.Filled.VolumeOff, if (settings.sound.on) "Turn sound off" else "Turn sound on", actions.onSound)
        }
    }
}

@Composable
private fun PowerMeter(powerNow: () -> Float) {
    val power = powerNow()
    Row(
        Modifier.fillMaxWidth().padding(horizontal = 12.dp).testTag("carrom_power").clearAndSetSemantics {
            contentDescription = "Power"
            stateDescription = "${(power * 100).roundToInt()} percent"
        },
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text("POWER", color = Soft, fontWeight = FontWeight.Bold, fontSize = tableSp(11.dp))
        Canvas(Modifier.weight(1f).padding(horizontal = 8.dp).height(12.dp)) {
            val r = CornerRadius(size.height / 2)
            drawRoundRect(Color.Black.copy(alpha = 0.45f), cornerRadius = r)
            if (power > 0f) drawRoundRect(
                Brush.horizontalGradient(listOf(powerColor(0f), powerColor(0.5f), powerColor(1f)), 0f, size.width),
                size = Size((size.width * power).coerceAtLeast(size.height), size.height), cornerRadius = r,
            )
            for (i in 1..3) drawLine(Color.White.copy(alpha = 0.3f), Offset(size.width * i / 4, size.height * 0.2f), Offset(size.width * i / 4, size.height * 0.8f), 1.5f)
            drawRoundRect(Color.White.copy(alpha = 0.3f), cornerRadius = r, style = androidx.compose.ui.graphics.drawscope.Stroke(1.dp.toPx()))
        }
        Text("${(power * 100).roundToInt()}%", color = if (power > 0) powerColor(power) else Soft, fontWeight = FontWeight.Bold, fontSize = tableSp(12.dp), textAlign = TextAlign.End, modifier = Modifier.width(38.dp))
    }
}

/** Slides the striker along the base line: anywhere on the bar, from wherever the thumb lands. */
@Composable
private fun StrikerSlider(table: CarromTable, live: State<CarromUi>, look: StrikerLook, modifier: Modifier) {
    val now by live
    val low = CarromBoard.CENTRE - CarromBoard.BASE_REACH
    val range = CarromBoard.BASE_REACH * 2
    val enabled by remember(live) { derivedStateOf { live.value.canAim } }
    val part by remember(live) {
        derivedStateOf { live.value.let { if (it.phase == CarromPhase.Aiming) ((it.aim.x - low) / range).toFloat().coerceIn(0f, 1f) else 0.5f } }
    }
    val knob = 40.dp
    BoxWithConstraints(
        modifier
            .height(52.dp)
            .graphicsLayer { alpha = if (enabled) 1f else 0.5f }
            .testTag("carrom_slider")
            .semantics {
                contentDescription = "Striker position"
                stateDescription = "${(part * 100).roundToInt()} percent from the left"
                progressBarRangeInfo = ProgressBarRangeInfo(part, 0f..1f, 20)
                setProgress { v -> if (!now.canAim) false else { table.place(low + v.coerceIn(0f, 1f) * range); table.placed(); true } }
            }
            .pointerInput(table) {
                val half = knob.toPx() / 2
                awaitEachGesture {
                    val down = awaitFirstDown()
                    if (!now.canAim) return@awaitEachGesture
                    fun to(x: Float) = table.place(low + ((x - half) / (size.width - half * 2)).coerceIn(0f, 1f) * range)
                    to(down.position.x)
                    down.consume()
                    while (true) {
                        val c = awaitPointerEvent().changes.firstOrNull { it.id == down.id } ?: break
                        if (c.changedToUpIgnoreConsumed()) { c.consume(); break }
                        to(c.position.x)
                        c.consume()
                    }
                    table.placed()
                }
            },
        contentAlignment = Alignment.CenterStart,
    ) {
        Canvas(Modifier.fillMaxWidth().height(20.dp)) {
            val r = CornerRadius(size.height / 2)
            drawRoundRect(Brush.verticalGradient(listOf(Color(0xFF3B1D0B), Color(0xFF6B3A17))), cornerRadius = r)
            drawRoundRect(CarromGold.copy(alpha = 0.55f), cornerRadius = r, style = androidx.compose.ui.graphics.drawscope.Stroke(1.5.dp.toPx()))
            for (i in 1..9) drawCircle(CarromGold.copy(alpha = if (i == 5) 0.9f else 0.4f), if (i == 5) 3.dp.toPx() else 1.7.dp.toPx(), Offset(size.width * i / 10, size.height / 2))
        }
        Image(
            painterResource(look.picture), contentDescription = null,
            modifier = Modifier.size(knob).graphicsLayer { translationX = part * (this@BoxWithConstraints.maxWidth - knob).toPx() },
        )
    }
}

// ---------------------------------------------------------------------------------------------
// Over the table
// ---------------------------------------------------------------------------------------------

/** A panel in the middle of the darkened table. It is part of the screen, not a window, so it turns with it. */
@Composable
private fun Overlay(tag: String, content: @Composable () -> Unit) {
    Box(
        Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.62f)).pointerInput(Unit) { detectTapGestures { } },
        contentAlignment = Alignment.Center,
    ) {
        Column(
            Modifier
                .padding(20.dp)
                .widthIn(max = 380.dp)
                .fillMaxWidth()
                .clip(RoundedCornerShape(22.dp))
                .background(Brush.verticalGradient(listOf(Color(0xFF4A2412), Color(0xFF1C0C06))))
                .border(2.dp, Brush.verticalGradient(listOf(CarromGold, Color(0xFF8A5A1E))), RoundedCornerShape(22.dp))
                .verticalScroll(rememberScrollState())
                .padding(20.dp)
                .testTag(tag),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) { content() }
    }
}

@Composable
private fun PauseMenu(ui: CarromUi, actions: PlayActions, quitLabel: String) = Overlay("carrom_paused") {
    Text(if (ui.paused) "Paused" else "Menu", color = CarromGold, fontWeight = FontWeight.ExtraBold, fontSize = tableSp(26.dp), modifier = Modifier.semantics { heading() })
    Text(ui.match.rules.mode.title, color = Soft, fontSize = tableSp(14.dp))
    GoldButton(if (ui.paused) "Resume" else "Back to the table", actions.onResume, Modifier.fillMaxWidth())
    actions.onRestart?.let { PlainButton("Restart", it, Modifier.fillMaxWidth(), Icons.Filled.Refresh) }
    PlainButton("Settings", actions.onSettings, Modifier.fillMaxWidth(), Icons.Filled.Settings)
    PlainButton("How to play", actions.onHelp, Modifier.fillMaxWidth(), AkaIcons.Help)
    PlainButton(quitLabel, actions.onQuit, Modifier.fillMaxWidth())
}

@Composable
private fun ResultPanel(ui: CarromUi, actions: PlayActions, quitLabel: String) {
    val m = ui.match
    val me = ui.mySeat
    val won = me != null && m.winner == CarromMatch.teamOf(me)
    val lost = me != null && m.winner != null && !won
    // The last coin drops before the panel comes up.
    var open by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) { delay(550); open = true }
    if (!open) return
    Overlay("carrom_result") {
        val winners = m.winner?.let { w -> ui.seats.filterIndexed { i, _ -> CarromMatch.teamOf(i) == w } }.orEmpty()
        val title = when {
            m.winner == null -> "It's a draw"
            won -> if (m.players == 4) "Your team wins!" else "You win!"
            lost -> if (m.players == 4) "Your team lost" else "You lost"
            else -> winners.joinToString(" & ") { it.player.name } + if (winners.size > 1) " win!" else " wins!"
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) { for (w in winners) Portrait(w.player, 68.dp, CarromGold, 3.dp) }
        Text(
            title, color = if (lost) Color(0xFFFFB4A8) else CarromGold, fontWeight = FontWeight.ExtraBold, fontSize = tableSp(28.dp), lineHeight = tableSp(33.dp),
            textAlign = TextAlign.Center, modifier = Modifier.semantics { heading(); liveRegion = LiveRegionMode.Assertive },
        )
        val mine = if (me != null) CarromMatch.teamOf(me) else m.winner ?: 0
        Text("${m.score(mine)} : ${m.score(1 - mine)}", color = Color.White, fontWeight = FontWeight.ExtraBold, fontSize = tableSp(34.dp))
        Note(
            when {
                m.rules.mode == CarromMode.Freestyle -> "${m.rules.mode.title}, first to ${m.rules.target}"
                m.winner != null -> "${m.rules.mode.title}: worth ${m.boardPoints()} board point" + if (m.boardPoints() == 1) "" else "s"
                else -> m.rules.mode.title
            } + " · ${m.shots} shots",
            align = TextAlign.Center,
        )
        if (lost) Note("So close! Have another go.", align = TextAlign.Center)
        val again = actions.onPlayAgain
        if (again != null) GoldButton("Play again", again, Modifier.fillMaxWidth())
        else Note("The host can start another match.", align = TextAlign.Center, color = Color.White)
        PlainButton(if (again == null || quitLabel != "Quit match") quitLabel else "Back to Carrom's menu", actions.onQuit, Modifier.fillMaxWidth())
    }
    if (won || (me == null && m.winner != null)) Confetti()
}

private class Paper(random: Random) {
    val x = random.nextFloat()
    val delay = random.nextFloat() * 0.5f
    val fall = 0.55f + random.nextFloat() * 0.5f
    val sway = 0.02f + random.nextFloat() * 0.05f
    val spin = random.nextFloat() * 720f - 360f
    val size = 6f + random.nextFloat() * 7f
    val color = listOf(CarromGold, CarromRed, CarromGreen, Color(0xFF60A5FA), Color(0xFFF472B6), Color.White).random(random)
}

@Composable
internal fun Confetti() {
    if (LocalReducedMotion.current) return
    val time = remember { Animatable(0f) }
    val papers = remember { Random(System.nanoTime()).let { r -> List(90) { Paper(r) } } }
    LaunchedEffect(Unit) { time.animateTo(3.6f, tween(3600, easing = { it })) }
    Canvas(Modifier.fillMaxSize()) {
        val t = time.value
        if (t >= 3.6f) return@Canvas
        for (p in papers) {
            val age = t - p.delay
            if (age <= 0) continue
            val y = -0.05f + age * p.fall * 0.62f
            if (y > 1.05f) continue
            val at = Offset((p.x + p.sway * sin(age * 5f + p.x * 9f)) * size.width, y * size.height)
            val s = p.size.dp.toPx()
            rotate(p.spin * age, at) {
                // Narrows as it tumbles.
                val w = s * (0.25f + 0.75f * kotlin.math.abs(cos(age * 6f + p.delay * 20f)))
                drawRect(p.color.copy(alpha = (3.6f - t).coerceIn(0f, 1f)), at - Offset(w / 2, s * 0.3f), Size(w, s * 0.6f))
            }
        }
    }
}

// ---------------------------------------------------------------------------------------------
// Sound and vibration
// ---------------------------------------------------------------------------------------------

/** Sounds what happens on [table], louder for harder knocks. */
@Composable
internal fun CarromSounds(table: CarromTable, sound: GameSound, haptics: GameHaptics) {
    val s by rememberUpdatedState(sound)
    val h by rememberUpdatedState(haptics)
    LaunchedEffect(table) {
        fun play(sfx: Sfx, part: Double) { if (s.on) s.preview(sfx, s.level * part.coerceIn(0.0, 1.0).toFloat()) }
        table.fx.collect { fx ->
            when (fx) {
                is CarromFx.Strike -> { play(Sfx.CarromStrike, 0.35 + 0.65 * fx.power); h.tick() }
                is CarromFx.Hit -> play(if (fx.cushion) Sfx.CarromCushion else Sfx.CarromHit, 0.08 + fx.speed / 1700)
                is CarromFx.Pocket -> {
                    play(Sfx.CarromPocket, 1.0)
                    if (fx.piece == Pieces.QUEEN) play(Sfx.CarromQueen, 1.0)
                    h.tick()
                }
                is CarromFx.Call -> {
                    val ui = table.ui.value
                    val me = ui.mySeat
                    when {
                        fx.match.isOver -> {
                            val lost = me != null && fx.match.winner != CarromMatch.teamOf(me)
                            play(if (lost) Sfx.CarromLose else Sfx.CarromWin, 1.0)
                            h.result()
                        }
                        fx.news.calls.any { it.foul } -> { play(Sfx.CarromFoul, 1.0); h.result() }
                        CarromCall.QueenCovered in fx.news.calls -> play(Sfx.CarromQueen, 1.0)
                        fx.turnPassed && ui.seat?.kind == SeatKind.Here -> play(Sfx.CarromTurn, 1.0)
                    }
                }
            }
        }
    }
}
