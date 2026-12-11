package com.akagames.app.games.spades

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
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
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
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
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.akagames.app.GameRegistry
import com.akagames.app.theme.LocalDarkTheme
import com.akagames.app.ui.GameScaffold
import com.akagames.app.ui.ResultKind
import com.akagames.app.ui.RoundResult
import com.akagames.app.ui.gameViewModel

object SpadesGame {
    const val ID = "spades"

    val SEAT_NAMES = listOf("You", "West", "North", "East")

    val rules = listOf(
        "You and North (your partner) play against West and East. The phone plays the other three seats.",
        "Each hand, everyone bids how many of the 13 tricks they expect to win. Bid Nil to try to win none.",
        "Follow the suit that was led if you can. Otherwise play any card; spades are trump and beat every other suit.",
        "Spades can't be led until one has been played on another suit, unless you hold only spades.",
        "Make your team's bid: 10 points per trick bid, plus 1 per extra trick (a bag). Miss it: lose 10 per trick bid.",
        "Every 10 bags costs 100 points. Nil scores 100 if you win no tricks and loses 100 if you win any.",
        "The first team to reach the target wins; a team at −200 loses.",
    )

    @Composable
    fun Screen(onExit: () -> Unit) {
        val vm = gameViewModel { SpadesViewModel(it.records, it.random) }
        val ui by vm.state.collectAsStateWithLifecycle()
        val definition = GameRegistry.find(ID)!!
        val accent = definition.accent.resolve(LocalDarkTheme.current)
        val game = ui.game

        GameScaffold(
            title = definition.title,
            accent = accent,
            howToPlay = rules,
            roundActive = game.phase != SpadesPhase.GameOver && (game.handNumber > 1 || game.bids[SpadesRules.YOU] != null),
            result = result(ui),
            onRestart = { vm.restart() },
            onExit = onExit,
            fullBleed = true,
        ) { _ ->
            // Text on the table follows the system font size up to 1.3×, so a large font can't
            // push the seats, badges and cards into each other; the table's description reads it all.
            val density = LocalDensity.current
            CompositionLocalProvider(
                LocalDensity provides Density(density.density, density.fontScale.coerceAtMost(TABLE_FONT_SCALE)),
            ) { Table(game, vm) }
        }
    }

    private fun result(ui: SpadesUiState): RoundResult? {
        val g = ui.game
        if (g.phase != SpadesPhase.GameOver) return null
        val score = "Final score ${g.scores[0]} to ${g.scores[1]}."
        return if (g.winner == 0) {
            RoundResult(ResultKind.Win, "You and North win!", score + (ui.wins?.let { " Games won: $it." } ?: ""))
        } else {
            RoundResult(ResultKind.Loss, "West and East win", score)
        }
    }

    internal fun hint(g: SpadesState): String? = when {
        g.phase == SpadesPhase.GameOver -> null
        g.phase == SpadesPhase.HandOver -> "Hand ${g.handNumber} is over."
        g.trickComplete -> "${SEAT_NAMES[g.trickWinner!!].let { if (it == "You") "You take" else "$it takes" }} the trick."
        g.phase == SpadesPhase.Bidding && g.turn == SpadesRules.YOU -> "Your bid. Suggested: ${SpadesAi.estimate(g.hands[SpadesRules.YOU]).let { if (it == 0) "Nil" else it }}"
        g.phase == SpadesPhase.Bidding -> "${SEAT_NAMES[g.turn]} is bidding…"
        g.turn == SpadesRules.YOU -> {
            val led = g.trick.firstOrNull()?.second?.suit
            when {
                led != null && g.hands[0].any { it.suit == led } -> "Your turn: follow ${led.label} ${led.symbol}."
                led == null && !g.spadesBroken && g.hands[0].any { it.suit != Suit.Spades } -> "Your lead. Spades aren't broken yet."
                else -> "Your turn: tap a card."
            }
        }
        else -> "${SEAT_NAMES[g.turn]} is playing…"
    }
}

private val FeltCenter = Color(0xFF1C8A55)
private val FeltEdge = Color(0xFF0B4A2E)
private val Gold = Color(0xFFF2C94C)
private val Ink = Color(0xFF111827)
private val UsColors = listOf(Color(0xFF2F6BF0), Color(0xFF1B3A93))
private val ThemColors = listOf(Color(0xFFE23B57), Color(0xFF9A1734))
private val TileColors = listOf(Color(0xFF3CA9AC), Color(0xFF15646A))

private const val TABLE_FONT_SCALE = 1.3f

/** A size taken from the table's own scale; it grows with the system font size, but at most [maxScale]×. */
@Composable
private fun tableSp(size: Dp, maxScale: Float = TABLE_FONT_SCALE): TextUnit {
    val density = LocalDensity.current
    return with(density) { (size * density.fontScale.coerceAtMost(maxScale)).toSp() }
}

private fun bidLabel(bid: Int) = if (bid == 0) "Nil" else bid.toString()

/**
 * The whole card table: the other players' card backs peek in from the edges, each seat has an
 * avatar and a speech bubble with its bid, the scores sit in team-coloured badges, the trick is
 * played in the middle and your hand is fanned along the bottom.
 */
@Composable
private fun Table(game: SpadesState, vm: SpadesViewModel) {
    val description = buildString {
        append("Card table. Us ${game.scores[0]}, them ${game.scores[1]}, playing to ${game.target}. ")
        for (seat in 0..3) {
            append("${SpadesGame.SEAT_NAMES[seat]}: ")
            append(game.bids[seat]?.let { if (it == 0) "bid nil" else "bid $it" } ?: "no bid yet")
            append(", ${game.tricksWon[seat]} tricks. ")
        }
        if (game.trick.isNotEmpty()) {
            append("On the table: ")
            append(game.trick.joinToString { (seat, c) -> "${SpadesGame.SEAT_NAMES[seat]} ${c.spokenName}" })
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
        val w = maxWidth
        val h = maxHeight
        val cardW = minOf((w * 0.19f).coerceIn(52.dp, 92.dp), h * 0.13f)
        val cardH = cardW * 1.42f
        val backW = (w * 0.1f).coerceIn(30.dp, 48.dp)
        val backH = backW * 1.42f
        val avatar = (w * 0.11f).coerceIn(34.dp, 52.dp)
        val seatBlock = avatar + 34.dp
        val handArea = cardH * 1.26f + 6.dp
        val topReserved = backH * 0.45f + seatBlock + 6.dp
        val bottomReserved = handArea + seatBlock + 6.dp
        val bidding = game.phase == SpadesPhase.Bidding && game.turn == SpadesRules.YOU
        val summary = game.lastHand.takeIf { game.phase == SpadesPhase.HandOver || game.phase == SpadesPhase.GameOver }

        // North's cards and seat along the top.
        CardBackRow(game.hands[2].size, backW, Modifier.align(Alignment.TopCenter).offset(y = -backH * 0.55f))
        Row(
            Modifier.align(Alignment.TopCenter).padding(top = backH * 0.45f + 4.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            SeatFigure(game, 2, avatar)
            Bubble(game, 2)
        }
        val badgeW = badgeWidth(w)
        ScoreBadge(game, 1, w, Modifier.align(Alignment.TopEnd).padding(top = 6.dp, end = 6.dp))

        // The middle: West and East at the sides, the trick in the centre.
        Box(Modifier.fillMaxSize().padding(top = topReserved, bottom = bottomReserved)) {
            CardBackColumn(game.hands[1].size, backW, Modifier.align(Alignment.CenterStart).offset(x = -backH * 0.55f))
            CardBackColumn(game.hands[3].size, backW, Modifier.align(Alignment.CenterEnd).offset(x = backH * 0.55f))
            Column(Modifier.align(Alignment.CenterStart).padding(start = backH * 0.45f + 4.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                Bubble(game, 1)
                SeatFigure(game, 1, avatar)
            }
            Column(Modifier.align(Alignment.CenterEnd).padding(end = backH * 0.45f + 4.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                Bubble(game, 3)
                SeatFigure(game, 3, avatar)
            }
            if (game.trick.isEmpty() && !bidding && summary == null) {
                Text(
                    "Goal: ${game.target}",
                    color = Color.White.copy(alpha = 0.22f),
                    fontWeight = FontWeight.Bold,
                    fontSize = tableSp(24.dp),
                    modifier = Modifier.align(Alignment.Center),
                )
            }
            val trickW = cardW * 0.85f
            val trickH = trickW * 1.42f
            for ((seat, card) in game.trick) {
                val (dx, dy) = when (seat) {
                    0 -> 0.dp to trickH * 0.5f
                    1 -> -trickW * 0.8f to 0.dp
                    2 -> 0.dp to -trickH * 0.5f
                    else -> trickW * 0.8f to 0.dp
                }
                CardFace(
                    card,
                    Modifier
                        .align(Alignment.Center)
                        .offset(dx, dy)
                        .size(trickW, trickH)
                        .graphicsLayer { rotationZ = listOf(-4f, 6f, 3f, -7f)[seat] },
                    highlight = game.trickComplete && game.trickWinner == seat,
                )
            }
            if (!bidding && summary == null) {
                SpadesGame.hint(game)?.let { StatusPill(it, Modifier.align(Alignment.BottomCenter).padding(horizontal = badgeW + 10.dp)) }
            }
        }

        // Your seat and your team's score, just above your cards.
        Row(
            Modifier.align(Alignment.BottomCenter).padding(bottom = handArea + 2.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            SeatFigure(game, 0, avatar)
            Bubble(game, 0)
        }
        ScoreBadge(game, 0, w, Modifier.align(Alignment.BottomStart).padding(start = 6.dp, bottom = handArea + 4.dp))

        // Panels over the table: your bid, and the result of each hand.
        val overlay = Modifier.fillMaxSize().padding(start = 12.dp, end = 12.dp, top = 8.dp, bottom = handArea + 4.dp)
        when {
            bidding -> Box(overlay, contentAlignment = Alignment.Center) { BidPanel(game, vm) }
            summary != null -> Box(overlay, contentAlignment = Alignment.Center) { HandSummary(game, summary, vm::nextHand) }
        }

        Hand(game, cardW, vm::play, Modifier.align(Alignment.BottomCenter).fillMaxWidth().height(handArea))
    }
}

/** An avatar in the team's colour with the seat's name; a gold ring shows whose turn it is. */
@Composable
private fun SeatFigure(game: SpadesState, seat: Int, size: Dp) {
    val active = game.turn == seat && !game.trickComplete &&
        (game.phase == SpadesPhase.Bidding || game.phase == SpadesPhase.Playing)
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Box(
            Modifier
                .size(size)
                .border(if (active) 3.dp else 2.dp, if (active) Gold else Color.White.copy(alpha = 0.7f), CircleShape)
                .padding(3.dp)
                .clip(CircleShape)
                .background(Brush.verticalGradient(if (SpadesRules.team(seat) == 0) UsColors else ThemColors)),
            contentAlignment = Alignment.Center,
        ) {
            Icon(Icons.Filled.Person, contentDescription = null, tint = Color.White.copy(alpha = 0.92f), modifier = Modifier.size(size * 0.62f))
        }
        Box(
            Modifier
                .padding(top = 3.dp)
                .background(if (active) Gold else Color.Black.copy(alpha = 0.35f), RoundedCornerShape(50))
                .padding(horizontal = 8.dp, vertical = 1.dp),
        ) {
            Text(
                SpadesGame.SEAT_NAMES[seat],
                color = if (active) Ink else Color.White,
                fontWeight = FontWeight.SemiBold,
                fontSize = tableSp(12.dp),
                maxLines = 1,
            )
        }
    }
}

/** A speech bubble with the seat's bid, then its tricks won during play. */
@Composable
private fun Bubble(game: SpadesState, seat: Int) {
    val bid = game.bids[seat] ?: return
    val text = if (game.phase == SpadesPhase.Bidding) "Bid ${bidLabel(bid)}" else "${bidLabel(bid)} · won ${game.tricksWon[seat]}"
    Surface(shape = RoundedCornerShape(10.dp), color = Color.White, contentColor = Ink, shadowElevation = 2.dp) {
        Text(
            text,
            fontWeight = FontWeight.Bold,
            fontSize = tableSp(13.dp),
            maxLines = 1,
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
        )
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

/** The team's score in its colour: blue for you and North, red for West and East. */
@Composable
private fun ScoreBadge(game: SpadesState, team: Int, tableWidth: Dp, modifier: Modifier) {
    val width = badgeWidth(tableWidth)
    val shape = RoundedCornerShape(8.dp)
    Column(
        modifier
            .width(width)
            .clip(shape)
            .background(Brush.verticalGradient(if (team == 0) UsColors else ThemColors))
            .border(1.5.dp, Color.White.copy(alpha = 0.35f), shape)
            .padding(horizontal = 4.dp, vertical = 5.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text(if (team == 0) "US" else "THEM", color = Color.White.copy(alpha = 0.8f), fontWeight = FontWeight.SemiBold, fontSize = tableSp(11.dp), maxLines = 1)
        Text(game.scores[team].toString(), color = Color.White, fontWeight = FontWeight.Bold, fontSize = tableSp(width * 0.26f, 1.15f), maxLines = 1)
        Box(Modifier.padding(vertical = 2.dp).fillMaxWidth(0.8f).height(1.dp).background(Color.White.copy(alpha = 0.3f)))
        Text(teamStatus(game, team), color = Color.White, fontWeight = FontWeight.SemiBold, fontSize = tableSp(12.dp), maxLines = 1, textAlign = TextAlign.Center)
        Text("Bags ${game.bags[team]}", color = Color.White.copy(alpha = 0.75f), fontSize = tableSp(10.dp), maxLines = 1)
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

/** A dark panel with a gold edge, used for the bid picker and the hand results. */
@Composable
private fun Panel(modifier: Modifier, content: @Composable () -> Unit) {
    Surface(
        modifier = modifier,
        shape = RoundedCornerShape(14.dp),
        color = Color(0xF2123836),
        contentColor = Color.White,
        border = BorderStroke(1.5.dp, Gold.copy(alpha = 0.8f)),
        shadowElevation = 8.dp,
    ) { content() }
}

@Composable
private fun GoldButton(text: String, onClick: () -> Unit, modifier: Modifier) {
    Button(
        onClick = onClick,
        colors = ButtonDefaults.buttonColors(containerColor = Gold, contentColor = Ink),
        shape = RoundedCornerShape(10.dp),
        modifier = modifier.heightIn(min = 48.dp),
    ) { Text(text, fontWeight = FontWeight.Bold, fontSize = tableSp(18.dp), maxLines = 1) }
}

/** "Select your bid": a grid of Nil and 1–13 that starts on the suggested bid, and a Bid button. */
@Composable
private fun BidPanel(game: SpadesState, vm: SpadesViewModel) {
    val hand = game.hands[SpadesRules.YOU]
    val suggested = remember(hand) { SpadesAi.estimate(hand) }
    var selected by remember(hand) { mutableIntStateOf(suggested) }
    val fresh = game.handNumber == 1 && game.bids[SpadesRules.YOU] == null
    BoxWithConstraints(contentAlignment = Alignment.Center) {
        val panelW = minOf(maxWidth, 320.dp)
        val gap = 8.dp
        val tileW = (panelW - 32.dp - gap * 3) / 4
        val fixed = 36.dp + (if (fresh) 44.dp else 0.dp) + 22.dp + 52.dp + 32.dp + gap * 7
        val tileH = minOf(tileW * 0.66f, (maxHeight - fixed) / 4).coerceAtLeast(34.dp)
        Panel(Modifier.width(panelW)) {
            Column(
                Modifier.padding(16.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(gap),
            ) {
                Text("Select your bid", fontWeight = FontWeight.Bold, fontSize = tableSp(20.dp), maxLines = 1)
                if (fresh) {
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        SpadesRules.TARGETS.forEach { t ->
                            val on = game.target == t
                            Box(
                                Modifier
                                    .heightIn(min = 36.dp)
                                    .clip(RoundedCornerShape(50))
                                    .background(if (on) Gold else Color.White.copy(alpha = 0.12f))
                                    .selectable(selected = on, role = Role.RadioButton) { if (!on) vm.restart(t) }
                                    .padding(horizontal = 12.dp, vertical = 6.dp),
                                contentAlignment = Alignment.Center,
                            ) {
                                Text("To $t", color = if (on) Ink else Color.White, fontWeight = FontWeight.SemiBold, fontSize = tableSp(14.dp), maxLines = 1)
                            }
                        }
                    }
                }
                listOf(0..3, 4..7, 8..11, 12..13).forEach { range ->
                    Row(horizontalArrangement = Arrangement.spacedBy(gap)) {
                        range.forEach { b -> BidTile(b, selected == b, tileW, tileH) { selected = b } }
                    }
                }
                Text("Suggested: ${bidLabel(suggested)}", color = Color.White.copy(alpha = 0.75f), fontSize = tableSp(14.dp), maxLines = 1)
                GoldButton("Bid ${bidLabel(selected)}", { vm.bid(selected) }, Modifier.width(tileW * 2 + gap).testTag("spades_bid_confirm"))
            }
        }
    }
}

@Composable
private fun BidTile(bid: Int, selected: Boolean, width: Dp, height: Dp, onSelect: () -> Unit) {
    val shape = RoundedCornerShape(8.dp)
    Box(
        Modifier
            .size(width, height)
            .clip(shape)
            .background(Brush.verticalGradient(if (selected) listOf(Gold, Color(0xFFC99A1E)) else TileColors))
            .border(if (selected) 3.dp else 1.dp, if (selected) Color.White else Gold.copy(alpha = 0.55f), shape)
            .selectable(selected = selected, role = Role.RadioButton, onClick = onSelect)
            .testTag("spades_bid_$bid"),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            bidLabel(bid),
            color = if (selected) Ink else Color.White,
            fontWeight = FontWeight.Bold,
            fontSize = tableSp(minOf(height * 0.42f, 24.dp), 1.1f),
            maxLines = 1,
        )
    }
}

@Composable
private fun HandSummary(game: SpadesState, r: HandResult, onNext: () -> Unit) {
    Panel(Modifier.widthIn(max = 340.dp)) {
        Column(
            Modifier.padding(16.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Text("Hand ${game.handNumber}", fontWeight = FontWeight.Bold, fontSize = tableSp(20.dp))
            for (t in 0..1) {
                val name = if (t == 0) "Us" else "Them"
                val pts = r.points[t].let { if (it >= 0) "+$it" else "$it" }
                Text(
                    "$name: bid ${r.bids[t]}, won ${r.tricks[t]} → $pts" + if (r.bagPenalty[t]) " (bags −100)" else "",
                    fontSize = tableSp(15.dp),
                    textAlign = TextAlign.Center,
                )
            }
            Text("Bags: us ${game.bags[0]} · them ${game.bags[1]}", color = Color.White.copy(alpha = 0.75f), fontSize = tableSp(13.dp))
            if (game.phase == SpadesPhase.HandOver) {
                GoldButton("Next hand", onNext, Modifier.padding(top = 4.dp).widthIn(min = 160.dp))
            }
        }
    }
}

/** Your 13 cards fanned in an arc; on your turn the cards you can play rise and the rest are greyed. */
@Composable
private fun Hand(game: SpadesState, cardW: Dp, onPlay: (Card) -> Unit, modifier: Modifier) {
    val hand = game.hands[SpadesRules.YOU]
    if (hand.isEmpty()) return
    val legal = SpadesRules.legalCards(game, SpadesRules.YOU).toSet()
    val myTurn = legal.isNotEmpty()
    BoxWithConstraints(modifier) {
        val n = hand.size
        val cardH = cardW * 1.42f
        val margin = cardH * 0.16f + 6.dp
        val step = if (n > 1) minOf(cardW * 0.62f, (maxWidth - margin * 2 - cardW) / (n - 1)) else 0.dp
        val start = (maxWidth - (cardW + step * (n - 1))) / 2
        val lift = cardH * 0.14f
        hand.forEachIndexed { i, card ->
            val t = if (n > 1) (i - (n - 1) / 2f) / ((n - 1) / 2f) else 0f
            val playable = card in legal
            Box(
                Modifier
                    .offset(x = start + step * i, y = lift + cardH * 0.06f * t * t - if (playable) lift else 0.dp)
                    .size(cardW, cardH)
                    .graphicsLayer {
                        rotationZ = 9f * t
                        transformOrigin = TransformOrigin(0.5f, 1f)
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
                CardFace(card, Modifier.fillMaxSize(), highlight = playable, dimmed = myTurn && !playable)
            }
        }
    }
}

@Composable
private fun CardFace(card: Card, modifier: Modifier, highlight: Boolean = false, dimmed: Boolean = false) {
    val ink = if (card.suit.red) Color(0xFFDC2626) else Ink
    Surface(
        modifier = modifier,
        shape = RoundedCornerShape(8.dp),
        color = if (dimmed) Color(0xFFC9CDD3) else Color.White,
        border = if (highlight) BorderStroke(2.5.dp, Gold) else BorderStroke(1.dp, Color(0xFF9CA3AF)),
        shadowElevation = 3.dp,
    ) {
        BoxWithConstraints(Modifier.fillMaxSize()) {
            val w = maxWidth
            val density = LocalDensity.current
            Column(Modifier.padding(start = w * 0.06f, top = w * 0.03f), horizontalAlignment = Alignment.CenterHorizontally) {
                // "10" is drawn a little smaller and tighter so it fits the strip a fanned card shows.
                val ten = card.rank == 10
                Text(
                    card.rankLabel,
                    color = ink,
                    fontWeight = FontWeight.Bold,
                    fontSize = with(density) { (w * if (ten) 0.22f else 0.28f).toSp() },
                    lineHeight = with(density) { (w * 0.3f).toSp() },
                    letterSpacing = if (ten) (-1).sp else TextUnit.Unspecified,
                    maxLines = 1,
                    softWrap = false,
                )
                Text(card.suit.symbol, color = ink, fontSize = with(density) { (w * 0.24f).toSp() }, lineHeight = with(density) { (w * 0.26f).toSp() })
            }
            Text(
                card.suit.symbol,
                color = ink,
                fontSize = with(density) { (w * 0.55f).toSp() },
                modifier = Modifier.align(Alignment.BottomEnd).padding(end = w * 0.08f),
            )
        }
    }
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
