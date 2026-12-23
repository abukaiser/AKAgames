package com.akagames.app.games.hazari

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.List
import androidx.compose.material.icons.filled.Menu
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.lerp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.zIndex
import com.akagames.app.games.spades.CARD_RATIO
import com.akagames.app.games.spades.Gold
import com.akagames.app.games.spades.PanelEdge
import com.akagames.app.games.spades.Portrait
import com.akagames.app.games.spades.RoundIconButton
import com.akagames.app.games.spades.StatusPill
import com.akagames.app.games.spades.tablePanel
import com.akagames.app.games.spades.tableSp
import com.akagames.app.ui.GameSettingsDialog
import com.akagames.app.ui.SettingLinkRow
import kotlinx.coroutines.delay

private data class Spot(val x: Dp, val y: Dp)

/** Seat 0 is you at the bottom; 1 right, 2 top, 3 left (counter-clockwise). */
private class PlayMetrics(val w: Dp, val h: Dp) {
    val topBar = 56.dp
    val face = (w * 0.13f).coerceIn(38.dp, 60.dp)
    val seatW = face + 34.dp
    val seatH = face + 58.dp
    val history = 26.dp
    val groupBoxW = (w - 16.dp - 18.dp) / 4
    // Your own groups along the bottom: as big as a quarter of the width allows, rank corners still showing.
    val smallW = minOf(groupBoxW * 0.5f, 58.dp)
    // The cards, the label under them, and the padding around both.
    val strip = smallW * CARD_RATIO + 42.dp
    val playBar = 60.dp
    val bottomTop = h - strip - playBar
    // The table between the top player and the status line above your PLAY bar.
    // (The top player's badge runs a little taller than seatH, with its card count.)
    val regionTop = topBar + history + seatH + 24.dp
    val regionBottom = bottomTop - 40.dp
    val regionH = (regionBottom - regionTop).coerceAtLeast(150.dp)
    val chip = 24.dp
    // The groups on the table: three rows (top, middle, bottom), each a card high plus its label,
    // and three groups side by side in the middle row, a group being two card widths wide.
    // On short screens the rows may touch rather than the cards getting tiny.
    val playW = minOf(w * 0.19f, maxOf((regionH - chip * 3 - 16.dp) / 3 / CARD_RATIO, 50.dp), 88.dp)
    private val playH = playW * CARD_RATIO
    private val topY = regionTop + playH / 2
    private val bottomY = regionTop + regionH - chip - playH / 2
    val cy = (topY + bottomY) / 2

    val seats = listOf(
        Spot(w / 2, h - strip / 2),
        Spot(w - 6.dp - seatW / 2, topBar + history + seatH / 2 + 34.dp),
        Spot(w / 2, topBar + history + seatH / 2),
        Spot(6.dp + seatW / 2, topBar + history + seatH / 2 + 34.dp),
    )
    val slots = listOf(
        Spot(w / 2, bottomY),
        Spot(w / 2 + w * 0.26f, cy),
        Spot(w / 2, topY),
        Spot(w / 2 - w * 0.26f, cy),
    )
}

/**
 * The table while the four rounds are played: the other three players around the edge, the groups
 * played this round in front of their players, the round history along the top, and your own
 * groups along the bottom with PLAY.
 */
@Composable
internal fun PlayView(
    ui: HazariUiState,
    settings: HazariSettings,
    actions: HazariActions,
    text: HazariText,
    onMenu: () -> Unit,
    onScoreboard: () -> Unit,
    onReview: () -> Unit,
) {
    val game = ui.game ?: return
    val timing = settings.speed.timing()
    val animate = settings.speed.animated && !com.akagames.app.theme.LocalReducedMotion.current
    val description = buildString {
        append("${text.roundOf(game.round)}. ")
        for (seat in 0..3) append("${ui.name(seat)}: ${game.scores[seat]}. ")
        game.table.forEach { p -> append("${ui.name(p.seat)} ${comboLabel(p.strength(game.rules).combo)} ${p.cards.joinToString { it.spokenName }}. ") }
    }
    BoxWithConstraints(Modifier.fillMaxSize().testTag("hazari_table").semantics { contentDescription = description }) {
        val m = PlayMetrics(maxWidth, maxHeight)
        val leader = game.scores.indices.maxBy { game.scores[it] }.takeIf { game.scores.max() > 0 }

        // Top bar: menu, round and deal, scoreboard.
        Row(Modifier.fillMaxWidth().height(m.topBar).padding(horizontal = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            RoundIconButton(Icons.Filled.Menu, text.menu, onMenu)
            Box(Modifier.weight(1f), contentAlignment = Alignment.Center) {
                StatusPill("${text.roundOf(game.round.coerceAtMost(3))} · ${text.deal(game.dealNumber)}", Modifier)
            }
            RoundIconButton(Icons.AutoMirrored.Filled.List, text.scoreboard, onScoreboard)
        }
        RoundHistory(game, ui, text, onReview, Modifier.offset(y = m.topBar).fillMaxWidth().height(m.history).padding(horizontal = 12.dp))

        // The others.
        for (seat in 1..3) {
            val spot = m.seats[seat]
            val active = game.phase == HazariPhase.Playing && game.roundWinner == null && game.turn == seat
            SeatBadge(
                seat = ui.seats[seat],
                score = game.scores[seat],
                cardsLeft = game.cardsLeft(seat),
                dealer = game.dealer == seat,
                active = active,
                status = if (ui.withFriends && !ui.seats[seat].connected) text.disconnected else null,
                face = m.face,
                text = text,
                showConnection = ui.withFriends && !ui.seats[seat].computer,
                leading = leader == seat,
                modifier = Modifier.offset(spot.x - m.seatW / 2, spot.y - m.seatH / 2).zIndex(1f),
            )
        }

        // The groups on the table this round.
        val roundKey = "${game.dealNumber}-${game.round}-${game.history.size}"
        val winner = game.roundWinner
        val winningPlay = if (winner != null) game.table.firstOrNull { it.seat == winner } else null
        // Each group flies in and turns over; the round's result waits until the last one is face up.
        val flyMillis = (380 * settings.speed.factor).toInt()
        val flipMillis = (420 * settings.speed.factor).toInt()
        val revealMillis = (flyMillis + flipMillis).toLong()
        val gatherAt = maxOf(timing.collectMillis * 55 / 100, revealMillis + 250)
        val gatherMillis = (timing.collectMillis - gatherAt - 50).coerceAtLeast(150).toInt()
        var gathering by remember(roundKey) { mutableStateOf(false) }
        var revealed by remember(roundKey, winner) { mutableStateOf(!animate) }
        LaunchedEffect(roundKey, winner) {
            if (winner != null && animate) {
                delay(revealMillis)
                revealed = true
                delay(gatherAt - revealMillis)
                gathering = true
            }
        }
        val shownWinner = winner?.takeIf { revealed }
        for (play in game.table) {
            key(roundKey, play.seat) {
                PlayedGroup(
                    play = play,
                    rules = game.rules,
                    from = m.seats[play.seat],
                    slot = m.slots[play.seat],
                    to = m.seats[winner ?: play.seat],
                    width = m.playW,
                    settings = settings,
                    animate = animate,
                    winning = shownWinner != null && winningPlay == play,
                    losing = shownWinner != null && winningPlay != play,
                    gathering = gathering,
                    gatherMillis = gatherMillis,
                    flyMillis = flyMillis,
                    flipMillis = flipMillis,
                )
            }
        }

        // What's happening.
        val status = when {
            shownWinner != null -> {
                val pts = HazariDeck.points(game.table.flatMap { it.cards })
                if (shownWinner == 0) text.youWinRound(game.round, pts) else text.winsRound(ui.name(shownWinner), game.round, pts)
            }
            winner != null -> null
            game.phase != HazariPhase.Playing -> null
            game.turn == 0 -> text.yourTurn
            game.turn > 0 -> text.isPlaying(ui.name(game.turn))
            else -> null
        }
        if (status != null) {
            Box(
                Modifier.fillMaxWidth().offset(y = m.bottomTop - 34.dp).zIndex(4f).semantics { liveRegion = LiveRegionMode.Polite },
                contentAlignment = Alignment.Center,
            ) { StatusPill(status, Modifier.testTag("hazari_status")) }
        }

        // You: your badge, PLAY, and your groups.
        val myTurn = HazariRules.canPlay(game, 0)
        Row(
            Modifier.offset(y = m.bottomTop).fillMaxWidth().height(m.playBar).padding(horizontal = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Portrait(ui.seats[0].player, 40.dp, if (myTurn) Gold else Color.White.copy(alpha = 0.6f), if (myTurn) 3.dp else 2.dp)
            Spacer(Modifier.width(6.dp))
            Column(Modifier.weight(1f)) {
                Text(
                    ui.seats[0].player.name + if (game.dealer == 0) " · ${text.dealer}" else "",
                    color = Color.White,
                    fontWeight = FontWeight.Bold,
                    fontSize = tableSp(13.dp),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    "${text.score}: ${text.n(game.scores[0])}" + if (leader == 0) "  ♛" else "",
                    color = Gold,
                    fontWeight = FontWeight.Bold,
                    fontSize = tableSp(13.dp),
                )
            }
            BigButton(text.playButton, myTurn, actions::play, Modifier.widthIn(min = 120.dp).testTag("hazari_play"))
        }
        MyGroups(game, settings, m, text, myTurn, actions::play, Modifier.offset(y = m.bottomTop + m.playBar).fillMaxWidth().height(m.strip))
    }
}

/** One player's group on the table: flies in from the player, turns over, glows if it wins, then goes to the winner. */
@Composable
private fun PlayedGroup(
    play: HazariPlay,
    rules: HazariRuleSet,
    from: Spot,
    slot: Spot,
    to: Spot,
    width: Dp,
    settings: HazariSettings,
    animate: Boolean,
    winning: Boolean,
    losing: Boolean,
    gathering: Boolean,
    gatherMillis: Int,
    flyMillis: Int,
    flipMillis: Int,
) {
    val arrive = remember { Animatable(if (animate) 0f else 1f) }
    var faceUp by remember { mutableStateOf(!animate) }
    LaunchedEffect(Unit) {
        if (animate) {
            arrive.animateTo(1f, tween(flyMillis, easing = FastOutSlowInEasing))
            faceUp = true
        }
    }
    val gather = remember { Animatable(0f) }
    LaunchedEffect(gathering) { if (gathering) gather.animateTo(1f, tween(gatherMillis, easing = FastOutSlowInEasing)) }

    val n = play.cards.size
    val step = width * 0.5f
    val groupW = width + step * (n - 1)
    val cardH = width * CARD_RATIO
    val center = Spot(lerp(from.x, slot.x, arrive.value), lerp(from.y, slot.y, arrive.value))
    val g = gather.value
    val pos = Spot(lerp(center.x, to.x, g), lerp(center.y, to.y, g))
    Box(
        Modifier
            .offset(pos.x - groupW / 2, pos.y - cardH / 2)
            .zIndex(if (winning) 3f else 2f)
            .graphicsLayer {
                val s = 1f - 0.6f * g
                scaleX = s
                scaleY = s
                alpha = 1f - g * 0.85f
            }
            .semantics(mergeDescendants = true) {
                contentDescription = comboLabel(play.strength(rules).combo) + ": " + play.cards.joinToString { it.spokenName }
            },
    ) {
        play.cards.forEachIndexed { i, card ->
            FlipCard(
                card = card,
                faceUp = faceUp,
                width = width,
                style = settings.cardStyle,
                back = settings.cardBack,
                animate = animate,
                flipMillis = flipMillis,
                highlight = winning && faceUp,
                modifier = Modifier.offset(x = step * i).graphicsLayer { alpha = if (losing && g == 0f) 0.8f else 1f },
            )
        }
        if (faceUp) {
            ComboChip(
                play.strength(rules),
                Modifier.offset(y = cardH + 2.dp).align(Alignment.TopCenter).let { if (winning) it.border(1.dp, Gold, RoundedCornerShape(50)) else it },
                size = 10.dp,
            )
        }
    }
}

/**
 * R1–R4 along the top: who took each round of this deal, and for how many points. Tapping it opens
 * every group played so far, so anyone can check how a round was won.
 */
@Composable
private fun RoundHistory(game: HazariState, ui: HazariUiState, text: HazariText, onReview: () -> Unit, modifier: Modifier) {
    Row(
        modifier
            .clip(RoundedCornerShape(50))
            .clickable(role = Role.Button, onClickLabel = text.playedRounds, onClick = onReview)
            .semantics(mergeDescendants = true) { contentDescription = "${text.history}. ${text.playedRounds}" }
            .testTag("hazari_round_history"),
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        for (r in 0..3) {
            val record = game.history.getOrNull(r)
            val current = record == null && game.phase == HazariPhase.Playing && game.round == r
            Box(
                Modifier
                    .weight(1f)
                    .height(22.dp)
                    .clip(RoundedCornerShape(50))
                    .background(if (record != null) Gold.copy(alpha = 0.18f) else Color.Black.copy(alpha = 0.3f))
                    .border(1.dp, if (current) Gold else Color.White.copy(alpha = 0.15f), RoundedCornerShape(50)),
                contentAlignment = Alignment.Center,
            ) {
                val label = if (record != null) "${ui.name(record.winner).take(7)} +${text.n(record.points)}" else "${text.round.take(1)}${text.n(r + 1)}"
                Text(label, color = if (record != null) Gold else Color.White.copy(alpha = 0.6f), fontSize = tableSp(10.dp), maxLines = 1, overflow = TextOverflow.Ellipsis, fontWeight = FontWeight.SemiBold)
            }
        }
        Box(
            Modifier
                .size(22.dp)
                .clip(RoundedCornerShape(50))
                .background(Color.Black.copy(alpha = 0.3f))
                .border(1.dp, Gold.copy(alpha = 0.6f), RoundedCornerShape(50)),
            contentAlignment = Alignment.Center,
        ) { Icon(Icons.Filled.Visibility, contentDescription = null, tint = Gold, modifier = Modifier.size(14.dp)) }
    }
}

/**
 * Every group played in the match, one deal at a time and round by round: who played what, as which
 * combination, who took the round and for how many points. It opens on the deal being played (or
 * the last finished one until its first group is down); the row at the top picks any other deal.
 */
@Composable
internal fun PlayedRoundsDialog(game: HazariState, ui: HazariUiState, settings: HazariSettings, text: HazariText, onDismiss: () -> Unit) {
    val inPlay = game.table.takeIf { it.isNotEmpty() && game.history.size == game.round }
    val earlier = game.deals.filter { it.deal != game.dealNumber }
    var picked by remember { mutableStateOf<Int?>(null) }
    val shown = picked ?: if (game.history.isEmpty() && inPlay == null && earlier.isNotEmpty()) earlier.last().deal else game.dealNumber
    val past = earlier.firstOrNull { it.deal == shown }
    GameSettingsDialog(onDismiss = onDismiss, title = text.playedRounds) {
        Column(Modifier.padding(horizontal = 12.dp, vertical = 8.dp).testTag("hazari_played_rounds")) {
            if (earlier.isEmpty()) {
                Text(text.deal(game.dealNumber), color = Color.White.copy(alpha = 0.7f), fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
            } else {
                // Starts scrolled to the newest deals.
                Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState(Int.MAX_VALUE)).selectableGroup(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    for (d in earlier) DealTab(text.deal(d.deal), d.deal == shown, "hazari_deal_${d.deal}") { picked = d.deal }
                    DealTab(text.thisDeal, past == null, "hazari_deal_now") { picked = game.dealNumber }
                }
            }
            (past ?: game.deals.firstOrNull { it.deal == shown })?.let { d ->
                Text(
                    (0..3).joinToString(" · ") { "${ui.name(it)} +${text.n(d.points[it])}" },
                    color = Color.White.copy(alpha = 0.85f),
                    fontSize = 13.sp,
                    modifier = Modifier.padding(top = 8.dp).testTag("hazari_deal_points"),
                )
            }
            val rounds = past?.rounds ?: game.history
            if (past != null && rounds.isEmpty()) {
                Text(text.cardsNotKept, color = Color.White.copy(alpha = 0.7f), fontSize = 13.sp, modifier = Modifier.padding(vertical = 8.dp))
                past.roundWinners.forEachIndexed { r, w ->
                    Text("${text.round} ${text.n(r + 1)}: ${roundResult(w, past.roundPoints[r], ui, text)}", color = Color.White, fontSize = 14.sp, modifier = Modifier.padding(vertical = 2.dp))
                }
            }
            if (past == null && rounds.isEmpty() && inPlay == null) {
                Text(text.noRoundsYet, color = Color.White, fontSize = 14.sp, modifier = Modifier.padding(vertical = 10.dp))
            }
            for (record in rounds) {
                PlayedRound(
                    title = "${text.round} ${text.n(record.round + 1)}",
                    result = roundResult(record.winner, record.points, ui, text),
                    plays = record.plays,
                    winner = record.winner,
                    rules = game.rules,
                    ui = ui,
                    settings = settings,
                    text = text,
                )
            }
            if (past == null && inPlay != null) {
                PlayedRound(
                    title = "${text.round} ${text.n(game.round + 1)}",
                    result = game.roundWinner?.let { w -> if (w == 0) text.youTookIt else text.tookIt(ui.name(w)) } ?: text.inPlay,
                    plays = inPlay,
                    winner = game.roundWinner,
                    rules = game.rules,
                    ui = ui,
                    settings = settings,
                    text = text,
                )
            }
        }
    }
}

private fun roundResult(winner: Int, points: Int, ui: HazariUiState, text: HazariText) =
    "${if (winner == 0) text.youTookIt else text.tookIt(ui.name(winner))} +${text.n(points)}"

@Composable
private fun DealTab(label: String, selected: Boolean, tag: String, onClick: () -> Unit) {
    Box(
        Modifier
            .heightIn(min = 44.dp)
            .clip(RoundedCornerShape(10.dp))
            .background(if (selected) Gold.copy(alpha = 0.18f) else Color.Black.copy(alpha = 0.3f))
            .border(1.dp, if (selected) Gold else Color.White.copy(alpha = 0.15f), RoundedCornerShape(10.dp))
            .selectable(selected = selected, role = Role.Tab, onClick = onClick)
            .testTag(tag)
            .padding(horizontal = 14.dp),
        contentAlignment = Alignment.Center,
    ) { Text(label, color = if (selected) Gold else Color.White, fontSize = 13.sp, fontWeight = FontWeight.SemiBold, maxLines = 1) }
}

/** A link to [PlayedRoundsDialog] from the results. */
@Composable
private fun ReviewButton(text: HazariText, onReview: () -> Unit) {
    ToolButton(text.viewRounds, Icons.Filled.Visibility, true, onReview, Modifier.fillMaxWidth(), tag = "hazari_review")
    Spacer(Modifier.height(8.dp))
}

@Composable
private fun PlayedRound(
    title: String,
    result: String,
    plays: List<HazariPlay>,
    winner: Int?,
    rules: HazariRuleSet,
    ui: HazariUiState,
    settings: HazariSettings,
    text: HazariText,
) {
    Spacer(Modifier.height(10.dp))
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Text(title, color = Color.White, fontSize = 15.sp, fontWeight = FontWeight.Bold, modifier = Modifier.semantics { heading() })
        Spacer(Modifier.width(8.dp))
        Text(result, color = Gold, fontSize = 13.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
    }
    for ((i, play) in plays.withIndex()) {
        val won = play.seat == winner
        val combo = play.strength(rules).combo
        val spoken = buildString {
            append(ui.name(play.seat))
            if (i == 0) append(", ${text.led}")
            append(": ${comboLabel(combo)}, ${play.cards.joinToString { it.spokenName }}")
            if (won) append(". ${text.winner}")
        }
        Row(
            Modifier
                .fillMaxWidth()
                .padding(top = 4.dp)
                .clip(RoundedCornerShape(8.dp))
                .background(if (won) Gold.copy(alpha = 0.16f) else Color.Black.copy(alpha = 0.18f))
                .border(1.dp, if (won) Gold else Color.Transparent, RoundedCornerShape(8.dp))
                .padding(horizontal = 8.dp, vertical = 5.dp)
                .semantics(mergeDescendants = true) { contentDescription = spoken },
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(Modifier.weight(1f)) {
                Text(
                    (if (won) "♛ " else "") + ui.name(play.seat),
                    color = if (won) Gold else Color.White,
                    fontSize = 13.sp,
                    fontWeight = if (won) FontWeight.Bold else FontWeight.Normal,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    comboLabel(combo) + if (i == 0) " · ${text.led}" else "",
                    color = comboColor(combo),
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                )
            }
            val cardW = 34.dp
            Box(Modifier.width(cardW + cardW * 0.62f * (play.cards.size - 1)).height(cardW * CARD_RATIO)) {
                play.cards.forEachIndexed { j, card -> HzCard(card, cardW, settings.cardStyle, Modifier.offset(x = cardW * 0.62f * j)) }
            }
        }
    }
}

/** Your four locked groups: played ones fade, the one to play now is lit and can be tapped. */
@Composable
private fun MyGroups(game: HazariState, settings: HazariSettings, m: PlayMetrics, text: HazariText, myTurn: Boolean, onPlay: () -> Unit, modifier: Modifier) {
    val arrangement = game.arrangements[0] ?: return
    Row(modifier.padding(horizontal = 8.dp, vertical = 4.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        arrangement.groups.forEachIndexed { i, group ->
            val played = group.all { it !in game.hands[0] }
            val now = !played && i == game.round && game.phase == HazariPhase.Playing
            val n = group.size
            val step = (m.groupBoxW - 8.dp - m.smallW) / (n - 1).coerceAtLeast(1)
            Column(
                Modifier
                    .weight(1f)
                    .fillMaxSize()
                    .tablePanel(RoundedCornerShape(8.dp), if (now) 2.dp else 1.dp, if (now) Gold else PanelEdge)
                    .clip(RoundedCornerShape(8.dp))
                    .clickable(enabled = now && myTurn, role = Role.Button, onClick = onPlay)
                    .graphicsLayer { alpha = if (played) 0.35f else 1f }
                    .padding(4.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Box(Modifier.fillMaxWidth().height(m.smallW * CARD_RATIO)) {
                    group.forEachIndexed { j, card -> HzCard(card, m.smallW, settings.cardStyle, Modifier.offset(x = minOf(step, m.smallW * 0.6f) * j)) }
                }
                Text(
                    if (played) "✓" else comboLabel(HazariEvaluator.strength(group, game.rules).combo),
                    color = if (now) Gold else Color.White.copy(alpha = 0.7f),
                    fontSize = tableSp(10.dp),
                    lineHeight = tableSp(12.dp),
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                    modifier = Modifier.padding(top = 2.dp),
                )
            }
        }
    }
}

// ---------------------------------------------------------------------------------------------
// Results
// ---------------------------------------------------------------------------------------------

/** After a deal: points by round, the deal's total (always 360), running totals and progress to the target. */
@Composable
internal fun DealSummary(ui: HazariUiState, text: HazariText, onNext: (() -> Unit)?, onReview: () -> Unit, modifier: Modifier = Modifier) {
    val game = ui.game ?: return
    val deal = game.lastDeal ?: return
    val leader = game.scores.indices.maxBy { game.scores[it] }
    HzPanel(text.dealResults(deal.deal), modifier.testTag("hazari_deal_summary")) {
        val weights = listOf(2.2f, 0.7f, 0.7f, 0.7f, 0.7f, 1f, 1.1f)
        ScoreRow(listOf(text.player, "R1", "R2", "R3", "R4", text.dealPoints, text.total), weights, bold = true, color = Color.White.copy(alpha = 0.7f))
        for (seat in 0..3) {
            ScoreRow(
                listOf(ui.name(seat)) + (0..3).map { r -> deal.pointsIn(seat, r).let { if (it == 0) "–" else text.n(it) } } +
                    listOf(text.n(deal.points[seat]), text.n(game.scores[seat])),
                weights,
                bold = seat == leader,
                highlight = seat == leader,
            )
            ProgressBar(game.scores[seat].toFloat() / game.target, if (seat == leader) Gold else Color(0xFF60A5FA), Modifier.fillMaxWidth().height(4.dp).padding(horizontal = 4.dp))
        }
        Spacer(Modifier.height(6.dp))
        Text(
            "✓ ${text.all360} (${text.n(deal.points.sum())}) · ${text.target(game.target)}",
            color = Color(0xFF9AE6B4),
            fontSize = tableSp(12.dp),
        )
        Spacer(Modifier.height(10.dp))
        ReviewButton(text, onReview)
        if (onNext != null) BigButton(text.nextDeal, true, onNext, Modifier.fillMaxWidth().testTag("hazari_next_deal"))
        else Text(text.waitingHost, color = Color.White.copy(alpha = 0.75f), fontSize = tableSp(13.dp))
    }
}

/** The end of the match: the winner, final scores, and how the match went. */
@Composable
internal fun MatchResult(
    ui: HazariUiState,
    text: HazariText,
    animate: Boolean,
    onPlayAgain: (() -> Unit)?,
    onBack: () -> Unit,
    onReview: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val game = ui.game ?: return
    val winners = game.winners
    val youWon = 0 in winners
    Box(modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.55f)).testTag("hazari_result")) {
        Column(
            Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center,
        ) {
            HzPanel(null) {
                Row(horizontalArrangement = Arrangement.spacedBy((-14).dp)) {
                    for (w in winners) Portrait(ui.seats[w].player, 84.dp, Gold, 3.dp)
                }
                Spacer(Modifier.height(10.dp))
                val title = when {
                    winners.size > 1 -> text.sharedVictory
                    youWon -> text.youWinMatch
                    else -> text.winsMatch(ui.name(winners.first()))
                }
                Text(
                    title,
                    color = if (youWon) Gold else Color.White,
                    fontWeight = FontWeight.ExtraBold,
                    fontSize = tableSp(24.dp),
                    textAlign = TextAlign.Center,
                    modifier = Modifier.semantics { heading(); liveRegion = LiveRegionMode.Assertive },
                )
                if (winners.size > 1) {
                    Text(text.sharedBy(winners.joinToString(" & ") { ui.name(it) }), color = Color.White.copy(alpha = 0.8f), fontSize = tableSp(13.dp), textAlign = TextAlign.Center)
                }
                Spacer(Modifier.height(12.dp))
                Text(text.finalScores, color = Color.White.copy(alpha = 0.7f), fontSize = tableSp(12.dp), fontWeight = FontWeight.SemiBold)
                val order = game.scores.indices.sortedByDescending { game.scores[it] }
                for (seat in order) {
                    Row(Modifier.fillMaxWidth().padding(vertical = 3.dp), verticalAlignment = Alignment.CenterVertically) {
                        Portrait(ui.seats[seat].player, 28.dp, ringWidth = 1.dp)
                        Spacer(Modifier.width(8.dp))
                        Column(Modifier.weight(1f)) {
                            Text(ui.name(seat), color = Color.White, fontWeight = if (seat in winners) FontWeight.Bold else FontWeight.Normal, fontSize = tableSp(14.dp), maxLines = 1)
                            ProgressBar(game.scores[seat].toFloat() / game.target, if (seat in winners) Gold else Color(0xFF60A5FA), Modifier.fillMaxWidth().height(5.dp))
                        }
                        Spacer(Modifier.width(8.dp))
                        Text(text.n(game.scores[seat]), color = if (seat in winners) Gold else Color.White, fontWeight = FontWeight.Bold, fontSize = tableSp(15.dp))
                    }
                }
                Spacer(Modifier.height(10.dp))
                StatLine(text.dealsPlayed, text.n(game.deals.size))
                StatLine(text.pointsCollected, text.n(game.deals.sumOf { it.points.sum() }))
                StatLine(text.matchTime, text.duration(game.elapsedMs))
                ui.wins?.takeIf { youWon }?.let { StatLine(text.matchesWon, text.n(it)) }
                Spacer(Modifier.height(14.dp))
                ReviewButton(text, onReview)
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    if (onPlayAgain != null) BigButton(text.playAgain, true, onPlayAgain, Modifier.weight(1f).testTag("hazari_play_again"))
                    Box(
                        Modifier
                            .weight(1f)
                            .heightIn(min = 52.dp)
                            .tablePanel(RoundedCornerShape(12.dp), 1.dp, Gold.copy(alpha = 0.6f))
                            .clip(RoundedCornerShape(12.dp))
                            .clickable(role = Role.Button, onClick = onBack)
                            .testTag("hazari_back_to_games"),
                        contentAlignment = Alignment.Center,
                    ) { Text(text.backToGames, color = Color.White, fontWeight = FontWeight.Bold, fontSize = tableSp(15.dp), textAlign = TextAlign.Center) }
                }
            }
        }
        Confetti(animate && youWon, Modifier.fillMaxSize())
    }
}

@Composable
private fun StatLine(label: String, value: String) {
    Row(Modifier.fillMaxWidth().padding(vertical = 2.dp)) {
        Text(label, color = Color.White.copy(alpha = 0.75f), fontSize = tableSp(13.dp), modifier = Modifier.weight(1f))
        Text(value, color = Color.White, fontWeight = FontWeight.Bold, fontSize = tableSp(13.dp))
    }
}

/** The full scoreboard: totals with progress, this deal round by round, and every finished deal. */
@Composable
internal fun ScoreboardDialog(ui: HazariUiState, text: HazariText, onDismiss: () -> Unit) {
    val game = ui.game ?: return
    GameSettingsDialog(onDismiss = onDismiss, title = text.scoreboard) {
        val leader = game.scores.indices.maxBy { game.scores[it] }
        Column(Modifier.padding(horizontal = 16.dp, vertical = 8.dp).testTag("hazari_scoreboard")) {
            Text(text.target(game.target), color = Gold, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
            Spacer(Modifier.height(6.dp))
            for (seat in game.scores.indices.sortedByDescending { game.scores[it] }) {
                Row(Modifier.fillMaxWidth().padding(vertical = 3.dp), verticalAlignment = Alignment.CenterVertically) {
                    Portrait(ui.seats[seat].player, 26.dp, ringWidth = 1.dp)
                    Spacer(Modifier.width(8.dp))
                    Column(Modifier.weight(1f)) {
                        Text(ui.name(seat) + if (seat == leader && game.scores[seat] > 0) "  ♛ ${text.leading}" else "", color = Color.White, fontSize = 14.sp, maxLines = 1)
                        ProgressBar(game.scores[seat].toFloat() / game.target, if (seat == leader) Gold else Color(0xFF60A5FA), Modifier.fillMaxWidth().height(5.dp))
                    }
                    Spacer(Modifier.width(8.dp))
                    Text("${text.n(game.scores[seat])}/${text.n(game.target)}", color = Color.White, fontWeight = FontWeight.Bold, fontSize = 13.sp)
                }
            }
            if (game.history.isNotEmpty()) {
                Spacer(Modifier.height(10.dp))
                Text(text.history, color = Color.White.copy(alpha = 0.6f), fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                for (r in game.history) {
                    val win = r.plays.first { it.seat == r.winner }
                    Text(
                        "${text.round} ${text.n(r.round + 1)}: ${ui.name(r.winner)} · ${comboLabel(win.strength(game.rules).combo)} · +${text.n(r.points)}",
                        color = Color.White,
                        fontSize = 13.sp,
                        modifier = Modifier.padding(vertical = 2.dp),
                    )
                }
            }
            if (game.deals.isNotEmpty()) {
                Spacer(Modifier.height(10.dp))
                val weights = listOf(1.4f, 1f, 1f, 1f, 1f)
                ScoreRow(listOf(text.dealPoints) + (0..3).map { ui.name(it).take(6) }, weights, bold = true, color = Color.White.copy(alpha = 0.7f))
                for (d in game.deals) ScoreRow(listOf(text.n(d.deal)) + d.points.map { text.n(it) }, weights, bold = false)
                ScoreRow(listOf(text.total) + game.scores.map { text.n(it) }, weights, bold = true, color = Gold)
            }
        }
    }
}

/** The in-game menu. */
@Composable
internal fun HazariMenuDialog(
    text: HazariText,
    onResume: () -> Unit,
    onScoreboard: () -> Unit,
    onRounds: () -> Unit,
    onSettings: () -> Unit,
    onHowTo: () -> Unit,
    onRules: () -> Unit,
    onNewGame: (() -> Unit)?,
    onLeave: () -> Unit,
    leaveLabel: String,
) {
    GameSettingsDialog(onDismiss = onResume, title = text.menu) {
        SettingLinkRow(text.resume, onResume)
        SettingLinkRow(text.scoreboard, onScoreboard)
        SettingLinkRow(text.playedRounds, onRounds)
        SettingLinkRow(text.settings, onSettings)
        SettingLinkRow(text.howToPlay, onHowTo)
        SettingLinkRow(text.gameRules, onRules)
        if (onNewGame != null) SettingLinkRow(text.newGame, onNewGame)
        SettingLinkRow(leaveLabel, onLeave)
    }
}

