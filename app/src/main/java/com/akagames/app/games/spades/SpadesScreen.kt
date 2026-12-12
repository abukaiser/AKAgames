package com.akagames.app.games.spades

import com.akagames.app.theme.NumberStyle
import androidx.compose.ui.draw.drawBehind
import com.akagames.app.theme.Inter
import androidx.compose.ui.unit.em
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.Path
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutLinearInEasing
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.animateIntAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.lerp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.akagames.app.GameRegistry
import com.akagames.app.sound.Sfx
import com.akagames.app.theme.LocalDarkTheme
import com.akagames.app.theme.LocalReducedMotion
import com.akagames.app.ui.GameControls
import com.akagames.app.ui.GamePanelColors
import com.akagames.app.ui.GameScaffold
import com.akagames.app.ui.GameSettingsDialog
import com.akagames.app.ui.GameSound
import com.akagames.app.ui.LocalAppSettings
import com.akagames.app.ui.ResultKind
import com.akagames.app.ui.RoundResult
import com.akagames.app.ui.SettingChoiceRow
import com.akagames.app.ui.SettingLinkRow
import com.akagames.app.ui.SettingSection
import com.akagames.app.ui.SoundSettingRows
import com.akagames.app.ui.appContainer
import com.akagames.app.ui.gameViewModel
import com.akagames.app.ui.rememberGamePrefs
import com.akagames.app.ui.rememberGameSound
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

object SpadesGame {
    const val ID = "spades"

    val rules = listOf(
        "You and your partner, sitting opposite you, play against the two players on your left and right. The phone plays the other three seats.",
        "Each hand, everyone bids how many of the 13 tricks they expect to win. Bid Nil to try to win none.",
        "Follow the suit that was led if you can. Otherwise play any card; spades are trump and beat every other suit.",
        "Spades can't be led until one has been played on another suit, unless you hold only spades.",
        "Make your team's bid: 10 points per trick bid, plus 1 per extra trick (a bag). Miss it: lose 10 per trick bid.",
        "Every 10 bags costs 100 points. Nil scores 100 if you win no tricks and loses 100 if you win any.",
        "The first team to reach the target wins; a team at −200 loses.",
        "Tap the gear for settings: game speed, the target score, the suggested bid, sound and vibration.",
    )

    @Composable
    fun Screen(onExit: () -> Unit) {
        val vm = gameViewModel { SpadesViewModel(it.records, it.random) }
        val ui by vm.state.collectAsStateWithLifecycle()
        val definition = GameRegistry.find(ID)!!
        val accent = definition.accent.resolve(LocalDarkTheme.current)
        val game = ui.game

        val prefs by rememberGamePrefs(ID)
        val settings = SpadesSettings.from(prefs ?: emptyMap())
        val container = appContainer()
        val scope = rememberCoroutineScope()
        fun save(key: String, value: String) {
            scope.launch { container.gamePrefs.set(ID, key, value) }
        }
        LaunchedEffect(settings.speed) { vm.setSpeed(settings.speed.thinkMillis, settings.speed.trickMillis) }
        LaunchedEffect(prefs != null, settings.target) { if (prefs != null) vm.setTarget(settings.target) }

        val sound = rememberGameSound(settings.sound.on, settings.sound.volume)
        SpadesSoundEffects(ui, sound)
        var showSettings by rememberSaveable { mutableStateOf(false) }

        GameScaffold(
            title = definition.title,
            accent = accent,
            howToPlay = rules,
            roundActive = game.phase != SpadesPhase.GameOver && (game.handNumber > 1 || game.bids[SpadesRules.YOU] != null),
            result = result(ui),
            onRestart = { vm.restart() },
            onExit = onExit,
            fullBleed = true,
            actions = { controls ->
                if (showSettings) {
                    SpadesSettingsDialog(
                        settings = settings,
                        fresh = game.handNumber == 1 && game.phase == SpadesPhase.Bidding && game.bids[SpadesRules.YOU] == null,
                        haptics = LocalAppSettings.current.haptics,
                        onSave = ::save,
                        onHaptics = { on -> scope.launch { container.settings.setHaptics(on) } },
                        onPreview = { volume -> sound.preview(Sfx.TrickWin, volume) },
                        onHelp = { showSettings = false; controls.showHelp() },
                        onNewGame = { showSettings = false; controls.requestRestart() },
                        onDismiss = { showSettings = false },
                    )
                }
            },
        ) { _ ->
            // Text on the table follows the system font size up to 1.3×, so a large font can't
            // push the seats, badges and cards into each other; the table's description reads it all.
            val density = LocalDensity.current
            CompositionLocalProvider(
                LocalDensity provides Density(density.density, density.fontScale.coerceAtMost(TABLE_FONT_SCALE)),
            ) {
                Table(ui, settings, vm, onSettings = { showSettings = true })
            }
        }
    }

    private fun result(ui: SpadesUiState): RoundResult? {
        val g = ui.game
        if (g.phase != SpadesPhase.GameOver) return null
        val score = "Final score ${g.scores[0]} to ${g.scores[1]}."
        return if (g.winner == 0) {
            RoundResult(ResultKind.Win, "You and ${ui.name(2)} win!", score + (ui.wins?.let { " Games won: $it." } ?: ""))
        } else {
            RoundResult(ResultKind.Loss, "${ui.name(1)} and ${ui.name(3)} win", score)
        }
    }

    internal fun hint(g: SpadesState, names: List<String> = listOf("You", "West", "North", "East")): String? = when {
        g.phase == SpadesPhase.GameOver -> null
        g.phase == SpadesPhase.HandOver -> "Hand ${g.handNumber} is over."
        g.trickComplete -> "${names[g.trickWinner!!].let { if (it == "You") "You take" else "$it takes" }} the trick."
        g.phase == SpadesPhase.Bidding && g.turn == SpadesRules.YOU -> "Your bid. Suggested: ${SpadesAi.estimate(g.hands[SpadesRules.YOU]).let { if (it == 0) "Nil" else it }}"
        g.phase == SpadesPhase.Bidding -> "${names[g.turn]} is bidding…"
        g.turn == SpadesRules.YOU -> {
            val led = g.trick.firstOrNull()?.second?.suit
            when {
                led != null && g.hands[0].any { it.suit == led } -> "Your turn: follow ${led.label}."
                led == null && !g.spadesBroken && g.hands[0].any { it.suit != Suit.Spades } -> "Your lead. Spades aren't broken yet."
                else -> "Your turn: tap a card."
            }
        }
        else -> "${names[g.turn]} is playing…"
    }
}

/** The sounds for what changed on the table. A new deal only shuffles. */
internal fun spadesSounds(before: SpadesUiState, after: SpadesUiState): List<Sfx> = buildList {
    val b = before.game
    val a = after.game
    if (after.deal != before.deal) {
        add(Sfx.Deal)
        return@buildList
    }
    if (a.bids.count { it != null } > b.bids.count { it != null }) add(Sfx.Bid)
    if (a.trick.size > b.trick.size) add(Sfx.CardPlay)
    if (a.trickComplete && !b.trickComplete) {
        add(if (SpadesRules.team(a.trickWinner ?: 0) == 0) Sfx.TrickWin else Sfx.TrickLose)
    }
    if (a.phase == SpadesPhase.HandOver && b.phase != SpadesPhase.HandOver) {
        val r = a.lastHand
        add(if (r == null || r.points[0] >= r.points[1]) Sfx.HandWin else Sfx.HandLose)
    }
    if (a.phase == SpadesPhase.GameOver && b.phase != SpadesPhase.GameOver) {
        add(if (a.winner == 0) Sfx.GameWin else Sfx.GameOver)
    }
    fun yourTurn(g: SpadesState) = g.turn == SpadesRules.YOU && !g.trickComplete &&
        (g.phase == SpadesPhase.Bidding || g.phase == SpadesPhase.Playing)
    if (yourTurn(a) && !yourTurn(b)) add(Sfx.YourTurn)
}

@Composable
private fun SpadesSoundEffects(ui: SpadesUiState, sound: GameSound) {
    val last = remember { arrayOfNulls<SpadesUiState>(1) }
    SideEffect {
        val before = last[0]
        last[0] = ui
        if (before == null) {
            sound.play(Sfx.Deal)
        } else if (before !== ui) {
            spadesSounds(before, ui).forEach(sound::play)
        }
    }
}

@Composable
private fun SpadesSettingsDialog(
    settings: SpadesSettings,
    fresh: Boolean,
    haptics: Boolean,
    onSave: (String, String) -> Unit,
    onHaptics: (Boolean) -> Unit,
    onPreview: (Float) -> Unit,
    onHelp: () -> Unit,
    onNewGame: () -> Unit,
    onDismiss: () -> Unit,
) {
    // The slider moves freely and is saved when released.
    var volume by remember { mutableFloatStateOf(settings.sound.volume) }
    GameSettingsDialog(onDismiss = onDismiss) {
        SettingChoiceRow(
            "Game speed",
            SpadesSpeed.entries.map { it.label },
            settings.speed.ordinal,
            { onSave(SpadesSettings.SPEED, SpadesSpeed.entries[it].name) },
        )
        SettingChoiceRow(
            "Play to",
            SpadesRules.TARGETS.map { "$it" },
            SpadesRules.TARGETS.indexOf(settings.target).coerceAtLeast(0),
            { onSave(SpadesSettings.TARGET, SpadesRules.TARGETS[it].toString()) },
            note = if (fresh) "Points needed to win" else "Applies from your next game",
        )
        SettingChoiceRow(
            "Suggested bid",
            listOf("SHOW", "HIDE"),
            if (settings.bidHint) 0 else 1,
            { onSave(SpadesSettings.BID_HINT, if (it == 0) "on" else "off") },
        )
        SoundSettingRows(
            sound = settings.sound.copy(volume = volume),
            onSound = { onSave("sound", if (it) "on" else "off") },
            onVolume = { volume = it },
            onPreview = { onSave("volume", volume.toString()); onPreview(volume) },
            haptics = haptics,
            onHaptics = onHaptics,
        )
        SettingSection("How to play")
        SettingLinkRow("Rules", onHelp)
        SettingLinkRow("New game", onNewGame)
    }
}

private val FeltCenter = Color(0xFF15704A)
private val FeltEdge = Color(0xFF07301F)
private val Gold = Color(0xFFE3B341)
private val Ink = Color(0xFF111827)
private val UsColors = listOf(Color(0xFF3B6FD8), Color(0xFF223F8A))
private val ThemColors = listOf(Color(0xFFC2414F), Color(0xFF7C1D2B))
/** Light backgrounds for the players' portraits, tinted with each team's colour. */
private val UsPortrait = listOf(Color(0xFFEAF1FD), Color(0xFFC9DAF8))
private val ThemPortrait = listOf(Color(0xFFFCEDEF), Color(0xFFF4CDD3))

private const val TABLE_FONT_SCALE = 1.3f

/** Height to width of the cards in your hand. */
private const val HAND_CARD_RATIO = 1.5f

/** A size taken from the table's own scale (the table already caps the system font scale). */
@Composable
private fun tableSp(size: Dp): TextUnit = with(LocalDensity.current) { (size * fontScale).toSp() }

private fun bidLabel(bid: Int) = if (bid == 0) "Nil" else bid.toString()

/** Sizes shared by the parts of the table. */
private class TableMetrics(val w: Dp, val h: Dp) {
    // Your cards: large and tall (bridge-card shape), so they are easy to pick.
    val cardW = minOf((w * 0.22f).coerceIn(56.dp, 104.dp), h * 0.14f)
    val cardH = cardW * HAND_CARD_RATIO
    val backW = (w * 0.1f).coerceIn(30.dp, 48.dp)
    val backH = backW * 1.42f
    val avatar = (w * 0.13f).coerceIn(40.dp, 60.dp)
    val seatBlock = avatar + 34.dp
    val handArea = cardH * 1.26f + 6.dp
    val topReserved = backH * 0.45f + seatBlock + 6.dp
    val bottomReserved = handArea + seatBlock + 6.dp
    val trickW = cardW * 0.85f
    val trickH = trickW * 1.42f
}

/**
 * The whole card table: the other players' card backs peek in from the edges, each seat has an
 * avatar and a speech bubble with its bid, the scores sit in team-coloured badges, the trick is
 * played in the middle and your hand is fanned along the bottom.
 */
@Composable
private fun Table(ui: SpadesUiState, settings: SpadesSettings, vm: SpadesViewModel, onSettings: () -> Unit) {
    val game = ui.game
    val reduced = LocalReducedMotion.current
    val description = buildString {
        append("Card table. Us ${game.scores[0]}, them ${game.scores[1]}, playing to ${game.target}. ")
        for (seat in 0..3) {
            append("${ui.name(seat)}${if (seat == 2) " (your partner)" else ""}: ")
            append(game.bids[seat]?.let { if (it == 0) "bid nil" else "bid $it" } ?: "no bid yet")
            append(", ${game.tricksWon[seat]} tricks. ")
        }
        if (game.trick.isNotEmpty()) {
            append("On the table: ")
            append(game.trick.joinToString { (seat, c) -> "${ui.name(seat)} ${c.spokenName}" })
            append(".")
        }
    }
    BoxWithConstraints(
        Modifier
            .fillMaxSize()
            .clipToBounds()
            .background(Brush.radialGradient(listOf(FeltCenter, FeltEdge)))
            .testTag("spades_table")
            .semantics { contentDescription = description },
    ) {
        val m = TableMetrics(maxWidth, maxHeight)
        val bidding = game.phase == SpadesPhase.Bidding && game.turn == SpadesRules.YOU
        val summary = game.lastHand.takeIf { game.phase == SpadesPhase.HandOver || game.phase == SpadesPhase.GameOver }
        // The seat that led this trick, or is about to lead the next one.
        val leader = when {
            game.trick.isNotEmpty() -> game.trick.first().first
            game.phase == SpadesPhase.Playing -> game.turn
            else -> null
        }
        val celebrating = if (game.trickComplete) game.trickWinner else null

        // North's cards and seat along the top.
        CardBackRow(game.hands[2].size, m.backW, Modifier.align(Alignment.TopCenter).offset(y = -m.backH * 0.55f))
        Row(
            Modifier.align(Alignment.TopCenter).padding(top = m.backH * 0.45f + 4.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            SeatFigure(ui.players, game, 2, m.avatar, leader == 2, celebrating == 2, reduced)
            Bubble(game, 2, reduced)
        }
        ScoreBadge(game, 1, m.w, Modifier.align(Alignment.TopEnd).padding(top = 6.dp, end = 6.dp))

        // The settings gear, top left as on a card-room table.
        IconButton(
            onClick = onSettings,
            modifier = Modifier
                .align(Alignment.TopStart)
                .padding(6.dp)
                .size(48.dp)
                .clip(CircleShape)
                .background(Color(0xFF0B1220).copy(alpha = 0.6f))
                .border(1.dp, Color.White.copy(alpha = 0.18f), CircleShape),
        ) {
            Icon(Icons.Filled.Settings, contentDescription = "Game settings", tint = Color.White.copy(alpha = 0.9f))
        }

        // The middle: West and East at the sides, the trick in the centre.
        BoxWithConstraints(Modifier.fillMaxSize().padding(top = m.topReserved, bottom = m.bottomReserved)) {
            val mw = maxWidth
            val mh = maxHeight
            // Where each seat sits, from the middle of this area: cards fly in from there and back to the trick's winner.
            val sideX = mw / 2 - m.backH * 0.45f - m.avatar / 2 - 4.dp
            val seatAt = listOf(
                Offset2(0.dp, mh / 2 + m.seatBlock + m.handArea * 0.4f),
                Offset2(-sideX, 0.dp),
                Offset2(0.dp, -mh / 2 - m.seatBlock / 2),
                Offset2(sideX, 0.dp),
            )
            CardBackColumn(game.hands[1].size, m.backW, Modifier.align(Alignment.CenterStart).offset(x = -m.backH * 0.55f))
            CardBackColumn(game.hands[3].size, m.backW, Modifier.align(Alignment.CenterEnd).offset(x = m.backH * 0.55f))
            Column(Modifier.align(Alignment.CenterStart).padding(start = m.backH * 0.45f + 4.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                Bubble(game, 1, reduced)
                SeatFigure(ui.players, game, 1, m.avatar, leader == 1, celebrating == 1, reduced)
            }
            Column(Modifier.align(Alignment.CenterEnd).padding(end = m.backH * 0.45f + 4.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                Bubble(game, 3, reduced)
                SeatFigure(ui.players, game, 3, m.avatar, leader == 3, celebrating == 3, reduced)
            }
            if (game.trick.isEmpty() && !bidding && summary == null) {
                Column(Modifier.align(Alignment.Center), horizontalAlignment = Alignment.CenterHorizontally) {
                    Text("♠", color = Color.White.copy(alpha = 0.14f), fontSize = tableSp(56.dp), lineHeight = tableSp(60.dp))
                    Text("Goal: ${game.target}", color = Color.White.copy(alpha = 0.22f), fontWeight = FontWeight.Bold, fontSize = tableSp(22.dp))
                }
            }

            // The trick: each card flies in from its player, the winning card pulses, then they all
            // slide to the winner.
            val trickKey = game.trick.firstOrNull()?.second to game.tricksWon.sum()
            var gathering by remember(trickKey) { mutableStateOf(false) }
            LaunchedEffect(trickKey, game.trickComplete) {
                if (game.trickComplete && !reduced) {
                    delay(vm.trickMillis * 55 / 100)
                    gathering = true
                }
            }
            val slot = listOf(
                Offset2(0.dp, m.trickH * 0.5f),
                Offset2(-m.trickW * 0.8f, 0.dp),
                Offset2(0.dp, -m.trickH * 0.5f),
                Offset2(m.trickW * 0.8f, 0.dp),
            )
            for ((seat, card) in game.trick) {
                key(card) {
                    TrickCard(
                        card = card,
                        from = seatAt[seat],
                        slot = slot[seat],
                        to = seatAt[game.trickWinner ?: seat],
                        rotation = listOf(-4f, 6f, 3f, -7f)[seat],
                        width = m.trickW,
                        height = m.trickH,
                        winning = game.trickComplete && game.trickWinner == seat,
                        gathering = gathering,
                        gatherMillis = (vm.trickMillis * 40 / 100).toInt(),
                        reduced = reduced,
                    )
                }
            }
            if (!bidding && summary == null) {
                SpadesGame.hint(game, ui.players.map { it.name })?.let { StatusPill(it, Modifier.align(Alignment.BottomCenter).padding(horizontal = badgeWidth(m.w) + 10.dp)) }
            }
        }

        // Your seat and your team's score, just above your cards.
        Row(
            Modifier.align(Alignment.BottomCenter).padding(bottom = m.handArea + 2.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            SeatFigure(ui.players, game, 0, m.avatar, leader == 0, celebrating == 0, reduced)
            Bubble(game, 0, reduced)
        }
        ScoreBadge(game, 0, m.w, Modifier.align(Alignment.BottomStart).padding(start = 6.dp, bottom = m.handArea + 4.dp))

        // Panels over the table: your bid, and the result of each hand.
        val overlay = Modifier.fillMaxSize().padding(start = 12.dp, end = 12.dp, top = 8.dp, bottom = m.handArea + 4.dp)
        when {
            bidding -> Box(overlay, contentAlignment = Alignment.Center) { BidPanel(game, settings.bidHint, vm) }
            summary != null -> Box(overlay, contentAlignment = Alignment.Center) {
                key(game.handNumber, ui.deal) { HandSummary(game, summary, reduced, vm::nextHand) }
            }
        }

        Hand(game, ui.deal, m.cardW, reduced, vm::play, Modifier.align(Alignment.BottomCenter).fillMaxWidth().height(m.handArea))
    }
}

private data class Offset2(val x: Dp, val y: Dp)

@Composable
private fun BoxScope.TrickCard(
    card: Card,
    from: Offset2,
    slot: Offset2,
    to: Offset2,
    rotation: Float,
    width: Dp,
    height: Dp,
    winning: Boolean,
    gathering: Boolean,
    gatherMillis: Int,
    reduced: Boolean,
) {
    val fly = remember { Animatable(if (reduced) 1f else 0f) }
    LaunchedEffect(Unit) { fly.animateTo(1f, tween(300, easing = FastOutSlowInEasing)) }
    val gather = remember { Animatable(0f) }
    LaunchedEffect(gathering) {
        if (gathering) gather.animateTo(1f, tween(gatherMillis.coerceAtLeast(120), easing = FastOutLinearInEasing))
    }
    val pulse by animateFloatAsState(
        if (winning && !reduced) 1.12f else 1f,
        spring(dampingRatio = Spring.DampingRatioMediumBouncy, stiffness = Spring.StiffnessMediumLow),
        label = "win",
    )
    val f = fly.value
    val g = gather.value
    val x = lerp(lerp(from.x, slot.x, f), to.x, g)
    val y = lerp(lerp(from.y, slot.y, f), to.y, g)
    CardFace(
        card,
        Modifier
            .align(Alignment.Center)
            .offset(x, y)
            .size(width, height)
            .graphicsLayer {
                rotationZ = rotation + (1f - f) * 25f
                val s = pulse * (0.75f + 0.25f * f) * (1f - 0.45f * g)
                scaleX = s
                scaleY = s
                alpha = 1f - 0.85f * g
            },
        highlight = winning,
    )
}

/**
 * An avatar in the team's colour with the seat's name. A gold ring shows whose turn it is (it pops
 * when the turn arrives), a "LEAD" tag marks who led the trick, and "+1" rises when the seat wins one.
 */
@Composable
private fun SeatFigure(players: List<Player>, game: SpadesState, seat: Int, size: Dp, leads: Boolean, wonTrick: Boolean, reduced: Boolean) {
    val active = game.turn == seat && !game.trickComplete &&
        (game.phase == SpadesPhase.Bidding || game.phase == SpadesPhase.Playing)
    val pop = remember { Animatable(1f) }
    LaunchedEffect(active, wonTrick) {
        if ((active || wonTrick) && !reduced) {
            pop.snapTo(1.18f)
            pop.animateTo(1f, spring(dampingRatio = 0.4f, stiffness = 500f))
        }
    }
    Box(contentAlignment = Alignment.TopCenter) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Box {
                Box(
                    Modifier
                        .size(size)
                        .graphicsLayer {
                            scaleX = pop.value
                            scaleY = pop.value
                        }
                        .border(if (active || wonTrick) 3.dp else 2.dp, if (active || wonTrick) Gold else (if (SpadesRules.team(seat) == 0) UsColors else ThemColors)[0], CircleShape)
                        .padding(3.dp)
                        .clip(CircleShape),
                    contentAlignment = Alignment.Center,
                ) {
                    val us = SpadesRules.team(seat) == 0
                    PlayerPortrait(players[seat].face, if (us) UsPortrait else ThemPortrait, (if (us) UsColors else ThemColors)[0], Modifier.fillMaxSize())
                }
                androidx.compose.animation.AnimatedVisibility(
                    visible = leads,
                    enter = scaleIn() + fadeIn(),
                    exit = scaleOut() + fadeOut(),
                    modifier = Modifier.align(Alignment.TopEnd).offset(x = 10.dp, y = (-4).dp),
                ) {
                    Text(
                        "LEAD",
                        color = Ink,
                        fontWeight = FontWeight.Bold,
                        fontSize = tableSp(8.dp),
                        lineHeight = tableSp(9.dp),
                        letterSpacing = 0.6.sp,
                        modifier = Modifier.background(Gold, RoundedCornerShape(4.dp)).padding(horizontal = 4.dp, vertical = 1.dp),
                    )
                }
            }
            Box(
                Modifier
                    .padding(top = 3.dp)
                    .background(Color.Black.copy(alpha = 0.35f), RoundedCornerShape(50))
                    .padding(horizontal = 8.dp, vertical = 1.dp),
            ) {
                Text(
                    players[seat].name,
                    color = if (active) Gold else Color.White.copy(alpha = 0.9f),
                    fontWeight = FontWeight.Medium,
                    fontSize = tableSp(11.dp),
                    maxLines = 1,
                )
            }
        }
        androidx.compose.animation.AnimatedVisibility(
            visible = wonTrick && !reduced,
            enter = fadeIn(tween(150)) + slideInVertically(tween(450)) { it },
            exit = fadeOut(tween(250)) + slideOutVertically(tween(250)) { -it },
            modifier = Modifier.offset(y = -size * 0.55f),
        ) {
            Text("+1", color = Gold, fontWeight = FontWeight.ExtraBold, fontSize = tableSp(20.dp))
        }
    }
}

/** A speech bubble with the seat's bid, then its tricks won ("won/bid"); it pops when it changes. */
@Composable
private fun Bubble(game: SpadesState, seat: Int, reduced: Boolean) {
    val bid = game.bids[seat] ?: return
    val text = if (game.phase == SpadesPhase.Bidding) "Bid ${bidLabel(bid)}" else "${game.tricksWon[seat]}/${bidLabel(bid)}"
    key(text) {
        val pop = remember { Animatable(if (reduced) 1f else 0.4f) }
        LaunchedEffect(Unit) { pop.animateTo(1f, spring(dampingRatio = 0.45f, stiffness = 600f)) }
        Surface(
            shape = RoundedCornerShape(8.dp),
            color = Color(0xFF0B1220).copy(alpha = 0.78f),
            contentColor = Color.White,
            border = BorderStroke(1.dp, Color.White.copy(alpha = 0.18f)),
            modifier = Modifier.graphicsLayer {
                scaleX = pop.value
                scaleY = pop.value
            },
        ) {
            Text(
                text,
                fontWeight = FontWeight.SemiBold,
                fontSize = tableSp(12.dp),
                maxLines = 1,
                style = NumberStyle,
                modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
            )
        }
    }
}

private fun teamStatus(game: SpadesState, team: Int): String {
    val seats = listOf(team, team + 2)
    val bids = seats.map { game.bids[it] }
    return when (game.phase) {
        SpadesPhase.Bidding -> if (bids.all { it != null }) "Bid ${bids.sumOf { it!! }}" else "Bidding"
        SpadesPhase.GameOver -> if (game.winner == team) "Winner" else "Final"
        else -> "Won ${seats.sumOf { game.tricksWon[it] }}/${bids.sumOf { it ?: 0 }}"
    }
}

private fun badgeWidth(tableWidth: Dp) = (tableWidth * 0.22f).coerceIn(76.dp, 110.dp)

/** The team's score in its colour: blue for you and North, red for West and East. The score counts up. */
@Composable
private fun ScoreBadge(game: SpadesState, team: Int, tableWidth: Dp, modifier: Modifier) {
    val width = badgeWidth(tableWidth)
    val shape = RoundedCornerShape(8.dp)
    val score by animateIntAsState(game.scores[team], tween(700), label = "score")
    Column(
        modifier
            .width(width)
            .clip(shape)
            .background(Color(0xFF0B1220).copy(alpha = 0.72f))
            .drawBehind { drawRect((if (team == 0) UsColors else ThemColors)[0], size = Size(size.width, 3.dp.toPx())) }
            .border(1.dp, Color.White.copy(alpha = 0.14f), shape)
            .padding(horizontal = 4.dp, vertical = 6.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text(if (team == 0) "US" else "THEM", color = Color.White.copy(alpha = 0.6f), fontWeight = FontWeight.SemiBold, fontSize = tableSp(10.dp), letterSpacing = 1.2.sp, maxLines = 1)
        Text(score.toString(), color = Color.White, style = NumberStyle, fontWeight = FontWeight.SemiBold, fontSize = tableSp(width * 0.22f), maxLines = 1)
        Box(Modifier.padding(vertical = 3.dp).fillMaxWidth(0.7f).height(1.dp).background(Color.White.copy(alpha = 0.15f)))
        Text(teamStatus(game, team), color = Color.White.copy(alpha = 0.9f), fontWeight = FontWeight.Medium, fontSize = tableSp(11.dp), maxLines = 1, textAlign = TextAlign.Center)
        Text("Bags ${game.bags[team]}", color = Color.White.copy(alpha = 0.55f), fontSize = tableSp(10.dp), maxLines = 1)
    }
}

@Composable
private fun StatusPill(text: String, modifier: Modifier) {
    Box(
        modifier
            .background(Color.Black.copy(alpha = 0.35f), RoundedCornerShape(50))
            .padding(horizontal = 14.dp, vertical = 5.dp)
            .semantics { liveRegion = LiveRegionMode.Polite },
    ) {
        val size = tableSp(14.dp)
        Text(text, color = Color.White, fontSize = size, lineHeight = size * 1.25f, textAlign = TextAlign.Center, maxLines = 3)
    }
}

/** A dark panel with a gold edge and a gold title, used for the bid picker and the hand results. */
@Composable
private fun Panel(title: String, modifier: Modifier, content: @Composable () -> Unit) {
    Surface(
        modifier = modifier,
        shape = RoundedCornerShape(14.dp),
        color = Color.Transparent,
        contentColor = Color.White,
        border = BorderStroke(1.dp, GamePanelColors.Edge),
        shadowElevation = 8.dp,
    ) {
        Column(Modifier.background(Brush.verticalGradient(listOf(GamePanelColors.Top, GamePanelColors.Bottom))), horizontalAlignment = Alignment.CenterHorizontally) {
            Text(title, color = Color.White, fontWeight = FontWeight.SemiBold, fontSize = tableSp(19.dp), maxLines = 1, modifier = Modifier.padding(top = 12.dp, bottom = 10.dp))
            Box(Modifier.fillMaxWidth().height(1.dp).background(GamePanelColors.Edge))
            content()
        }
    }
}

@Composable
private fun GreenButton(text: String, onClick: () -> Unit, modifier: Modifier, enabled: Boolean = true) {
    Button(
        onClick = onClick,
        enabled = enabled,
        colors = ButtonDefaults.buttonColors(
            containerColor = Color.Transparent,
            contentColor = Color.White,
            disabledContainerColor = Color.Transparent,
            disabledContentColor = Color.White.copy(alpha = 0.5f),
        ),
        shape = RoundedCornerShape(10.dp),
        modifier = modifier
            .heightIn(min = 48.dp)
            .clip(RoundedCornerShape(10.dp))
            .background(Brush.verticalGradient(if (enabled) GamePanelColors.Green else listOf(Color(0xFF4B5563), Color(0xFF374151)))),
    ) { Text(text, fontWeight = FontWeight.SemiBold, fontSize = tableSp(17.dp), maxLines = 1) }
}

/** "Select your bid": a grid of Nil and 1–13 (starting on the suggested bid when shown) and a Bid button. */
@Composable
private fun BidPanel(game: SpadesState, showHint: Boolean, vm: SpadesViewModel) {
    val hand = game.hands[SpadesRules.YOU]
    val suggested = remember(hand) { SpadesAi.estimate(hand) }
    var selected by remember(hand, showHint) { mutableIntStateOf(if (showHint) suggested else -1) }
    BoxWithConstraints(contentAlignment = Alignment.Center) {
        val panelW = minOf(maxWidth, 320.dp)
        val gap = 8.dp
        val tileW = (panelW - 32.dp - gap * 3) / 4
        val fixed = 50.dp + 22.dp + 52.dp + 32.dp + gap * 6
        val tileH = minOf(tileW * 0.66f, (maxHeight - fixed) / 4).coerceAtLeast(34.dp)
        Panel("Select your bid", Modifier.width(panelW)) {
            Column(
                Modifier.padding(16.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(gap),
            ) {
                listOf(0..3, 4..7, 8..11, 12..13).forEach { range ->
                    Row(horizontalArrangement = Arrangement.spacedBy(gap)) {
                        range.forEach { b -> BidTile(b, selected == b, tileW, tileH) { selected = b } }
                    }
                }
                if (showHint) {
                    Text("Suggested: ${bidLabel(suggested)}", color = Color.White.copy(alpha = 0.75f), fontSize = tableSp(14.dp), maxLines = 1)
                }
                GreenButton(
                    if (selected >= 0) "Bid ${bidLabel(selected)}" else "Bid",
                    { if (selected >= 0) vm.bid(selected) },
                    Modifier.width(tileW * 2 + gap).testTag("spades_bid_confirm"),
                    enabled = selected >= 0,
                )
            }
        }
    }
}

@Composable
private fun BidTile(bid: Int, selected: Boolean, width: Dp, height: Dp, onSelect: () -> Unit) {
    val shape = RoundedCornerShape(8.dp)
    val scale by animateFloatAsState(if (selected) 1.04f else 1f, spring(dampingRatio = 0.6f), label = "tile")
    Box(
        Modifier
            .size(width, height)
            .graphicsLayer {
                scaleX = scale
                scaleY = scale
            }
            .clip(shape)
            .background(if (selected) Gold else Color.White.copy(alpha = 0.06f))
            .border(1.dp, if (selected) Gold else Color.White.copy(alpha = 0.14f), shape)
            .selectable(selected = selected, role = Role.RadioButton, onClick = onSelect)
            .testTag("spades_bid_$bid"),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            bidLabel(bid),
            color = if (selected) Ink else Color.White,
            fontWeight = FontWeight.SemiBold,
            fontSize = tableSp(minOf(height * 0.38f, 20.dp)),
            maxLines = 1,
        )
    }
}

/**
 * The hand's result, like a score sheet: each team's bid and tricks, the points for this hand and
 * the new total, counting up. The leading team's row is gold.
 */
@Composable
private fun HandSummary(game: SpadesState, r: HandResult, reduced: Boolean, onNext: () -> Unit) {
    val enter = remember { Animatable(if (reduced) 1f else 0f) }
    val count = remember { Animatable(if (reduced) 1f else 0f) }
    LaunchedEffect(Unit) {
        enter.animateTo(1f, spring(dampingRatio = 0.6f, stiffness = 300f))
        count.animateTo(1f, tween(900, easing = LinearEasing))
    }
    val leader = if (game.scores[0] >= game.scores[1]) 0 else 1
    Panel(
        "Hand ${game.handNumber}",
        Modifier
            .widthIn(max = 360.dp)
            .fillMaxWidth()
            .graphicsLayer {
                val s = 0.85f + 0.15f * enter.value
                scaleX = s
                scaleY = s
                alpha = enter.value.coerceIn(0f, 1f)
            },
    ) {
        Column(Modifier.padding(14.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(Modifier.fillMaxWidth().padding(horizontal = 4.dp)) {
                listOf("Team" to 1.3f, "Won" to 0.9f, "Hand" to 1f, "Total" to 1.1f).forEach { (label, weight) ->
                    Text(label, color = Color.White.copy(alpha = 0.75f), fontSize = tableSp(13.dp), textAlign = TextAlign.Center, modifier = Modifier.weight(weight))
                }
            }
            for (t in 0..1) {
                val points = r.points[t]
                val before = game.scores[t] - points
                val shownPoints = (points * count.value).toInt()
                val shownTotal = before + shownPoints
                val gold = t == leader
                Row(
                    Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(8.dp))
                        .background(
                            if (gold) Brush.horizontalGradient(listOf(Color(0xFFF5B82E), Color(0xFFE08A0B)))
                            else Brush.horizontalGradient(listOf(Color(0xFF26201A), Color(0xFF15110D))),
                        )
                        .border(1.dp, Gold.copy(alpha = 0.4f), RoundedCornerShape(8.dp))
                        .padding(vertical = 8.dp, horizontal = 4.dp)
                        .testTag("spades_result_$t"),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Row(Modifier.weight(1.3f), horizontalArrangement = Arrangement.Center, verticalAlignment = Alignment.CenterVertically) {
                        MiniAvatar(t)
                        Spacer(Modifier.width(2.dp))
                        MiniAvatar(t)
                        Spacer(Modifier.width(4.dp))
                        Text(if (t == 0) "Us" else "Them", fontWeight = FontWeight.Bold, fontSize = tableSp(13.dp), color = if (gold) Ink else Color.White, maxLines = 1)
                    }
                    val textColor = if (gold) Ink else Color.White
                    Text("${r.tricks[t]}/${r.bids[t]}", color = textColor, fontSize = tableSp(15.dp), textAlign = TextAlign.Center, modifier = Modifier.weight(0.9f), maxLines = 1)
                    Text(
                        (if (shownPoints >= 0) "+" else "") + shownPoints,
                        color = textColor,
                        fontWeight = FontWeight.Bold,
                        fontSize = tableSp(18.dp),
                        textAlign = TextAlign.Center,
                        modifier = Modifier.weight(1f),
                        maxLines = 1,
                    )
                    Text(shownTotal.toString(), color = textColor, fontWeight = FontWeight.ExtraBold, fontSize = tableSp(20.dp), textAlign = TextAlign.Center, modifier = Modifier.weight(1.1f), maxLines = 1)
                }
            }
            val bagNote = buildList {
                for (t in 0..1) if (r.bagPenalty[t]) add(if (t == 0) "Us: 10 bags, −100" else "Them: 10 bags, −100")
            }.joinToString(" · ")
            Text(
                "Bags: us ${game.bags[0]} · them ${game.bags[1]}" + if (bagNote.isNotEmpty()) "\n$bagNote" else "",
                color = Color.White.copy(alpha = 0.75f),
                fontSize = tableSp(13.dp),
                textAlign = TextAlign.Center,
            )
            Text("The first team to ${game.target} points wins", color = Color.White, fontSize = tableSp(14.dp), textAlign = TextAlign.Center)
            if (game.phase == SpadesPhase.HandOver) {
                GreenButton("CONTINUE", onNext, Modifier.padding(top = 2.dp).widthIn(min = 180.dp).testTag("spades_next"))
            }
        }
    }
}

@Composable
private fun MiniAvatar(team: Int) {
    Box(
        Modifier
            .size(22.dp)
            .clip(CircleShape)
            .background(Brush.verticalGradient(if (team == 0) UsColors else ThemColors))
            .border(1.dp, Color.White.copy(alpha = 0.8f), CircleShape),
        contentAlignment = Alignment.Center,
    ) {
        Icon(Icons.Filled.Person, contentDescription = null, tint = Color.White, modifier = Modifier.size(15.dp))
    }
}

/**
 * Your 13 cards fanned in an arc. Each deal flies them in one by one; on your turn the cards you can
 * play rise and the rest are greyed, and the fan closes up as cards are played.
 */
@Composable
private fun Hand(game: SpadesState, deal: Int, cardW: Dp, reduced: Boolean, onPlay: (Card) -> Unit, modifier: Modifier) {
    val hand = game.hands[SpadesRules.YOU]
    val dealing = remember(deal) { Animatable(if (reduced) 1f else 0f) }
    LaunchedEffect(deal) { dealing.animateTo(1f, tween(900, easing = LinearEasing)) }
    if (hand.isEmpty()) return
    val legal = SpadesRules.legalCards(game, SpadesRules.YOU).toSet()
    val myTurn = legal.isNotEmpty()
    BoxWithConstraints(modifier) {
        val n = hand.size
        val cardH = cardW * HAND_CARD_RATIO
        // The fan tilts only slightly, so each card shows a wide strip and the edge cards stay on screen.
        val margin = cardH * 0.11f + 6.dp
        val step = if (n > 1) minOf(cardW * 0.62f, (maxWidth - margin * 2 - cardW) / (n - 1)) else 0.dp
        val start = (maxWidth - (cardW + step * (n - 1))) / 2
        val lift = cardH * 0.14f
        val center = (maxWidth - cardW) / 2
        hand.forEachIndexed { i, card ->
            key(card) {
                val t = if (n > 1) (i - (n - 1) / 2f) / ((n - 1) / 2f) else 0f
                val playable = card in legal
                val x by animateDpAsState(start + step * i, tween(250), label = "x")
                val raise by animateDpAsState(if (playable) lift else 0.dp, tween(180), label = "lift")
                // This card's share of the deal: they arrive one after another.
                val d = ((dealing.value - i * 0.045f) / 0.35f).coerceIn(0f, 1f)
                Box(
                    Modifier
                        .offset(
                            x = lerp(center, x, d),
                            y = lerp(-cardH * 2.2f, lift + cardH * 0.06f * t * t - raise, d),
                        )
                        .size(cardW, cardH)
                        .graphicsLayer {
                            rotationZ = 6f * t * d
                            transformOrigin = TransformOrigin(0.5f, 1f)
                            alpha = d
                        }
                        .testTag("hand_${card.suit.name}_${card.rank}")
                        .semantics {
                            contentDescription = card.spokenName + when {
                                playable -> ", playable"
                                myTurn -> ", can't be played now"
                                else -> ""
                            }
                        }
                        .clickable(enabled = playable, role = Role.Button) { onPlay(card) },
                ) {
                    CardFace(card, Modifier.fillMaxSize(), dimmed = myTurn && !playable)
                }
            }
        }
    }
}

private val CardPaper = Color(0xFFFCFBF7)
private val CardEdge = Color(0xFFCBD0D8)
private val CardBlack = Color(0xFF1A1F2B)
private val CardRed = Color(0xFFC81E2B)

/**
 * A playing card in the classic layout: the rank with a small suit under it in the top-left corner
 * (the part a fanned card shows), the same index upside down in the bottom-right, and a large pip in
 * the middle. Suits are drawn as shapes rather than text, so they look the same on every phone.
 */
@Composable
private fun CardFace(card: Card, modifier: Modifier, highlight: Boolean = false, dimmed: Boolean = false) {
    val measurer = rememberTextMeasurer()
    val ink = if (card.suit.red) CardRed else CardBlack
    val shape = RoundedCornerShape(9)
    Canvas(modifier.shadow(if (dimmed) 1.dp else 3.dp, shape, clip = false)) {
        val w = size.width
        val h = size.height
        val r = CornerRadius(minOf(w, h) * 0.09f)
        drawRoundRect(CardPaper, cornerRadius = r)
        drawRoundRect(CardEdge, cornerRadius = r, style = Stroke(1.dp.toPx()))

        val ten = card.rank == 10
        val rankStyle = TextStyle(
            fontFamily = Inter,
            fontWeight = FontWeight.SemiBold,
            fontSize = (w * (if (ten) 0.21f else 0.28f)).toSp(),
            letterSpacing = (if (ten) -0.1f else 0f).em,
            color = ink,
            fontFeatureSettings = "tnum",
        )
        val label = measurer.measure(card.rankLabel, rankStyle)
        val indexCenter = w * 0.17f
        fun drawIndex() {
            val top = h * 0.035f
            drawText(label, topLeft = Offset(indexCenter - label.size.width / 2f, top))
            drawSuit(card.suit, Offset(indexCenter, top + label.size.height * 0.98f + w * 0.075f), w * 0.15f, ink)
        }
        drawIndex()
        rotate(180f) { drawIndex() }

        // The middle: a large pip, a larger one for an ace, and a framed letter for the court cards.
        val c = Offset(w * 0.54f, h * 0.52f)
        if (card.rank in 11..13) {
            val frame = Size(w * 0.5f, h * 0.56f)
            val tl = Offset(c.x - frame.width / 2, c.y - frame.height / 2)
            drawRoundRect(ink.copy(alpha = 0.07f), tl, frame, CornerRadius(w * 0.05f))
            drawRoundRect(ink.copy(alpha = 0.35f), tl, frame, CornerRadius(w * 0.05f), style = Stroke(1.dp.toPx()))
            val court = measurer.measure(card.rankLabel, rankStyle.copy(fontSize = (w * 0.3f).toSp(), fontWeight = FontWeight.Bold))
            drawText(court, topLeft = Offset(c.x - court.size.width / 2f, c.y - frame.height * 0.36f))
            drawSuit(card.suit, Offset(c.x, c.y + frame.height * 0.2f), w * 0.2f, ink)
        } else {
            drawSuit(card.suit, c, w * if (card.rank == 14) 0.5f else 0.36f, ink)
        }

        if (highlight) drawRoundRect(Gold, cornerRadius = r, style = Stroke(2.dp.toPx()))
        if (dimmed) drawRoundRect(Color(0xFF0B1220).copy(alpha = 0.42f), cornerRadius = r)
    }
}

/** Draws a suit symbol of the given height, centred on [c]. */
private fun DrawScope.drawSuit(suit: Suit, c: Offset, size: Float, color: Color) {
    val s = size
    val x = c.x
    val y = c.y
    when (suit) {
        Suit.Diamonds -> {
            val p = Path().apply {
                moveTo(x, y - s / 2)
                quadraticTo(x + s * 0.16f, y - s * 0.16f, x + s * 0.38f, y)
                quadraticTo(x + s * 0.16f, y + s * 0.16f, x, y + s / 2)
                quadraticTo(x - s * 0.16f, y + s * 0.16f, x - s * 0.38f, y)
                quadraticTo(x - s * 0.16f, y - s * 0.16f, x, y - s / 2)
                close()
            }
            drawPath(p, color)
        }
        Suit.Hearts -> drawPath(heart(x, y, s, upsideDown = false), color)
        Suit.Spades -> {
            drawPath(heart(x, y - s * 0.08f, s * 0.84f, upsideDown = true), color)
            drawPath(stem(x, y, s), color)
        }
        Suit.Clubs -> {
            val r = s * 0.2f
            drawCircle(color, r, Offset(x, y - s * 0.24f))
            drawCircle(color, r, Offset(x - s * 0.22f, y + s * 0.04f))
            drawCircle(color, r, Offset(x + s * 0.22f, y + s * 0.04f))
            drawCircle(color, r * 0.6f, Offset(x, y - s * 0.02f))
            drawPath(stem(x, y, s), color)
        }
    }
}

/** A heart filling a box of height [s] centred on (x, y); upside down it is the body of a spade. */
private fun heart(x: Float, y: Float, s: Float, upsideDown: Boolean): Path {
    val k = if (upsideDown) -1f else 1f
    fun py(v: Float) = y + k * v
    return Path().apply {
        moveTo(x, py(s * 0.5f))
        cubicTo(x - s * 0.18f, py(s * 0.32f), x - s * 0.5f, py(s * 0.12f), x - s * 0.5f, py(-s * 0.16f))
        cubicTo(x - s * 0.5f, py(-s * 0.4f), x - s * 0.3f, py(-s * 0.5f), x - s * 0.22f, py(-s * 0.5f))
        cubicTo(x - s * 0.1f, py(-s * 0.5f), x - s * 0.02f, py(-s * 0.42f), x, py(-s * 0.32f))
        cubicTo(x + s * 0.02f, py(-s * 0.42f), x + s * 0.1f, py(-s * 0.5f), x + s * 0.22f, py(-s * 0.5f))
        cubicTo(x + s * 0.3f, py(-s * 0.5f), x + s * 0.5f, py(-s * 0.4f), x + s * 0.5f, py(-s * 0.16f))
        cubicTo(x + s * 0.5f, py(s * 0.12f), x + s * 0.18f, py(s * 0.32f), x, py(s * 0.5f))
        close()
    }
}

/** The flared stem under a spade or club. */
private fun stem(x: Float, y: Float, s: Float) = Path().apply {
    moveTo(x - s * 0.05f, y + s * 0.08f)
    quadraticTo(x - s * 0.06f, y + s * 0.4f, x - s * 0.22f, y + s * 0.5f)
    lineTo(x + s * 0.22f, y + s * 0.5f)
    quadraticTo(x + s * 0.06f, y + s * 0.4f, x + s * 0.05f, y + s * 0.08f)
    close()
}

/** The back of a card: a white edge around a green diamond lattice. */
@Composable
private fun CardBack(modifier: Modifier) {
    Canvas(modifier) {
        val r = CornerRadius(size.minDimension * 0.12f)
        drawRoundRect(Color.White, cornerRadius = r)
        drawRoundRect(Color(0xFF9CA3AF), cornerRadius = r, style = Stroke(1.dp.toPx()))
        val inset = size.minDimension * 0.1f
        drawRoundRect(
            Color(0xFF1F7A54),
            topLeft = Offset(inset, inset),
            size = Size(size.width - inset * 2, size.height - inset * 2),
            cornerRadius = CornerRadius(r.x * 0.6f),
        )
        clipRect(inset, inset, size.width - inset, size.height - inset) {
            val step = size.minDimension * 0.22f
            val line = Color.White.copy(alpha = 0.28f)
            var x = -size.height
            while (x < size.width + size.height) {
                drawLine(line, Offset(x, 0f), Offset(x + size.height, size.height), strokeWidth = 1.dp.toPx())
                drawLine(line, Offset(x, size.height), Offset(x + size.height, 0f), strokeWidth = 1.dp.toPx())
                x += step
            }
        }
    }
}

@Composable
private fun CardBackRow(count: Int, backW: Dp, modifier: Modifier) {
    if (count == 0) return
    val backH = backW * 1.42f
    val step = backW * 0.25f
    Box(modifier.size(backW + step * (count - 1), backH)) {
        repeat(count) { i -> CardBack(Modifier.offset(x = step * i).size(backW, backH)) }
    }
}

@Composable
private fun CardBackColumn(count: Int, backW: Dp, modifier: Modifier) {
    if (count == 0) return
    val backH = backW * 1.42f
    val step = backW * 0.25f
    Box(modifier.size(backH, backW + step * (count - 1))) {
        repeat(count) { i -> CardBack(Modifier.offset(y = step * i).size(backH, backW)) }
    }
}

