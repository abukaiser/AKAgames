package com.akagames.app.games.carrom

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.BarChart
import androidx.compose.material.icons.filled.Group
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Palette
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.SmartToy
import androidx.compose.material.icons.filled.Wifi
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.akagames.app.games.spades.RoundIconButton
import com.akagames.app.games.spades.tablePanel
import com.akagames.app.games.spades.tableSp
import com.akagames.app.ui.AkaIcons

/** Carrom's own front page. */
@Composable
internal fun CarromHome(
    title: String,
    settings: CarromSettings,
    /** What the saved match is, if there is one. */
    saved: String?,
    onBack: () -> Unit,
    onHelp: () -> Unit,
    onSettings: () -> Unit,
    onContinue: () -> Unit,
    onPlay: () -> Unit,
    onMode: (CarromMode) -> Unit,
    onComputer: () -> Unit,
    onSamePhone: () -> Unit,
    onFriends: () -> Unit,
    onDesigns: () -> Unit,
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
            Modifier.weight(1f).widthIn(max = 560.dp).fillMaxWidth().verticalScroll(rememberScrollState()).padding(start = 14.dp, end = 14.dp, bottom = 20.dp).testTag("carrom_home"),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            BoardPicture(settings.board, settings.coins, settings.striker, Modifier.widthIn(max = 250.dp).fillMaxWidth(0.62f).aspectRatio(1f))
            if (saved != null) MenuRow(Icons.Filled.PlayArrow, "Continue your match", saved, onContinue, Modifier.testTag("carrom_continue"))
            Choices("Mode", CarromMode.entries.map { it.short }, settings.lastMode.ordinal, { onMode(CarromMode.entries[it]) })
            GoldButton("PLAY", onPlay, Modifier.fillMaxWidth().testTag("carrom_play"), note = quickNote(settings))
            MenuRow(Icons.Filled.SmartToy, "Play with computer", "Easy, Medium or Hard, alone or with a computer partner", onComputer, Modifier.testTag("carrom_computer"))
            MenuRow(Icons.Filled.Group, "Play on this phone", "2 or 4 people sharing one phone", onSamePhone, Modifier.testTag("carrom_same_phone"))
            MenuRow(Icons.Filled.Wifi, "Play with friends", "2 or 4 people, each on their own phone, on the same Wi-Fi", onFriends, Modifier.testTag("carrom_friends"))
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                PlainButton("Designs", onDesigns, Modifier.weight(1f).testTag("carrom_designs"), Icons.Filled.Palette)
                PlainButton("Statistics", onStats, Modifier.weight(1f).testTag("carrom_stats"), Icons.Filled.BarChart)
            }
            PlainButton("Settings", onSettings, Modifier.fillMaxWidth().testTag("carrom_settings"), Icons.Filled.Settings)
        }
    }
}

internal val CarromMode.short get() = when (this) { CarromMode.Classic -> "Classic"; CarromMode.Freestyle -> "Freestyle"; CarromMode.DiscPool -> "Disc Pool" }

private fun quickNote(s: CarromSettings) = "${s.lastMode.short} · " + when {
    s.lastOpponent == CarromOpponent.Computer && s.players == 4 -> "4 players, computer (${s.level.label})"
    s.lastOpponent == CarromOpponent.Computer -> "vs computer (${s.level.label})"
    else -> "${s.players} people on this phone"
}

/** Who plays and which mode: three cards, each with its own Play button. */
@Composable
internal fun CarromSetup(opponent: CarromOpponent, settings: CarromSettings, onBack: () -> Unit, onSave: (String, String) -> Unit, onPlay: (CarromMode) -> Unit) {
    val computer = opponent == CarromOpponent.Computer
    CarromPage(if (computer) "Play with computer" else "Play on this phone", onBack, "carrom_setup") {
        CarromPanel {
            PlayersChoice(settings.players) { onSave(CarromSettings.PLAYERS, it.toString()) }
            Note(
                if (settings.players == 4) "Two teams. Partners sit across from each other" + if (computer) ", and the computer plays your partner too." else "."
                else if (computer) "You against the computer." else "One against one.",
            )
            if (computer) Choices("Difficulty", CarromLevel.entries.map { it.label }, settings.level.ordinal, { onSave(CarromSettings.LEVEL, CarromLevel.entries[it].name) })
            else if (settings.players == 2) Choices("How you sit", Seating.entries.map { it.label }, settings.seating.ordinal, { onSave(CarromSettings.SEATING, Seating.entries[it].name) })
        }
        for (mode in CarromMode.entries) ModeCard(mode, settings) { onPlay(mode) }
    }
}

@Composable
internal fun PlayersChoice(players: Int, onPlayers: (Int) -> Unit) = Choices("Players", listOf("2 players", "4 players (2 v 2)"), if (players == 4) 1 else 0, { onPlayers(if (it == 1) 4 else 2) })

@Composable
private fun ModeCard(mode: CarromMode, settings: CarromSettings, onPlay: () -> Unit) {
    Row(Modifier.fillMaxWidth().tablePanel(PanelShape, 1.dp, CarromGold.copy(alpha = 0.3f)).padding(12.dp).testTag("carrom_mode_${mode.id}"), verticalAlignment = Alignment.CenterVertically) {
        ModePicture(mode, settings, Modifier.size(92.dp))
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text(mode.title, color = Color.White, fontWeight = FontWeight.ExtraBold, fontSize = tableSp(18.dp), modifier = Modifier.semantics { heading() })
            Note(if (mode == CarromMode.Freestyle) "Any coin counts: black 10, white 20, red Queen 50. First to ${settings.target} wins." else mode.blurb)
            GoldButton("Play", onPlay, Modifier.fillMaxWidth().testTag("carrom_start_${mode.id}").semantics { contentDescription = "Play ${mode.title}" })
        }
    }
}

/** What the mode is about, in coins. */
@Composable
private fun ModePicture(mode: CarromMode, settings: CarromSettings, modifier: Modifier) {
    Box(modifier.clip(RoundedCornerShape(14.dp)), contentAlignment = Alignment.Center) {
        // A corner of the board, with its pocket.
        Image(painterResource(settings.board.picture), null, Modifier.fillMaxSize().graphicsLayer { scaleX = 2.3f; scaleY = 2.3f; transformOrigin = androidx.compose.ui.graphics.TransformOrigin(0f, 0f) })
        @Composable
        fun coin(id: Int, x: Int, y: Int, size: Int = 34, text: String? = null) {
            Box(Modifier.align(Alignment.TopStart).padding(start = x.dp, top = y.dp).size(size.dp), contentAlignment = Alignment.Center) {
                Image(painterResource(id), null, Modifier.fillMaxSize())
                if (text != null) Text(
                    text, color = Color.White, fontWeight = FontWeight.Black, fontSize = tableSp(11.dp),
                    modifier = Modifier.clip(RoundedCornerShape(5.dp)).background(Color(0xCC1C0C06)).padding(horizontal = 3.dp),
                )
            }
        }
        val c = settings.coins
        when (mode) {
            CarromMode.Classic -> { coin(c.queen, 50, 14); coin(c.white, 22, 42); coin(c.black, 54, 52) }
            CarromMode.Freestyle -> { coin(c.queen, 48, 10, 38, "50"); coin(c.white, 14, 44, 38, "20"); coin(c.black, 52, 50, 38, "10") }
            CarromMode.DiscPool -> { coin(c.white, 48, 14); coin(c.white, 20, 48); coin(c.black, 54, 50) }
        }
    }
}

/** Choosing strikers, coins and boards. They only look different; nothing plays any better. */
@Composable
internal fun CarromDesigns(settings: CarromSettings, stats: CarromStats, onBack: () -> Unit, onSave: (String, String) -> Unit) = CarromPage("Designs", onBack, "carrom_design_page") {
    BoardPicture(settings.board, settings.coins, settings.striker, Modifier.widthIn(max = 280.dp).fillMaxWidth(0.68f).aspectRatio(1f))
    Note("Designs change how your table looks, never how it plays. Win matches to open the rest: you have won ${stats.won}.", align = TextAlign.Center)
    DesignRow("Strikers", StrikerLook.entries, settings.striker, stats, { onSave(CarromSettings.STRIKER, it.name) }) { Image(painterResource(it.picture), null, Modifier.size(52.dp)) }
    DesignRow("Coins", CoinLook.entries, settings.coins, stats, { onSave(CarromSettings.COINS, it.name) }) {
        Box(Modifier.size(width = 66.dp, height = 52.dp)) {
            Image(painterResource(it.white), null, Modifier.size(32.dp).align(Alignment.TopStart))
            Image(painterResource(it.black), null, Modifier.size(32.dp).align(Alignment.TopEnd))
            Image(painterResource(it.queen), null, Modifier.size(32.dp).align(Alignment.BottomCenter))
        }
    }
    DesignRow("Boards", BoardLook.entries, settings.board, stats, { onSave(CarromSettings.BOARD, it.name) }) { Image(painterResource(it.picture), null, Modifier.size(64.dp)) }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun <T : CarromDesign> DesignRow(title: String, all: List<T>, chosen: T, stats: CarromStats, onPick: (T) -> Unit, picture: @Composable (T) -> Unit) = CarromPanel {
    PanelTitle(title)
    FlowRow(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp), maxItemsInEachRow = 3) {
        for (d in all) {
            val open = d.unlock.isOpen(stats)
            val on = d == chosen
            val wins = (d.unlock as? Unlock.Wins)?.count ?: 0
            val need = if (wins == 1) "Win 1 match" else "Win $wins matches"
            Column(
                Modifier
                    .weight(1f)
                    .heightIn(min = 104.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .background(if (on) CarromGold.copy(alpha = 0.2f) else Color.Black.copy(alpha = 0.3f))
                    .border(if (on) 2.dp else 1.dp, if (on) CarromGold else Color.White.copy(alpha = 0.15f), RoundedCornerShape(12.dp))
                    .selectable(selected = on, enabled = open, role = Role.RadioButton) { onPick(d) }
                    .semantics { contentDescription = "$title: ${d.label}" + if (open) "" else ", locked. $need" }
                    .padding(8.dp)
                    .testTag("carrom_design_${d.name}"),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(5.dp, Alignment.CenterVertically),
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Box(Modifier.graphicsLayer { alpha = if (open) 1f else 0.35f }) { picture(d) }
                    if (!open) Icon(Icons.Filled.Lock, null, tint = Color.White)
                }
                Text(if (open) d.label else need, color = if (on) CarromGold else Color.White, fontWeight = FontWeight.SemiBold, fontSize = tableSp(12.dp), textAlign = TextAlign.Center, lineHeight = tableSp(15.dp))
            }
        }
        // Keeps the last row's tiles as wide as the others.
        repeat((3 - all.size % 3) % 3) { Spacer(Modifier.weight(1f)) }
    }
}

@Composable
internal fun CarromStatsPage(stats: CarromStats, onBack: () -> Unit) = CarromPage("Statistics", onBack, "carrom_stats_page") {
    CarromPanel {
        PanelTitle("Matches")
        StatRow("Played", stats.played)
        StatRow("Won", stats.won)
        StatRow("Lost", stats.lost)
        StatRow("Wins", stats.winPercent?.let { "$it%" } ?: "–")
        StatRow("Winning streak", stats.streak)
        StatRow("Best streak", stats.bestStreak)
    }
    CarromPanel {
        PanelTitle("At the board")
        StatRow("Coins pocketed", stats.coins)
        StatRow("Queens covered (Classic)", if (stats.queens == 0) "–" else "${stats.queensCovered} of ${stats.queens}")
        StatRow("Highest Freestyle score", if (stats.best == 0) "–" else stats.best)
    }
    Note("Matches between people sharing one phone count as played, but not as won or lost. On friends' phones, coins count for whoever opened the room.", align = TextAlign.Center)
}

@Composable
private fun StatRow(label: String, value: Any) {
    Row(Modifier.fillMaxWidth().semantics(mergeDescendants = true) {}, verticalAlignment = Alignment.CenterVertically) {
        Text(label, color = Color.White, fontSize = tableSp(15.dp), modifier = Modifier.weight(1f))
        Text(value.toString(), color = CarromGold, fontWeight = FontWeight.ExtraBold, fontSize = tableSp(17.dp))
    }
}
