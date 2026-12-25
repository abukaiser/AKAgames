package com.akagames.app.games.ludo

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.BarChart
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Group
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Wifi
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.akagames.app.games.carrom.CarromGold
import com.akagames.app.games.carrom.CarromPage
import com.akagames.app.games.carrom.CarromPanel
import com.akagames.app.games.carrom.Choices
import com.akagames.app.games.carrom.GoldButton
import com.akagames.app.games.carrom.MenuRow
import com.akagames.app.games.carrom.Note
import com.akagames.app.games.carrom.PanelTitle
import com.akagames.app.games.carrom.PlainButton
import com.akagames.app.games.carrom.Soft
import com.akagames.app.games.spades.RoundIconButton
import com.akagames.app.games.spades.tableSp
import com.akagames.app.ui.AkaIcons
import kotlin.math.hypot

internal fun Modifier.ludoRoom(): Modifier = drawBehind {
    drawRect(Brush.radialGradient(LudoRoomColors, Offset(size.width / 2, size.height * 0.4f), hypot(size.width, size.height) * 0.62f))
}

/** Ludo's own front page. */
@Composable
internal fun LudoHome(
    title: String,
    settings: LudoSettings,
    /** What the saved game is, if there is one. */
    saved: String?,
    onSave: (String, String) -> Unit,
    onBack: () -> Unit,
    onHelp: () -> Unit,
    onSettings: () -> Unit,
    onContinue: () -> Unit,
    onComputer: () -> Unit,
    onSamePhone: () -> Unit,
    onFriends: () -> Unit,
    onStats: () -> Unit,
) {
    Column(Modifier.fillMaxSize(), horizontalAlignment = Alignment.CenterHorizontally) {
        Row(Modifier.widthIn(max = 560.dp).fillMaxWidth().padding(horizontal = 12.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            RoundIconButton(Icons.AutoMirrored.Filled.ArrowBack, "Back to games", onBack)
            Text(
                title, color = CarromGold, fontWeight = FontWeight.Black, fontSize = tableSp(30.dp), textAlign = TextAlign.Center,
                modifier = Modifier.weight(1f).semantics { heading() },
            )
            RoundIconButton(AkaIcons.Help, "How to play", onHelp)
        }
        Column(
            Modifier.weight(1f).widthIn(max = 560.dp).fillMaxWidth().verticalScroll(rememberScrollState()).padding(start = 14.dp, end = 14.dp, bottom = 20.dp).testTag("ludo_home"),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            BoardPicture(settings.colour, Modifier.widthIn(max = 220.dp).fillMaxWidth(0.52f).aspectRatio(1f))
            if (saved != null) MenuRow(Icons.Filled.PlayArrow, "Continue your game", saved, onContinue, Modifier.testTag("ludo_continue"))
            PlayersChoice(settings, onSave)
            ModeChoice(settings, onSave)
            ColourChoice(settings.colour) { onSave(LudoSettings.COLOUR, it.toString()) }
            GoldButton("PLAY", onComputer, Modifier.fillMaxWidth().testTag("ludo_play"), note = "Against the computer (${settings.level.label})")
            MenuRow(Icons.Filled.Wifi, "Play with friends", "2 to 4 people, each on their own phone, on the same Wi-Fi", onFriends, Modifier.testTag("ludo_friends"))
            MenuRow(Icons.Filled.Group, "Play on this phone", "${settings.players} people sharing one phone", onSamePhone, Modifier.testTag("ludo_same_phone"))
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                PlainButton("Statistics", onStats, Modifier.weight(1f).testTag("ludo_stats"), Icons.Filled.BarChart)
                PlainButton("Settings", onSettings, Modifier.weight(1f).testTag("ludo_settings"), Icons.Filled.Settings)
            }
        }
    }
}

/** A small board in the middle of a game. */
@Composable
private fun BoardPicture(view: Int, modifier: Modifier) = BoxWithConstraints(modifier) {
    val px = with(LocalDensity.current) { maxWidth.roundToPx() }.coerceAtLeast(1)
    val pictures = remember(px, view) { LudoPictures(px, view) }
    val stands = remember(view) {
        stands(LudoState(LudoRules(), LudoState.colours(4), listOf(listOf(-1, 5, 20, 53), listOf(-1, -1, 8, 30), listOf(-1, 3, 3, 56), listOf(-1, -1, 12, 41))), view)
    }
    Canvas(Modifier.fillMaxSize()) {
        drawImage(pictures.board)
        with(pictures) { for (s in stands) token(s.colour, s.at, s.scale) }
    }
}

@Composable
internal fun PlayersChoice(settings: LudoSettings, onSave: (String, String) -> Unit) =
    Choices("Players", listOf("2", "3", "4"), settings.players - 2, { onSave(LudoSettings.PLAYERS, (it + 2).toString()) })

@Composable
internal fun ModeChoice(settings: LudoSettings, onSave: (String, String) -> Unit) {
    Choices("Mode", LudoMode.entries.map { it.title }, settings.mode.ordinal, { onSave(LudoSettings.MODE, LudoMode.entries[it].id) })
    Note(settings.mode.blurb)
}

@Composable
private fun ColourChoice(chosen: Int, onPick: (Int) -> Unit) {
    Row(Modifier.fillMaxWidth().selectableGroup(), verticalAlignment = Alignment.CenterVertically) {
        Text("Your colour", color = Soft, fontWeight = FontWeight.SemiBold, fontSize = tableSp(13.dp), modifier = Modifier.weight(1f))
        for (c in LudoColours.indices) {
            val on = c == chosen
            Box(
                Modifier
                    .size(48.dp)
                    .clip(CircleShape)
                    .selectable(selected = on, role = Role.RadioButton) { onPick(c) }
                    .semantics { contentDescription = "Your colour: ${LudoColourNames[c]}" }
                    .padding(5.dp)
                    .clip(CircleShape)
                    .background(LudoColours[c])
                    .border(if (on) 3.dp else 1.dp, Color.White.copy(alpha = if (on) 1f else 0.35f), CircleShape),
                contentAlignment = Alignment.Center,
            ) { if (on) Icon(Icons.Filled.Check, null, tint = Color.White) }
        }
    }
}

internal object LudoHelp {
    val all = listOf(
        "The goal" to "Bring all four of your tokens from your yard, once round the board and up the lane of your colour, to the middle. In Quick, one token starts on the board and two home are enough.",
        "Rolling" to "Tap the die on your turn, then tap the token to move. When only one token can move, it goes by itself; Settings can turn that off.",
        "Coming out" to "A token leaves the yard with a 6. A house rule lets it out with a 1 too.",
        "Rolling again" to "A 6, sending a rival back, or bringing a token home gives you another roll. Three sixes in a row end your turn.",
        "Sending back" to "Land on a rival's token and it goes back to its yard.",
        "Safe squares" to "Nobody is sent back from a star or a coloured start square. With the house rule on, two tokens of one colour together are safe as well.",
        "Getting home" to "You need the exact number to reach the middle.",
        "The dice are fair" to "Every roll is as likely as any other, for you and for the computer.",
    )
}

@Composable
internal fun LudoHelpPage(onBack: () -> Unit) = CarromPage("How to play", onBack, "ludo_help_page") {
    for ((title, text) in LudoHelp.all) CarromPanel {
        PanelTitle(title)
        Note(text, color = Color.White)
    }
}

@Composable
internal fun LudoStatsPage(stats: LudoStats, onBack: () -> Unit) = CarromPage("Statistics", onBack, "ludo_stats_page") {
    CarromPanel {
        PanelTitle("Games")
        StatRow("Played", stats.played)
        StatRow("Won", stats.won)
        StatRow("Wins", stats.winPercent?.let { "$it%" } ?: "–")
        StatRow("Winning streak", stats.streak)
        StatRow("Best streak", stats.bestStreak)
    }
    CarromPanel {
        PanelTitle("On the board")
        StatRow("Tokens brought home", stats.home)
        StatRow("Rivals sent back", stats.captures)
        StatRow("Your tokens sent back", stats.captured)
    }
    Note("Games against the computer and with friends on Wi-Fi count. Games between people sharing one phone don't.", align = TextAlign.Center)
}

@Composable
private fun StatRow(label: String, value: Any) {
    Row(Modifier.fillMaxWidth().semantics(mergeDescendants = true) {}, verticalAlignment = Alignment.CenterVertically) {
        Text(label, color = Color.White, fontSize = tableSp(15.dp), modifier = Modifier.weight(1f))
        Text(value.toString(), color = CarromGold, fontWeight = FontWeight.ExtraBold, fontSize = tableSp(17.dp))
    }
}
