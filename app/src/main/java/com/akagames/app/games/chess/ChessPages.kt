package com.akagames.app.games.chess

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.BarChart
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.SmartToy
import androidx.compose.material.icons.filled.Wifi
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.akagames.app.R
import com.akagames.app.games.carrom.CarromGold
import com.akagames.app.games.carrom.CarromGreen
import com.akagames.app.games.carrom.CarromPage
import com.akagames.app.games.carrom.CarromPanel
import com.akagames.app.games.carrom.CarromRed
import com.akagames.app.games.carrom.GoldButton
import com.akagames.app.games.carrom.MenuRow
import com.akagames.app.games.carrom.Note
import com.akagames.app.games.carrom.PanelTitle
import com.akagames.app.games.carrom.PlainButton
import com.akagames.app.games.carrom.Soft
import com.akagames.app.games.spades.RoundIconButton
import com.akagames.app.games.spades.tableSp
import com.akagames.app.ui.AkaIcons
import java.text.DateFormat
import java.util.Date

/** Chess's own front page. */
@Composable
internal fun ChessHome(
    title: String, saved: String?, onBack: () -> Unit, onHelp: () -> Unit, onContinue: () -> Unit, onComputer: () -> Unit, onFriends: () -> Unit, onStats: () -> Unit, onSettings: () -> Unit,
) {
    Column(Modifier.fillMaxSize(), horizontalAlignment = Alignment.CenterHorizontally) {
        Row(Modifier.widthIn(max = 560.dp).fillMaxWidth().padding(horizontal = 12.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            RoundIconButton(Icons.AutoMirrored.Filled.ArrowBack, "Back to games", onBack)
            Text(title, color = CarromGold, fontWeight = FontWeight.Black, fontSize = tableSp(30.dp), textAlign = TextAlign.Center, modifier = Modifier.weight(1f).semantics { heading() })
            RoundIconButton(AkaIcons.Help, "How to play", onHelp)
        }
        Column(
            Modifier.weight(1f).widthIn(max = 560.dp).fillMaxWidth().verticalScroll(rememberScrollState()).padding(start = 14.dp, end = 14.dp, bottom = 20.dp).testTag("chess_home"),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Image(
                painterResource(R.drawable.banner_chess), null, contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxWidth().aspectRatio(555f / 274f).clip(RoundedCornerShape(16.dp)).border(1.dp, CarromGold.copy(alpha = 0.4f), RoundedCornerShape(16.dp)),
            )
            if (saved != null) MenuRow(Icons.Filled.PlayArrow, "Continue your game", saved, onContinue, Modifier.testTag("chess_continue"))
            MenuRow(Icons.Filled.SmartToy, "Play with computer", "Seven levels, from Beginner to Grandmaster. No internet needed", onComputer, Modifier.testTag("chess_computer"))
            MenuRow(Icons.Filled.Wifi, "Play with friends", "Two phones on the same Wi-Fi or hotspot", onFriends, Modifier.testTag("chess_friends"))
            MenuRow(Icons.Filled.BarChart, "Statistics", "Your results and past games", onStats, Modifier.testTag("chess_stats"))
            MenuRow(Icons.Filled.Settings, "Settings", "Board, pieces, sound and more", onSettings, Modifier.testTag("chess_settings"))
        }
    }
}

/** A few things to choose from, [columns] to a row. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ChoiceGrid(label: String, options: List<String>, selected: Int, columns: Int, onSelect: (Int) -> Unit) {
    Text(label, color = Soft, fontWeight = FontWeight.SemiBold, fontSize = tableSp(13.dp))
    FlowRow(Modifier.fillMaxWidth().selectableGroup(), horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp), maxItemsInEachRow = columns) {
        options.forEachIndexed { i, option ->
            val on = i == selected
            Box(
                Modifier.weight(1f).heightIn(min = 48.dp).clip(RoundedCornerShape(12.dp)).background(if (on) CarromGold else Color.Black.copy(alpha = 0.35f))
                    .border(1.dp, Color.White.copy(alpha = if (on) 0.6f else 0.18f), RoundedCornerShape(12.dp))
                    .selectable(selected = on, role = Role.RadioButton) { onSelect(i) }.semantics { contentDescription = "$label: $option" }.padding(horizontal = 3.dp, vertical = 6.dp),
                contentAlignment = Alignment.Center,
            ) { Text(option, color = if (on) Color(0xFF3B1D08) else Color.White, fontWeight = FontWeight.Bold, fontSize = tableSp(13.dp), textAlign = TextAlign.Center, maxLines = 1) }
        }
        repeat((columns - options.size % columns) % columns) { Spacer(Modifier.weight(1f)) }
    }
}

@Composable
internal fun TimeChoice(time: ChessTime, onSave: (String, String) -> Unit) {
    ChoiceGrid("Time for each player", ChessTime.entries.map { it.label }, time.ordinal, 4) { onSave(ChessSettings.TIME, ChessTime.entries[it].name) }
    Note(if (time == ChessTime.None) "Take as long as you like." else "${time.pace}: ${time.label} each for the whole game. Whoever runs out loses.")
}

/** Your side, the level and the clock, before a game against the computer. */
@Composable
internal fun ChessSetup(settings: ChessSettings, onBack: () -> Unit, onSave: (String, String) -> Unit, onPlay: () -> Unit) = CarromPage("Play with computer", onBack, "chess_setup") {
    CarromPanel {
        PanelTitle("Play as")
        Row(Modifier.fillMaxWidth().selectableGroup(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            for (side in PlayAs.entries) {
                val on = side == settings.playAs
                Column(
                    Modifier.weight(1f).clip(RoundedCornerShape(12.dp)).background(if (on) CarromGold.copy(alpha = 0.22f) else Color.Black.copy(alpha = 0.3f))
                        .border(if (on) 2.dp else 1.dp, if (on) CarromGold else Color.White.copy(alpha = 0.18f), RoundedCornerShape(12.dp))
                        .selectable(selected = on, role = Role.RadioButton) { onSave(ChessSettings.PLAY_AS, side.name) }.semantics { contentDescription = "Play as: ${side.label}" }.padding(8.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    val white = painterResource(settings.pieces.picture(PieceKind.King, ChessSide.White))
                    val black = painterResource(settings.pieces.picture(PieceKind.King, ChessSide.Black))
                    Box(Modifier.size(64.dp)) {
                        if (side != PlayAs.Black) Image(white, null, Modifier.size(64.dp).graphicsLayer { if (side == PlayAs.Random) { translationX = -size.width * 0.2f } })
                        if (side != PlayAs.White) Image(black, null, Modifier.size(64.dp).graphicsLayer { if (side == PlayAs.Random) { translationX = size.width * 0.2f } })
                    }
                    Text(side.label, color = if (on) CarromGold else Color.White, fontWeight = FontWeight.Bold, fontSize = tableSp(14.dp))
                }
            }
        }
    }
    CarromPanel {
        ChoiceGrid("Difficulty", ChessLevel.entries.map { it.label }, settings.level.ordinal, 3) { onSave(ChessSettings.LEVEL, ChessLevel.entries[it].name) }
        Note(settings.level.note + ".")
    }
    CarromPanel { TimeChoice(settings.time, onSave) }
    GoldButton("Start game", onPlay, Modifier.fillMaxWidth().testTag("chess_start"))
}

@Composable
internal fun ChessStatsPage(stats: ChessStats, history: List<ChessRecord>, onBack: () -> Unit, onOpen: (ChessRecord) -> Unit) = CarromPage("Statistics", onBack, "chess_stats_page") {
    for ((title, t) in listOf("Against the computer" to stats.computer, "With friends" to stats.friends)) CarromPanel(Modifier.testTag("chess_tally_$title")) {
        PanelTitle(title)
        Row(Modifier.fillMaxWidth()) {
            for ((name, value) in listOf("Played" to t.played, "Won" to t.won, "Lost" to t.lost, "Drawn" to t.drawn, "Win rate" to (t.winPercent?.let { "$it%" } ?: "–")))
                Column(Modifier.weight(1f).semantics(mergeDescendants = true) {}, horizontalAlignment = Alignment.CenterHorizontally) {
                    Text("$value", color = CarromGold, fontWeight = FontWeight.ExtraBold, fontSize = tableSp(20.dp), maxLines = 1)
                    Text(name, color = Soft, fontSize = tableSp(12.dp), maxLines = 1)
                }
        }
        Fact("Your moves", t.moves.toString())
        if (title.endsWith("computer")) Fact("Best win", t.best?.label ?: "None yet")
    }
    CarromPanel {
        PanelTitle("Past games")
        if (history.isEmpty()) Note("Finished games appear here, to look through again.")
        val dates = DateFormat.getDateInstance(DateFormat.MEDIUM)
        for (r in history) Row(
            Modifier.fillMaxWidth().heightIn(min = 52.dp).clip(RoundedCornerShape(12.dp)).background(Color.Black.copy(alpha = 0.3f)).clickable(role = Role.Button) { onOpen(r) }.padding(horizontal = 12.dp, vertical = 6.dp).testTag("chess_game_${r.startedAt}"),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(Modifier.weight(1f)) {
                Text(r.rivalName, color = Color.White, fontWeight = FontWeight.Bold, fontSize = tableSp(14.dp), maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text("${dates.format(Date(r.startedAt))} · ${r.end.reason.label} · ${(r.plies + 1) / 2} moves", color = Soft, fontSize = tableSp(12.dp), lineHeight = tableSp(16.dp))
            }
            Text(when (r.outcome) { 1 -> "Won"; 0 -> "Draw"; else -> "Lost" }, color = when (r.outcome) { 1 -> CarromGreen; 0 -> Color.White; else -> CarromRed }, fontWeight = FontWeight.ExtraBold, fontSize = tableSp(14.dp))
        }
        if (history.size >= ChessArchive.KEEP) Note("The last ${ChessArchive.KEEP} games are kept.")
    }
}

/** The rules, in sections: a title and its lines. */
internal val CHESS_HELP: List<Pair<String, List<String>>> = listOf(
    "The aim" to listOf("Attack the other king so that it cannot get away: checkmate. White moves first, then you take turns.", "Tap a piece to see where it can go, then tap a square. Or drag it there."),
    "The pieces" to listOf(
        "The king moves one square in any direction.", "The queen moves any distance in any direction.", "The rook moves any distance straight, the bishop any distance diagonally.",
        "The knight jumps in an L: two squares one way and one to the side, over anything in between.", "The pawn moves one square forward, or two from where it starts, and captures one square diagonally forward.",
    ),
    "Special moves" to listOf(
        "Castling: if neither has moved and nothing stands between them, move the king two squares towards a rook and the rook hops over. Not out of check, through it or into it.",
        "En passant: a pawn that has just moved two squares can be captured as if it had moved only one, but only at once.",
        "Promotion: a pawn that reaches the far side becomes a queen, rook, bishop or knight, as you choose.",
    ),
    "Check and the end" to listOf(
        "A king under attack is in check, and must get out of it at once. No move may leave your own king in check.",
        "If there is no way out it is checkmate and the game is over.", "The game is a draw when the player to move has no legal move but isn't in check (stalemate), when the same position comes up a third time, after fifty moves each with no capture or pawn move, and when neither side has enough pieces left to win.",
        "With a clock, a player whose time runs out loses, unless the other could not have won with what they have.",
    ),
    "In this game" to listOf(
        "Against the computer you can undo, ask for a hint, and start again. With friends you can offer a draw or resign.", "Moves shows the whole game: touch a move to see the board as it was.",
    ),
)

@Composable
internal fun ChessHelp(onBack: () -> Unit) = CarromPage("How to play", onBack, "chess_help") {
    for ((title, lines) in CHESS_HELP) CarromPanel { PanelTitle(title); for (l in lines) Note(l, color = Color.White) }
}

/** What plays the computer's side, and the licence it comes under. */
@Composable
internal fun ChessEngineInfo(engine: String, onBack: () -> Unit, onSource: () -> Unit, onLicence: () -> Unit, licence: String?) = CarromPage("About the engine", onBack, "chess_engine") {
    CarromPanel {
        PanelTitle("Playing now: $engine")
        Note("The computer's moves and hints come from Stockfish 11, one of the strongest chess engines there is. It runs on this phone as a program of its own and never uses the internet.", color = Color.White)
        Note("Stockfish is free software by Tord Romstad, Marco Costalba, Joona Kiiski, Gary Linscott and many others, used here unchanged under the GNU General Public License, version 3. It comes with no warranty. You may use, study, share and change it under that licence; its complete source code comes with this app.", color = Color.White)
        PlainButton("Get Stockfish's source code", onSource, Modifier.fillMaxWidth().testTag("chess_source"))
        PlainButton(if (licence == null) "Read the licence" else "Hide the licence", onLicence, Modifier.fillMaxWidth().testTag("chess_licence"))
        Note("If a phone can't run Stockfish, a smaller engine written for AKAgames plays instead.")
    }
    if (licence != null) CarromPanel { Note(licence) }
}
