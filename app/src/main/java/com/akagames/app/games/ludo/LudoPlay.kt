package com.akagames.app.games.ludo

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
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
import androidx.compose.material.icons.filled.EmojiEmotions
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.disabled
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.akagames.app.games.carrom.CarromGold
import com.akagames.app.games.carrom.CarromRed
import com.akagames.app.games.carrom.Confetti
import com.akagames.app.games.carrom.GoldButton
import com.akagames.app.games.carrom.Note
import com.akagames.app.games.carrom.PlainButton
import com.akagames.app.games.carrom.Soft
import com.akagames.app.games.spades.Portrait
import com.akagames.app.games.spades.RoundIconButton
import com.akagames.app.games.spades.tableSp
import com.akagames.app.sound.Sfx
import com.akagames.app.theme.LocalReducedMotion
import com.akagames.app.ui.AkaIcons
import com.akagames.app.ui.GameHaptics
import com.akagames.app.ui.GameSound
import kotlinx.coroutines.delay
import kotlin.math.PI
import kotlin.math.roundToInt
import kotlin.math.sin

/** What the buttons around the board do. */
internal class LudoActions(
    val onMenu: () -> Unit,
    val onResume: () -> Unit,
    val onRestart: (() -> Unit)?,
    val onSettings: () -> Unit,
    val onHelp: () -> Unit,
    val onQuit: () -> Unit,
    val onPlayAgain: (() -> Unit)?,
    val onSound: () -> Unit,
)

/** The board with everyone round it, each beside their own yard, and the die underneath. */
@Composable
internal fun LudoPlay(table: LudoTable, ui: LudoUi, soundOn: Boolean, actions: LudoActions, menuOpen: Boolean = ui.paused, quitLabel: String = "Quit game") {
    if (ui.seats.size != ui.state.players) return
    // Your own colour is always at the bottom left; shared by people round a table, the board stays put.
    val view = ui.mySeat?.let { ui.state.colours[it] } ?: ui.state.colours[0]
    val emotes = rememberEmotes(table)
    var picking by remember(table) { mutableStateOf(false) }

    Box(Modifier.fillMaxSize()) {
        BoxWithConstraints(Modifier.fillMaxSize().padding(horizontal = 6.dp, vertical = 4.dp)) {
            val wide = maxWidth > maxHeight
            val low = (if (wide) maxHeight else maxHeight - maxWidth) < 330.dp
            val high = maxHeight
            val across = maxWidth
            val square = if (wide) minOf(high, across * 0.5f) else minOf(across, high - if (low) 206.dp else 292.dp)
            // On its side, the die shares what is left beside the board with two buttons.
            val die = if (wide) ((across - square) / 2 - 122.dp).coerceIn(44.dp, 104.dp) else if (low) 78.dp else 104.dp
            val panel = @Composable { quarter: Int, modifier: Modifier ->
                val seat = ui.state.colours.indexOfFirst { LudoPlan.quarter(it, view) == quarter }
                if (seat >= 0) PlayerPanel(ui, seat, emotes[seat], end = quarter >= 2, low, modifier) else Spacer(modifier)
            }
            val dock = @Composable { modifier: Modifier -> Dock(table, ui, soundOn, actions, die, onEmoji = { picking = !picking }, modifier) }
            if (wide) Row(Modifier.fillMaxSize(), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f).fillMaxHeight().padding(end = 6.dp), verticalArrangement = Arrangement.SpaceBetween) {
                    panel(1, Modifier.fillMaxWidth())
                    panel(0, Modifier.fillMaxWidth())
                }
                LudoBoard(table, ui, view, Modifier.size(square))
                Column(Modifier.weight(1f).fillMaxHeight().padding(start = 6.dp), verticalArrangement = Arrangement.SpaceBetween) {
                    panel(2, Modifier.fillMaxWidth())
                    dock(Modifier.fillMaxWidth())
                    panel(3, Modifier.fillMaxWidth())
                }
            } else Column(Modifier.fillMaxSize(), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(if (low) 4.dp else 10.dp, Alignment.CenterVertically)) {
                val sides = Modifier.widthIn(max = 640.dp).fillMaxWidth()
                Row(sides, horizontalArrangement = Arrangement.spacedBy(8.dp)) { panel(1, Modifier.weight(1f)); panel(2, Modifier.weight(1f)) }
                LudoBoard(table, ui, view, Modifier.size(square))
                Row(sides, horizontalArrangement = Arrangement.spacedBy(8.dp)) { panel(0, Modifier.weight(1f)); panel(3, Modifier.weight(1f)) }
                dock(sides)
            }
        }
        if (picking && ui.mySeat != null) EmojiPicker(onPick = { table.emote(it); picking = false }, onDismiss = { picking = false })
        if (menuOpen && ui.phase != LudoPhase.Over) PauseMenu(ui, actions, quitLabel)
        if (ui.phase == LudoPhase.Over) ResultPanel(ui, actions, quitLabel)
    }
}

// ---------------------------------------------------------------------------------------------
// The board
// ---------------------------------------------------------------------------------------------

/**
 * The board and its tokens. A walking token only draws: nothing is composed or laid out again until it
 * has arrived, and nothing at all happens while a player thinks.
 */
@Composable
internal fun LudoBoard(table: LudoTable, ui: LudoUi, view: Int, modifier: Modifier) {
    BoxWithConstraints(modifier) {
        val px = with(LocalDensity.current) { minOf(maxWidth, maxHeight).roundToPx() }.coerceAtLeast(1)
        val pictures = remember(px, view) { LudoPictures(px, view) }
        val walk = (ui.motion as? LudoMotion.Walk)?.takeIf { ui.phase == LudoPhase.Moving }
        val still = remember(ui.state, walk, view) {
            stands(ui.state, view, walk?.let { w -> (w.move.captured.map { it.seat to it.token } + (w.move.seat to w.move.token)).toSet() }.orEmpty())
        }
        val movable = if (ui.canMove) ui.state.movable() else emptyList()
        val now by rememberUpdatedState(Triple(still, movable, pictures))

        Canvas(
            Modifier
                .fillMaxSize()
                .testTag("ludo_board")
                .semantics { contentDescription = describe(ui) }
                .pointerInput(table) {
                    detectTapGestures { tap ->
                        val (stands, can, p) = now
                        // The token nearest the finger, its head counting as much as its foot.
                        stands.filter { it.seat == table.ui.value.state.turn && it.token in can }
                            .minByOrNull { (p.at(it.at) - Offset(0f, p.cell * 0.3f) - tap).getDistance() }
                            ?.takeIf { (p.at(it.at) - Offset(0f, p.cell * 0.3f) - tap).getDistance() < p.cell * 1.5f }
                            ?.let { table.move(it.token) }
                    }
                },
        ) { drawImage(pictures.board) }

        if (movable.isNotEmpty()) Rings(ui, still, movable, pictures)
        Canvas(Modifier.fillMaxSize()) { with(pictures) { for (s in still) token(s.colour, s.at, s.scale) } }
        if (walk != null) Walker(walk, view, pictures)

        // The choices, for TalkBack; fingers go through to the board.
        for (s in still) if (movable.isNotEmpty() && s.seat == ui.state.turn && s.token in movable) {
            val at = pictures.at(s.at)
            val size = with(LocalDensity.current) { pictures.cell.toDp() }
            Box(
                Modifier
                    .offset { androidx.compose.ui.unit.IntOffset((at.x - pictures.cell / 2).roundToInt(), (at.y - pictures.cell * 0.8f).roundToInt()) }
                    .size(size)
                    .testTag("ludo_token_${s.token}")
                    .semantics {
                        role = Role.Button
                        contentDescription = "Move token ${s.token + 1}, " + placeText(ui.state.tokens[s.seat][s.token])
                        onClick { table.move(s.token) }
                    },
            )
        }
    }
}

/** Rings under the tokens that can move: they beat three times, then stay lit without costing a frame. */
@Composable
private fun Rings(ui: LudoUi, still: List<LudoStand>, movable: List<Int>, pictures: LudoPictures) {
    val beat = remember(ui.state.step) { Animatable(0f) }
    val calm = LocalReducedMotion.current
    LaunchedEffect(beat) { if (!calm) beat.animateTo(3f, tween(2_100, easing = LinearEasing)) }
    val colour = LudoColours[ui.state.colours[ui.state.turn]]
    Canvas(Modifier.fillMaxSize()) {
        val swell = sin((beat.value % 1f) * PI).toFloat()
        for (s in still) if (s.seat == ui.state.turn && s.token in movable) {
            val at = pictures.at(s.at)
            val r = pictures.cell * (0.52f + 0.16f * swell)
            drawCircle(Color.White.copy(alpha = 0.85f), r, at)
            drawCircle(colour, r, at, style = Stroke(pictures.cell * 0.13f))
        }
    }
}

/** The token on its way, square by square, then whoever it caught flying home. */
@Composable
private fun Walker(walk: LudoMotion.Walk, view: Int, pictures: LudoPictures) {
    val time = remember(walk.id) { Animatable(0f) }
    LaunchedEffect(walk.id) { time.animateTo(walk.millis.toFloat(), tween(walk.millis.toInt(), easing = LinearEasing)) }
    val route = remember(walk.id, view) {
        val m = walk.move
        val state = walk.before
        val quarter = LudoPlan.quarter(state.colours[m.seat], view)
        val path = List(m.hops + 1) { hop -> m.place(hop).let { LudoPlan.spot(quarter, it, if (it == LudoState.HOME) state.homeCount(m.seat) else m.token) } }
        val caught = m.captured.map { c ->
            val q = LudoPlan.quarter(state.colours[c.seat], view)
            Triple(state.colours[c.seat], LudoPlan.spot(q, c.place, c.token), LudoPlan.spot(q, LudoState.YARD, c.token))
        }
        path to caught
    }
    val colour = walk.before.colours[walk.move.seat]
    Canvas(Modifier.fillMaxSize()) {
        val (path, caught) = route
        val t = time.value
        val back = ((t - walk.walkMillis) / LudoMotion.BACK_MILLIS).coerceIn(0f, 1f)
        with(pictures) {
            for ((c, from, to) in caught) {
                val at = from + (to - from) * (back * back * (3 - 2 * back))
                if (back > 0f) shadow(at, 0.9f)
                token(c, at, lift = sin(back * PI).toFloat() * 1.6f)
            }
            val hop = (t / walk.hopMillis).coerceIn(0f, walk.move.hops.toFloat())
            val i = hop.toInt().coerceAtMost(walk.move.hops - 1)
            val part = hop - i
            val at = path[i] + (path[i + 1] - path[i]) * part
            shadow(at, 1f)
            token(colour, at, lift = sin(part * PI).toFloat() * 0.42f + 0.02f, scale = 1.06f)
        }
    }
}

internal fun placeText(place: Int) = when (place) {
    LudoState.YARD -> "in the yard"
    LudoState.HOME -> "home"
    else -> "${LudoState.HOME - place} steps from home"
}

private fun describe(ui: LudoUi) = "Ludo board. " + ui.seats.mapIndexed { i, s ->
    "${LudoColourNames[ui.state.colours[i]]}, ${s.player.name}: ${ui.state.homeCount(i)} home, ${ui.state.tokens[i].count { it == LudoState.YARD }} in the yard"
}.joinToString(". ")

// ---------------------------------------------------------------------------------------------
// The players
// ---------------------------------------------------------------------------------------------

/** Each seat's emoji, for as long as it shows. */
@Composable
private fun rememberEmotes(table: LudoTable): Map<Int, LudoEmote> {
    val showing = remember(table) { mutableStateMapOf<Int, LudoEmote>() }
    LaunchedEffect(table) { table.emotes.collect { showing[it.seat] = it } }
    for ((seat, emote) in showing.toMap()) LaunchedEffect(seat, emote) {
        delay(2_400)
        showing.remove(seat)
    }
    return showing
}

@Composable
private fun PlayerPanel(ui: LudoUi, seat: Int, emote: LudoEmote?, end: Boolean, low: Boolean, modifier: Modifier) {
    val s = ui.seats[seat]
    val colour = LudoColours[ui.state.colours[seat]]
    val active = ui.state.turn == seat && !ui.state.isOver
    val place = ui.state.finished.indexOf(seat)
    val shape = RoundedCornerShape(14.dp)
    val say = "${s.player.name}, ${LudoColourNames[ui.state.colours[seat]]}, ${ui.state.homeCount(seat)} of ${ui.state.rules.mode.goal} home" + if (active) ", playing now" else ""
    Box(modifier.testTag("ludo_player_$seat")) {
        Row(
            Modifier
                .fillMaxWidth()
                .clip(shape)
                .background(Brush.horizontalGradient(listOf(colour.copy(alpha = if (active) 0.75f else 0.35f), Color(0x66101030)).let { if (end) it.reversed() else it }))
                .border(if (active) 2.5.dp else 1.dp, if (active) Color.White else Color.White.copy(alpha = 0.18f), shape)
                .padding(if (low) 4.dp else 7.dp)
                .clearAndSetSemantics { contentDescription = say },
            verticalAlignment = Alignment.CenterVertically,
        ) {
            val picture = @Composable { Portrait(s.player, if (low) 36.dp else 48.dp, if (active) Color.White else colour, 2.dp) }
            if (!end) picture()
            Column(Modifier.weight(1f).padding(horizontal = 8.dp), horizontalAlignment = if (end) Alignment.End else Alignment.Start) {
                Text(s.player.name, color = Color.White, fontWeight = FontWeight.Bold, fontSize = tableSp(14.dp), maxLines = 1, overflow = TextOverflow.Ellipsis)
                when {
                    !s.connected -> Text("Away", color = CarromRed, fontWeight = FontWeight.Bold, fontSize = tableSp(12.dp), maxLines = 1)
                    place >= 0 -> Text(MEDALS[place], fontSize = tableSp(16.dp), maxLines = 1)
                    else -> Row(Modifier.padding(top = 5.dp), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                        repeat(ui.state.rules.mode.goal) { i ->
                            val home = i < ui.state.homeCount(seat)
                            Box(Modifier.size(11.dp).clip(CircleShape).background(if (home) CarromGold else Color.Black.copy(alpha = 0.35f)).border(1.dp, Color.White.copy(alpha = 0.55f), CircleShape))
                        }
                    }
                }
            }
            if (end) picture()
        }
        AnimatedVisibility(emote != null, Modifier.align(if (end) Alignment.CenterStart else Alignment.CenterEnd).padding(horizontal = 8.dp), enter = scaleIn(initialScale = 0.3f) + fadeIn(), exit = fadeOut()) {
            // Kept while it fades.
            val shown = remember { mutableStateOf(emote) }
            if (emote != null) shown.value = emote
            Box(Modifier.size(if (low) 38.dp else 46.dp).clip(CircleShape).background(Color.White).semantics { contentDescription = "${s.player.name} sends ${shown.value?.let { LudoEmote.ALL[it.index] }}" }, contentAlignment = Alignment.Center) {
                Text(shown.value?.let { LudoEmote.ALL[it.index] }.orEmpty(), fontSize = tableSp(if (low) 23.dp else 28.dp), modifier = Modifier.clearAndSetSemantics { })
            }
        }
    }
}

internal val MEDALS = listOf("🥇", "🥈", "🥉", "4")

// ---------------------------------------------------------------------------------------------
// The die and the buttons
// ---------------------------------------------------------------------------------------------

internal fun turnText(ui: LudoUi): String {
    val name = ui.seat?.player?.name.orEmpty()
    val me = ui.state.turn == ui.mySeat
    val whose = if (me) "Your" else "$name's"
    return when (ui.phase) {
        LudoPhase.Idle -> ""
        LudoPhase.Over -> "The game is over"
        LudoPhase.Rolling -> if (me) "Rolling…" else "$name rolls…"
        LudoPhase.Moving -> {
            val m = (ui.motion as? LudoMotion.Walk)?.move
            when {
                m == null -> ""
                m.captured.isNotEmpty() -> "$name sends ${m.captured.map { ui.seats[it.seat].player.name }.distinct().joinToString(" and ")} back!"
                m.home -> "Home!"
                else -> "$whose move"
            }
        }
        LudoPhase.Showing -> when (ui.outcome) {
            LudoOutcome.ThreeSixes -> "Three sixes: the turn is lost"
            LudoOutcome.RollAgain -> "No move, but a six rolls again"
            else -> "$name can't move"
        }
        LudoPhase.Ready -> when {
            ui.canRoll -> if (ui.mySeat != null) "Your turn: tap the die" else "$name: tap the die"
            ui.canMove -> "Choose a token to move ${ui.state.die}"
            else -> "$whose turn"
        }
    }
}

@Composable
private fun Dock(table: LudoTable, ui: LudoUi, soundOn: Boolean, actions: LudoActions, die: Dp, onEmoji: () -> Unit, modifier: Modifier) {
    Column(modifier, horizontalAlignment = Alignment.CenterHorizontally) {
        Text(
            turnText(ui), color = Color.White, fontWeight = FontWeight.SemiBold, fontSize = tableSp(15.dp), textAlign = TextAlign.Center, maxLines = 1, overflow = TextOverflow.Ellipsis,
            modifier = Modifier.fillMaxWidth().testTag("ludo_turn").semantics { liveRegion = LiveRegionMode.Polite },
        )
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly, verticalAlignment = Alignment.CenterVertically) {
            RoundIconButton(AkaIcons.Pause, "Pause", actions.onMenu)
            DieButton(ui, die) { table.roll() }
            if (ui.mySeat != null) RoundIconButton(Icons.Filled.EmojiEmotions, "Send an emoji", onEmoji)
            else RoundIconButton(if (soundOn) Icons.AutoMirrored.Filled.VolumeUp else Icons.AutoMirrored.Filled.VolumeOff, if (soundOn) "Turn sound off" else "Turn sound on", actions.onSound)
        }
    }
}

/** The die, on a tray in the colour of whoever's turn it is. */
@Composable
private fun DieButton(ui: LudoUi, size: Dp, onRoll: () -> Unit) {
    val roll = ui.motion as? LudoMotion.Roll
    val calm = LocalReducedMotion.current
    val turn = remember(roll?.id) { Animatable(if (roll == null || ui.phase != LudoPhase.Rolling || calm) 1f else 0f) }
    LaunchedEffect(turn) { if (turn.value < 1f && roll != null) turn.animateTo(1f, tween(roll.millis.toInt(), easing = LinearEasing)) }
    val die = remember { LudoDie() }
    val colour = LudoColours[ui.state.colours[ui.state.turn]]
    val pip = LudoColours[ui.state.colours[ui.shownBy.coerceIn(ui.state.colours.indices)]].let { if (it == LudoColours[2]) Color(0xFFD98E00) else it }
    val shape = RoundedCornerShape(26.dp)
    Box(
        Modifier
            .size(size)
            .clip(shape)
            .background(Brush.radialGradient(listOf(colour.copy(alpha = if (ui.canRoll) 0.95f else 0.45f), Color(0xFF14123A))))
            .border(if (ui.canRoll) 3.dp else 1.5.dp, if (ui.canRoll) Color.White else Color.White.copy(alpha = 0.3f), shape)
            .clickable(remember { MutableInteractionSource() }, indication = null, enabled = ui.canRoll, role = Role.Button, onClickLabel = "Roll the die", onClick = onRoll)
            .testTag("ludo_die")
            .semantics {
                contentDescription = if (ui.phase == LudoPhase.Rolling) "Die, rolling" else "Die, showing ${ui.shown}"
                if (!ui.canRoll) disabled()
            },
    ) {
        Canvas(Modifier.fillMaxSize().padding(4.dp)) { with(die) { draw(ui.shown, turn.value, roll?.id ?: 0, pip) } }
    }
}

@Composable
private fun EmojiPicker(onPick: (Int) -> Unit, onDismiss: () -> Unit) {
    Box(Modifier.fillMaxSize().pointerInput(Unit) { detectTapGestures { onDismiss() } }, contentAlignment = Alignment.Center) {
        Column(
            Modifier.clip(RoundedCornerShape(24.dp)).background(Color(0xFF26236A)).border(1.5.dp, Color.White.copy(alpha = 0.5f), RoundedCornerShape(24.dp)).padding(8.dp).testTag("ludo_emojis"),
        ) {
            for (row in LudoEmote.ALL.indices.chunked(4)) Row {
                for (i in row) Box(
                    Modifier.size(58.dp).clip(CircleShape).clickable(role = Role.Button) { onPick(i) }.testTag("ludo_emoji_$i"),
                    contentAlignment = Alignment.Center,
                ) { Text(LudoEmote.ALL[i], fontSize = tableSp(30.dp)) }
            }
        }
    }
}

// ---------------------------------------------------------------------------------------------
// Over the table
// ---------------------------------------------------------------------------------------------

@Composable
private fun Overlay(tag: String, content: @Composable () -> Unit) {
    Box(Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.6f)).pointerInput(Unit) { detectTapGestures { } }, contentAlignment = Alignment.Center) {
        Column(
            Modifier
                .padding(20.dp)
                .widthIn(max = 380.dp)
                .fillMaxWidth()
                .clip(RoundedCornerShape(22.dp))
                .background(Brush.verticalGradient(listOf(Color(0xFF39368C), Color(0xFF16133F))))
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
private fun PauseMenu(ui: LudoUi, actions: LudoActions, quitLabel: String) = Overlay("ludo_paused") {
    Text(if (ui.paused) "Paused" else "Menu", color = CarromGold, fontWeight = FontWeight.ExtraBold, fontSize = tableSp(26.dp), modifier = Modifier.semantics { heading() })
    GoldButton(if (ui.paused) "Resume" else "Back to the board", actions.onResume, Modifier.fillMaxWidth())
    actions.onRestart?.let { PlainButton("Restart", it, Modifier.fillMaxWidth(), Icons.Filled.Refresh) }
    PlainButton("Settings", actions.onSettings, Modifier.fillMaxWidth(), Icons.Filled.Settings)
    PlainButton("How to play", actions.onHelp, Modifier.fillMaxWidth(), AkaIcons.Help)
    PlainButton(quitLabel, actions.onQuit, Modifier.fillMaxWidth())
}

@Composable
private fun ResultPanel(ui: LudoUi, actions: LudoActions, quitLabel: String) {
    // The last token is seen home before the panel comes up.
    var open by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) { delay(600); open = true }
    if (!open) return
    val order = ui.state.ranking()
    val me = ui.mySeat
    val won = order.first() == me
    Overlay("ludo_result") {
        Text(
            if (won) "You win!" else if (me != null) "You came ${listOf("first", "second", "third", "fourth")[order.indexOf(me)]}" else "${ui.seats[order.first()].player.name} wins!",
            color = CarromGold, fontWeight = FontWeight.ExtraBold, fontSize = tableSp(28.dp), textAlign = TextAlign.Center,
            modifier = Modifier.semantics { heading(); liveRegion = LiveRegionMode.Assertive },
        )
        order.forEachIndexed { i, seat ->
            Row(
                Modifier.fillMaxWidth().heightIn(min = 52.dp).clip(RoundedCornerShape(12.dp)).background(LudoColours[ui.state.colours[seat]].copy(alpha = if (i == 0) 0.6f else 0.28f)).padding(8.dp).semantics(mergeDescendants = true) { },
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(MEDALS[i], color = Soft, fontWeight = FontWeight.Bold, fontSize = tableSp(22.dp), textAlign = TextAlign.Center, modifier = Modifier.width(36.dp))
                Portrait(ui.seats[seat].player, 36.dp)
                Text(ui.seats[seat].player.name, color = Color.White, fontWeight = FontWeight.Bold, fontSize = tableSp(16.dp), maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f).padding(horizontal = 10.dp))
                Text("${ui.state.homeCount(seat)} home", color = Soft, fontSize = tableSp(13.dp))
            }
        }
        val again = actions.onPlayAgain
        if (again != null) GoldButton("Play again", again, Modifier.fillMaxWidth())
        else Note("The host can start another game.", align = TextAlign.Center, color = Color.White)
        PlainButton(if (quitLabel == "Quit game") "Back to Ludo's menu" else quitLabel, actions.onQuit, Modifier.fillMaxWidth())
    }
    if (won || me == null) Confetti()
}

// ---------------------------------------------------------------------------------------------
// Sound and vibration
// ---------------------------------------------------------------------------------------------

/** Sounds what is seen moving on [table]: each hop as it lands, a little higher every time. */
@Composable
internal fun LudoSounds(table: LudoTable, ui: LudoUi, sound: GameSound, haptics: GameHaptics) {
    val s by rememberUpdatedState(sound)
    val h by rememberUpdatedState(haptics)
    val motion = ui.motion
    LaunchedEffect(table, motion?.id) {
        when (motion) {
            is LudoMotion.Roll -> if (ui.phase == LudoPhase.Rolling) { s.play(Sfx.LudoRoll, (650f / motion.millis).coerceIn(0.7f, 1.5f)); h.tick() }
            is LudoMotion.Walk -> if (ui.phase == LudoPhase.Moving) {
                repeat(motion.move.hops) { i ->
                    delay(motion.hopMillis)
                    s.play(Sfx.LudoHop, 1f + i * 0.045f)
                }
                if (motion.move.captured.isNotEmpty()) { s.play(Sfx.LudoCapture); h.result() }
                else if (motion.move.home) { s.play(Sfx.LudoHome); h.result() }
            }
            null -> Unit
        }
    }
    LaunchedEffect(table, ui.canRoll) { if (ui.canRoll && ui.mySeat != null && ui.state.step > 0) h.tick() }
    LaunchedEffect(table, ui.phase == LudoPhase.Over) {
        if (ui.phase == LudoPhase.Over) s.play(if (ui.mySeat == null || ui.state.finished.firstOrNull() == ui.mySeat) Sfx.CarromWin else Sfx.CarromLose)
    }
}
