package com.akagames.app.games.chess

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.scaleIn
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.List
import androidx.compose.material.icons.automirrored.filled.Undo
import androidx.compose.material.icons.filled.ChevronLeft
import androidx.compose.material.icons.filled.ChevronRight
import androidx.compose.material.icons.filled.Flag
import androidx.compose.material.icons.filled.Handshake
import androidx.compose.material.icons.filled.Lightbulb
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.SmartToy
import androidx.compose.material.icons.filled.SwapVert
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.akagames.app.games.carrom.CarromGold
import com.akagames.app.games.carrom.CarromGreen
import com.akagames.app.games.carrom.CarromPanel
import com.akagames.app.games.carrom.CarromRed
import com.akagames.app.games.carrom.GoldButton
import com.akagames.app.games.carrom.Note
import com.akagames.app.games.carrom.PlainButton
import com.akagames.app.games.carrom.Soft
import com.akagames.app.games.spades.Player
import com.akagames.app.games.spades.Portrait
import com.akagames.app.games.spades.RoundIconButton
import com.akagames.app.games.spades.tablePanel
import com.akagames.app.games.spades.tableSp
import com.akagames.app.sound.Sfx
import com.akagames.app.ui.GameHaptics
import com.akagames.app.ui.GameSettingsDialog
import com.akagames.app.ui.GameSound
import kotlinx.coroutines.delay

/** What the buttons round the board do; the ones that are null aren't there. */
internal class ChessActions(
    val onBack: () -> Unit,
    val onSettings: () -> Unit,
    val onMove: (ChessMove) -> Unit,
    /** After a game: another of the same, a different one, and back to the front page. */
    val onAgain: (() -> Unit)?,
    val onNew: () -> Unit,
    val onMenu: () -> Unit,
    val onShare: (ChessGame) -> Unit,
    val onUndo: (() -> Unit)? = null,
    val onHint: (() -> Unit)? = null,
    val onRestart: (() -> Unit)? = null,
    val onResume: (() -> Unit)? = null,
    val onDraw: (() -> Unit)? = null,
    val onResign: (() -> Unit)? = null,
)

/**
 * The game: the other player on top, the board, you underneath, then the buttons. The same for the
 * computer and for friends. [note] takes the place of the usual line about whose turn it is.
 */
@Composable
internal fun ChessPlay(
    table: ChessTableUi,
    settings: ChessSettings,
    me: ChessPerson,
    /** Null for the computer. */
    rival: ChessPerson?,
    now: () -> Long,
    sound: GameSound,
    haptics: GameHaptics,
    actions: ChessActions,
    subtitle: String,
    note: String? = null,
    againLabel: String = "Play again",
    againNote: String? = null,
    drawOffered: Boolean = false,
    /** Friends: a question or notice over the buttons. */
    banner: (@Composable ColumnScope.() -> Unit)? = null,
) {
    val game = table.game
    /** The move being looked back at; null is the game as it stands. */
    var looking by rememberSaveable(table.number) { mutableStateOf<Int?>(null) }
    var flipped by rememberSaveable { mutableStateOf(false) }
    var showMoves by rememberSaveable { mutableStateOf(false) }
    var viewing by rememberSaveable(table.number) { mutableStateOf(false) }
    var promoting by remember(game.plies, table.number) { mutableStateOf<List<ChessMove>?>(null) }
    var warning by remember { mutableStateOf<Pair<Int, String>?>(null) }
    LaunchedEffect(warning) { if (warning != null) { delay(1_800); warning = null } }
    // A new move brings you back from looking at old ones.
    LaunchedEffect(game.plies) { looking = null; warning = null }
    BackHandler(enabled = looking != null) { looking = null }
    ChessSounds(table, sound, haptics)

    val at = (looking ?: game.plies).coerceIn(0, game.plies)
    val base = when (settings.view) { ChessView.Mine -> table.mySide; ChessView.White -> ChessSide.White; ChessView.Black -> ChessSide.Black }.let { if (rival != null) table.mySide else it }
    val bottom = if (flipped) base.other else base

    val board = @Composable { size: Dp ->
        Box(Modifier.size(size), contentAlignment = Alignment.Center) {
            ChessBoard(
                position = game.positions[at],
                lastMove = game.moves.getOrNull(at - 1),
                bottom = bottom,
                settings = settings,
                player = table.mySide.takeIf { looking == null && table.canMove && promoting == null },
                modifier = Modifier.fillMaxSize(),
                hint = table.hint.takeIf { looking == null },
                hintNo = table.hintNo,
                onNo = { warning = (warning?.first ?: 0) + 1 to it; haptics.tick() },
                onPromote = { promoting = it },
                onMove = actions.onMove,
            )
            promoting?.let { moves -> Promotion(moves, table.mySide, settings, { promoting = null }) { promoting = null; actions.onMove(it) } }
            if (table.paused) Paused(actions.onResume)
        }
    }
    val person = @Composable { side: ChessSide, low: Boolean ->
        val mine = side == table.mySide
        PlayerBar(
            if (mine) me else rival, if (mine) (if (me.name == "You") "You" else "${me.name} (you)") else rival?.name ?: "Computer", side, game, at, settings, low,
            active = !game.isOver && game.turn == side,
            status = when {
                mine -> null
                rival == null -> if (table.thinking) "Thinking…" else table.level?.label
                else -> if (rival.connected) "Connected" else "Disconnected"
            },
            bad = rival?.connected == false && !mine,
        ) { if (table.clock != null) ClockFace(table.clock, side, now, low) }
    }
    val line = warning?.second ?: note ?: chessLine(table)
    val controls = @Composable {
        Column(Modifier.fillMaxWidth().tablePanel(RoundedCornerShape(16.dp), 1.dp, Color.White.copy(alpha = 0.16f)).padding(horizontal = 4.dp, vertical = 3.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            Text(
                if (looking != null) "Looking back: " + (if (at == 0) "the start" else moveName(game, at)) else line,
                color = if (warning != null) CarromRed else if (looking != null) CarromGold else Color.White, fontWeight = FontWeight.SemiBold,
                fontSize = tableSp(15.dp), textAlign = TextAlign.Center, maxLines = 2,
                modifier = Modifier.heightIn(min = 30.dp).padding(vertical = 4.dp).testTag("chess_turn").semantics { liveRegion = LiveRegionMode.Polite },
            )
            if (banner != null && !game.isOver) Column(Modifier.fillMaxWidth().padding(bottom = 6.dp), horizontalAlignment = Alignment.CenterHorizontally, content = banner)
            if (looking != null) Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly) {
                Tool(Icons.Filled.ChevronLeft, "Earlier", at > 0, { looking = at - 1 })
                Tool(Icons.Filled.ChevronRight, "Later", at < game.plies, { looking = at + 1 })
                Tool(Icons.AutoMirrored.Filled.List, "Moves", true, { showMoves = true })
                Tool(Icons.Filled.Refresh, "Back to now", true, { looking = null })
            } else if (game.isOver && viewing) Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly) {
                Tool(Icons.Filled.ChevronLeft, "Earlier", at > 0, { looking = at - 1 })
                Tool(Icons.AutoMirrored.Filled.List, "Moves", true, { showMoves = true })
                Tool(Icons.Filled.Flag, "Result", true, { viewing = false })
            } else Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly) {
                actions.onUndo?.let { Tool(Icons.AutoMirrored.Filled.Undo, "Undo", table.canUndo && !table.paused, it) }
                actions.onHint?.let { Tool(Icons.Filled.Lightbulb, "Hint", table.canMove && !table.hinting, it) }
                actions.onRestart?.let { Tool(Icons.Filled.Refresh, "Restart", game.plies > 0, it) }
                actions.onDraw?.let { Tool(Icons.Filled.Handshake, if (drawOffered) "Offered" else "Draw", !game.isOver && !drawOffered && rival?.connected == true, it) }
                actions.onResign?.let { Tool(Icons.Filled.Flag, "Resign", !game.isOver, it) }
                Tool(Icons.AutoMirrored.Filled.List, "Moves", game.plies > 0, { showMoves = true })
                Tool(Icons.Filled.SwapVert, "Flip", true, { flipped = !flipped })
            }
        }
    }
    val header = @Composable {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            RoundIconButton(Icons.AutoMirrored.Filled.ArrowBack, "Back", actions.onBack)
            Column(Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally) {
                Text("Chess", color = CarromGold, fontWeight = FontWeight.Black, fontSize = tableSp(21.dp), modifier = Modifier.semantics { heading() })
                Text(subtitle, color = Soft, fontSize = tableSp(12.dp), maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            RoundIconButton(Icons.Filled.Settings, "Settings", actions.onSettings)
        }
    }

    Box(Modifier.fillMaxSize().testTag("chess_table")) {
        BoxWithConstraints(Modifier.fillMaxSize().padding(horizontal = 6.dp, vertical = 4.dp)) {
            val tall = maxHeight
            val wide = maxWidth
            if (wide > tall) Row(Modifier.fillMaxSize(), verticalAlignment = Alignment.CenterVertically) {
                board(minOf(tall - 8.dp, wide * 0.6f))
                Spacer(Modifier.width(10.dp))
                Column(Modifier.weight(1f).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    header(); person(bottom.other, true); controls(); person(bottom, true)
                }
            } else Column(Modifier.fillMaxSize(), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(4.dp)) {
                val low = tall < 620.dp
                header()
                Column(Modifier.weight(1f).widthIn(max = 720.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(6.dp, Alignment.CenterVertically)) {
                    person(bottom.other, low)
                    // The board gives way on short screens; the players and the buttons are never cut off.
                    BoxWithConstraints(Modifier.weight(1f, fill = false).fillMaxWidth(), contentAlignment = Alignment.Center) { val side = minOf(this.maxWidth, this.maxHeight); board(side) }
                    person(bottom, low)
                }
                Column(Modifier.widthIn(max = 560.dp)) { controls() }
            }
        }
        if (game.isOver && !viewing && looking == null) Results(table, me, rival, actions, againLabel, againNote) { viewing = true }
    }

    if (showMoves) MovesDialog(game, at, { showMoves = false }, { actions.onShare(game) }) { ply ->
        looking = ply.takeIf { it != game.plies }
        if (game.isOver) viewing = true
        showMoves = false
    }
}

/** "12… Nxd4": the move that led to the position after [ply] moves. */
internal fun moveName(game: ChessGame, ply: Int) = "${(ply + 1) / 2}${if (ply % 2 == 1) "." else "…"} ${game.sans[ply - 1]}"

internal fun chessLine(table: ChessTableUi): String {
    val game = table.game
    return when {
        game.isOver -> game.end!!.let { if (it.winner == null) "Draw: ${it.reason.label.lowercase()}" else "${it.title}: ${it.reason.label.lowercase()}" }
        table.paused -> "Paused"
        table.hinting -> "Looking for a good move…"
        table.hint != null -> "Hint: " + game.now.san(table.hint)
        table.myTurn -> if (game.now.check != null) "Check! Your king is attacked" else "Your turn"
        table.level != null -> "The computer is thinking…"
        else -> if (game.now.check != null) "Check! Their turn" else "Their turn"
    }
}

// ---------------------------------------------------------------------------------------------
// The players
// ---------------------------------------------------------------------------------------------

@Composable
private fun PlayerBar(
    person: ChessPerson?, name: String, side: ChessSide, game: ChessGame, at: Int, settings: ChessSettings, low: Boolean, active: Boolean, status: String?, bad: Boolean,
    clock: @Composable () -> Unit,
) {
    val shape = RoundedCornerShape(12.dp)
    Row(
        Modifier.fillMaxWidth().tablePanel(shape, if (active) 2.dp else 1.dp, if (active) CarromGold else Color.White.copy(alpha = 0.2f)).padding(horizontal = 8.dp, vertical = if (low) 3.dp else 6.dp)
            .testTag("chess_player_${side.name}"),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        val size = if (low) 32.dp else 42.dp
        if (person == null) Box(Modifier.size(size).clip(RoundedCornerShape(8.dp)).background(Color(0xFF1F5145)).border(if (active) 2.dp else 1.dp, if (active) CarromGold else Color.White.copy(alpha = 0.5f), RoundedCornerShape(8.dp)), contentAlignment = Alignment.Center) {
            Icon(Icons.Filled.SmartToy, null, tint = Color.White)
        } else Portrait(Player(person.name, null, 0, "chess", person.avatar), size, if (active) CarromGold else Color.White.copy(alpha = 0.5f), if (active) 2.dp else 1.dp)
        Spacer(Modifier.width(10.dp))
        Column(Modifier.weight(1f)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.size(11.dp).clip(RoundedCornerShape(3.dp)).background(if (side == ChessSide.White) Color.White else Color.Black).border(1.dp, Color.White.copy(alpha = 0.7f), RoundedCornerShape(3.dp)).semantics { contentDescription = side.label })
                Spacer(Modifier.width(6.dp))
                Text(name, color = if (active) CarromGold else Color.White, fontWeight = FontWeight.Bold, fontSize = tableSp(15.dp), maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f, fill = false))
                if (status != null) Text(" · $status", color = if (bad) CarromRed else if (status == "Connected") CarromGreen else Soft, fontSize = tableSp(12.dp), maxLines = 1)
            }
            Taken(game, side, at, settings)
        }
        clock()
    }
}

/** What this side has captured, and by how much it is ahead. */
@Composable
private fun Taken(game: ChessGame, side: ChessSide, at: Int, settings: ChessSettings) {
    val taken = remember(game, side, at) { game.taken(side, at) }
    val lead = remember(game, side, at) { game.lead(side, at) }
    val text = if (taken.isEmpty()) "Nothing captured" else "Captured: " + taken.groupingBy { it }.eachCount().entries.joinToString(", ") { (k, n) -> if (n == 1) k.label else "$n ${k.label}s" }
    Row(Modifier.heightIn(min = 22.dp).clearAndSetSemantics { contentDescription = text }, verticalAlignment = Alignment.CenterVertically) {
        var before: PieceKind? = null
        // On a paler strip, or the black pieces would be lost.
        if (taken.isNotEmpty()) Row(Modifier.clip(RoundedCornerShape(6.dp)).background(Color(0xFF8D99AD)).padding(start = 1.dp, end = 5.dp)) { for (kind in taken) {
            // The same pieces overlap, so even fifteen fit.
            Box(Modifier.width(if (kind == before) 9.dp else 16.dp), contentAlignment = Alignment.CenterEnd) {
                Image(painterResource(settings.pieces.picture(kind, side.other)), null, Modifier.requiredSize(22.dp))
            }
            before = kind
        } }
        if (lead > 0) Text("+$lead", color = Soft, fontWeight = FontWeight.Bold, fontSize = tableSp(12.dp), modifier = Modifier.padding(start = 6.dp))
    }
}

@Composable
private fun ClockFace(clock: ChessClock, side: ChessSide, now: () -> Long, low: Boolean) {
    var time by remember(clock) { mutableLongStateOf(now()) }
    val going = clock.running == side
    LaunchedEffect(clock) { while (going) { time = now(); delay(100) } }
    val left = clock.left(side, time)
    val short = left < 20_000
    Text(
        clockText(left),
        color = if (short) Color.White else if (going) Color(0xFF17231F) else Color.White, fontWeight = FontWeight.ExtraBold, fontSize = tableSp(if (low) 18.dp else 22.dp), style = com.akagames.app.theme.NumberStyle,
        modifier = Modifier.clip(RoundedCornerShape(8.dp)).background(if (short) Color(0xFFC62D22) else if (going) CarromGold else Color.White.copy(alpha = 0.12f)).padding(horizontal = 10.dp, vertical = 4.dp).testTag("chess_clock_${side.name}"),
    )
}

@Composable
private fun Tool(icon: ImageVector, label: String, enabled: Boolean, onClick: () -> Unit) {
    val ink = if (enabled) Color.White else Color.White.copy(alpha = 0.35f)
    Column(
        Modifier.heightIn(min = 52.dp).widthIn(min = 56.dp).clip(RoundedCornerShape(12.dp)).clickable(enabled = enabled, role = Role.Button, onClick = onClick).padding(horizontal = 4.dp, vertical = 4.dp)
            .testTag("chess_tool_$label"),
        horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center,
    ) {
        Icon(icon, null, tint = if (enabled) CarromGold else ink, modifier = Modifier.size(24.dp))
        Text(label, color = ink, fontWeight = FontWeight.SemiBold, fontSize = tableSp(12.dp), maxLines = 1)
    }
}

// ---------------------------------------------------------------------------------------------
// Over the board
// ---------------------------------------------------------------------------------------------

@Composable
private fun Promotion(moves: List<ChessMove>, side: ChessSide, settings: ChessSettings, onCancel: () -> Unit, onPick: (ChessMove) -> Unit) {
    BackHandler(onBack = onCancel)
    Box(Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.55f)).clickable(onClick = onCancel).testTag("chess_promotion"), contentAlignment = Alignment.Center) {
        Column(Modifier.clip(RoundedCornerShape(16.dp)).background(Color(0xFF1C2A26)).border(1.5.dp, CarromGold, RoundedCornerShape(16.dp)).padding(12.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            Text("Promote your pawn to", color = Color.White, fontWeight = FontWeight.Bold, fontSize = tableSp(16.dp))
            Row(Modifier.padding(top = 8.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                for (m in moves) Box(
                    Modifier.size(64.dp).clip(RoundedCornerShape(12.dp)).background(settings.board.light).clickable(role = Role.Button) { onPick(m) }
                        .semantics { contentDescription = m.promotion!!.label }.testTag("chess_promote_${m.promotion!!.letter}"),
                ) { Image(painterResource(settings.pieces.picture(m.promotion!!, side)), null, Modifier.fillMaxSize().padding(3.dp)) }
            }
        }
    }
}

@Composable
private fun Paused(onResume: (() -> Unit)?) {
    Column(Modifier.fillMaxSize().background(Color(0xF0101816)).testTag("chess_paused"), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(14.dp, Alignment.CenterVertically)) {
        Text("Paused", color = Color.White, fontWeight = FontWeight.ExtraBold, fontSize = tableSp(26.dp))
        Note("Both clocks are stopped.")
        if (onResume != null) GoldButton("Continue", onResume, Modifier.widthIn(min = 180.dp).testTag("chess_resume"))
    }
}

/** "4 min 10 s" */
internal fun lasted(ms: Long): String {
    val s = ms / 1000
    return if (s >= 3600) "${s / 3600} h ${s % 3600 / 60} min" else if (s >= 60) "${s / 60} min ${s % 60} s" else "$s s"
}

@Composable
private fun Results(table: ChessTableUi, me: ChessPerson, rival: ChessPerson?, actions: ChessActions, againLabel: String, againNote: String?, onBoard: () -> Unit) {
    // The last move is seen before this comes up.
    var open by remember { mutableStateOf(false) }
    LaunchedEffect(table.number) { delay(1_100); open = true }
    AnimatedVisibility(open, enter = fadeIn(tween(220)) + scaleIn(tween(260), 0.94f)) {
        val end = table.game.end ?: return@AnimatedVisibility
        val won = end.winner == table.mySide
        Box(Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.72f)).clickable(enabled = false) {}.testTag("chess_result"), contentAlignment = Alignment.Center) {
            Column(Modifier.widthIn(max = 420.dp).fillMaxWidth().verticalScroll(rememberScrollState()).padding(16.dp).clip(RoundedCornerShape(20.dp)).background(Color(0xFF14201C)).border(1.5.dp, CarromGold.copy(alpha = 0.7f), RoundedCornerShape(20.dp)).padding(18.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(9.dp)) {
                Text(
                    end.title, color = if (end.winner == null || won) CarromGold else Color(0xFFFFB4A8), fontWeight = FontWeight.Black, fontSize = tableSp(30.dp), textAlign = TextAlign.Center,
                    modifier = Modifier.semantics { heading(); liveRegion = LiveRegionMode.Assertive },
                )
                Text(
                    (if (end.reason == EndReason.Stalemate) "No legal move, and no check" else end.reason.label) + when { end.winner == null -> ""; won -> " · you won!"; else -> " · you lost" },
                    color = Color.White, fontWeight = FontWeight.SemiBold, fontSize = tableSp(16.dp), textAlign = TextAlign.Center,
                )
                val rivalName = rival?.name ?: "Computer"
                Column(Modifier.fillMaxWidth().padding(vertical = 4.dp), verticalArrangement = Arrangement.spacedBy(5.dp)) {
                    Fact("You", "${me.name} (${table.mySide.label})")
                    Fact("Opponent", "$rivalName (${table.mySide.other.label})")
                    Fact("Winner", when { end.winner == null -> "Nobody, a draw"; won -> me.name; else -> rivalName })
                    Fact("Moves", "${(table.game.plies + 1) / 2}")
                    Fact("Duration", lasted(table.millis))
                    Fact("Mode", (if (rival == null) "Against the computer" else "With a friend") + if (table.time == ChessTime.None) "" else ", ${table.time.label}")
                    table.level?.let { Fact("Difficulty", it.label) }
                }
                againNote?.let { Note(it, align = TextAlign.Center, color = CarromGold) }
                actions.onAgain?.let { GoldButton(againLabel, it, Modifier.fillMaxWidth().testTag("chess_again")) }
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    PlainButton("New game", actions.onNew, Modifier.weight(1f).testTag("chess_new"))
                    PlainButton("See the board", onBoard, Modifier.weight(1f).testTag("chess_see_board"))
                }
                PlainButton("Back to Chess menu", actions.onMenu, Modifier.fillMaxWidth().testTag("chess_menu"))
            }
        }
    }
}

@Composable
internal fun Fact(label: String, value: String) {
    Row(Modifier.fillMaxWidth().semantics(mergeDescendants = true) {}) {
        Text(label, color = Soft, fontSize = tableSp(14.dp), modifier = Modifier.width(96.dp))
        Text(value, color = Color.White, fontWeight = FontWeight.Bold, fontSize = tableSp(14.dp), modifier = Modifier.weight(1f))
    }
}

/** Every move so far; touching one shows the board as it was after it. */
@Composable
private fun MovesDialog(game: ChessGame, at: Int, onDismiss: () -> Unit, onShare: () -> Unit, onPick: (Int) -> Unit) = GameSettingsDialog(onDismiss, "Moves", compact = true) {
    Column(Modifier.fillMaxWidth().padding(10.dp).testTag("chess_moves"), verticalArrangement = Arrangement.spacedBy(2.dp)) {
        MoveList(game, at, onPick)
        PlainButton("Share the game (PGN)", onShare, Modifier.fillMaxWidth().padding(top = 8.dp))
    }
}

@Composable
internal fun MoveList(game: ChessGame, at: Int, onPick: (Int) -> Unit) {
    @Composable
    fun cell(ply: Int, text: String, modifier: Modifier) {
        val on = ply == at
        Text(
            text, color = if (on) Color(0xFF17231F) else Color.White, fontWeight = FontWeight.Bold, fontSize = tableSp(15.dp),
            modifier = modifier.clip(RoundedCornerShape(8.dp)).background(if (on) CarromGold else Color.White.copy(alpha = 0.06f)).clickable(role = Role.Button) { onPick(ply) }.heightIn(min = 40.dp).padding(horizontal = 10.dp, vertical = 9.dp).testTag("chess_ply_$ply"),
        )
    }
    cell(0, "Start", Modifier.fillMaxWidth())
    for (i in 0 until game.plies step 2) Row(Modifier.fillMaxWidth().padding(top = 3.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
        Text("${i / 2 + 1}.", color = Soft, fontSize = tableSp(13.dp), modifier = Modifier.width(34.dp))
        cell(i + 1, game.sans[i], Modifier.weight(1f))
        if (i + 1 < game.plies) cell(i + 2, game.sans[i + 1], Modifier.weight(1f)) else Spacer(Modifier.weight(1f))
    }
}

/** The sounds of the board: moves, captures, checks and how it ended. */
@Composable
private fun ChessSounds(table: ChessTableUi, sound: GameSound, haptics: GameHaptics) {
    val s by rememberUpdatedState(sound)
    val h by rememberUpdatedState(haptics)
    val heard = remember { intArrayOf(table.number, table.game.plies) }
    LaunchedEffect(table.number, table.game.plies) {
        val more = table.number == heard[0] && table.game.plies == heard[1] + 1
        heard[0] = table.number; heard[1] = table.game.plies
        if (!more) return@LaunchedEffect
        val san = table.game.sans.last()
        s.play(when { san.endsWith('#') -> Sfx.ChessMate; san.endsWith('+') -> Sfx.ChessCheck; 'x' in san -> Sfx.ChessCapture; else -> Sfx.ChessMove })
        h.tick()
    }
    val over = remember { arrayOf(table.game.isOver) }
    LaunchedEffect(table.number, table.game.isOver) {
        val before = over[0]
        over[0] = table.game.isOver
        if (!table.game.isOver || before) return@LaunchedEffect
        delay(700)
        s.play(when (table.game.end?.winner) { null -> Sfx.ChessDraw; table.mySide -> Sfx.CarromWin; else -> Sfx.CarromLose })
        h.result()
    }
}

/** An old game from the history, to step through. */
@Composable
internal fun ChessReplay(record: ChessRecord, settings: ChessSettings, onBack: () -> Unit, onShare: () -> Unit) {
    val game = remember(record) { record.game() } ?: return
    var at by rememberSaveable(record.startedAt) { mutableStateOf(game.plies) }
    com.akagames.app.games.carrom.CarromPage("${record.whiteName} – ${record.blackName}", onBack, "chess_replay") {
        Note("${record.end.title} · ${record.end.reason.label}", color = CarromGold)
        BoxWithConstraints(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
            ChessBoard(game.positions[at], game.moves.getOrNull(at - 1), record.mySide, settings, null, Modifier.size(minOf(maxWidth, 480.dp)))
        }
        Text(if (at == 0) "Start" else moveName(game, at), color = Color.White, fontWeight = FontWeight.Bold, fontSize = tableSp(16.dp), modifier = Modifier.testTag("chess_replay_at"))
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly) {
            Tool(Icons.Filled.Refresh, "Start", at > 0, { at = 0 })
            Tool(Icons.Filled.ChevronLeft, "Earlier", at > 0, { at-- })
            Tool(Icons.Filled.ChevronRight, "Later", at < game.plies, { at++ })
        }
        CarromPanel { MoveList(game, at) { at = it }; PlainButton("Share the game (PGN)", onShare, Modifier.fillMaxWidth()) }
    }
}
