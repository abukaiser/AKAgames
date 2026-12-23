package com.akagames.app.games.eggcatcher

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.EmojiEvents
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.akagames.app.theme.Inter
import com.akagames.app.theme.LocalReducedMotion
import com.akagames.app.theme.NumberStyle
import com.akagames.app.theme.currentLook
import com.akagames.app.theme.stylePanel
import com.akagames.app.ui.AkaIcons
import com.akagames.app.ui.onAccentColor
import kotlinx.coroutines.delay

/** A picture beside the text when the screen is wide, above it when it is tall; the text scrolls if it must. */
@Composable
private fun PictureAndText(picture: @Composable (Modifier) -> Unit, text: @Composable ColumnScope.() -> Unit) {
    BoxWithConstraints(Modifier.fillMaxSize()) {
        if (maxWidth > maxHeight) {
            // As wide as the height allows, and at most half the screen.
            val w: Dp = minOf(maxWidth * 0.5f, (maxHeight - 16.dp) * FIELD_RATIO)
            Row(Modifier.fillMaxSize().padding(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(16.dp), verticalAlignment = Alignment.CenterVertically) {
                picture(Modifier.width(w))
                Column(Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(vertical = 8.dp), verticalArrangement = Arrangement.spacedBy(12.dp), content = text)
            }
        } else {
            Column(
                Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(start = 16.dp, end = 16.dp, bottom = 16.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                picture(Modifier.widthIn(max = 520.dp).fillMaxWidth())
                Column(Modifier.widthIn(max = 520.dp).fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(12.dp), content = text)
            }
        }
    }
}

@Composable
private fun PageBar(title: String, back: String, onBack: () -> Unit, end: @Composable () -> Unit = {}) {
    Row(Modifier.fillMaxWidth().heightIn(min = 60.dp).padding(horizontal = 4.dp), verticalAlignment = Alignment.CenterVertically) {
        IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = back) }
        Text(
            title.uppercase(),
            style = MaterialTheme.typography.titleLarge,
            fontWeight = FontWeight.Black,
            letterSpacing = 1.5.sp,
            maxLines = 1,
            modifier = Modifier.weight(1f).padding(start = 6.dp).semantics { heading() },
        )
        end()
    }
}

/** Egg Catcher's front page. [bests] are the high scores of the modes, in order. */
@Composable
internal fun EggMenu(
    title: String,
    accent: Color,
    bests: List<Int>,
    onBack: () -> Unit,
    onPlay: (EggMode) -> Unit,
    onHelp: () -> Unit,
    onSettings: () -> Unit,
) = CappedFont {
    Column(Modifier.fillMaxSize().testTag("egg_menu")) {
        PageBar(title, "Back to games", onBack)
        PictureAndText(
            picture = { m -> EggScreenFrame(m) { Canvas(Modifier.fillMaxSize()) { inField { drawMenuScene() } } } },
        ) {
            for (mode in EggMode.entries) ModeButton(mode, accent) { onPlay(mode) }
            Row(Modifier.fillMaxWidth().height(IntrinsicSize.Min), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                MenuButton("HOW TO PLAY", "How to play", AkaIcons.Help, "egg_help", Modifier.weight(1f), onHelp)
                MenuButton("SOUND SETTINGS", "Game settings", Icons.Filled.Settings, "egg_settings", Modifier.weight(1f), onSettings)
            }
            HighScores(accent, bests)
        }
    }
}

/** A moment of play for the menu: a full basket, an egg on every ramp and Tilly at her window. */
private fun DrawScope.drawMenuScene() {
    for (lane in Lane.entries) drawHen(lane, 0f, resting = false, time = 0.6f)
    drawFriend(1f, 0.12f)
    drawEggState(Egg(1, Lane.UpperLeft, EggPhase.Falling, 0.55f))
    drawEggState(Egg(2, Lane.LowerLeft, EggPhase.Falling, 0.2f))
    drawEggState(Egg(3, Lane.UpperRight, EggPhase.Falling, 0.93f))
    drawEggState(Egg(4, Lane.LowerRight, EggPhase.Falling, 0.4f))
    drawBear(BasketPose.at(Lane.UpperRight), eggsInside = 3)
    drawLcdNumber(200, 134f, 7f, 13f, 3)
}

@Composable
private fun ModeButton(mode: EggMode, accent: Color, onClick: () -> Unit) {
    Button(
        onClick = onClick,
        shape = EggShape,
        colors = ButtonDefaults.buttonColors(containerColor = accent, contentColor = onAccentColor()),
        modifier = Modifier.fillMaxWidth().heightIn(min = 62.dp).testTag("egg_play_${mode.name}"),
    ) {
        Icon(Icons.Filled.PlayArrow, contentDescription = null, modifier = Modifier.size(28.dp))
        Column(Modifier.weight(1f).padding(start = 12.dp)) {
            Text("PLAY ${mode.label.uppercase()}", fontSize = 18.sp, fontWeight = FontWeight.ExtraBold, letterSpacing = 1.sp)
            Text((if (mode == EggMode.A) "Normal" else "Hard") + " · " + mode.blurb, fontSize = 13.sp, lineHeight = 17.sp)
        }
    }
}

@Composable
private fun MenuButton(text: String, description: String, icon: ImageVector, tag: String, modifier: Modifier, onClick: () -> Unit) {
    OutlinedButton(
        onClick = onClick,
        shape = EggShape,
        contentPadding = androidx.compose.foundation.layout.PaddingValues(horizontal = 8.dp, vertical = 8.dp),
        modifier = modifier.fillMaxHeight().heightIn(min = 52.dp).testTag(tag).semantics { contentDescription = description },
    ) {
        Icon(icon, contentDescription = null, modifier = Modifier.size(18.dp))
        Spacer(Modifier.width(6.dp))
        Text(text, fontSize = 13.sp, lineHeight = 16.sp, fontWeight = FontWeight.Bold, textAlign = TextAlign.Center)
    }
}

@Composable
private fun HighScores(accent: Color, bests: List<Int>) {
    Row(
        Modifier
            .fillMaxWidth()
            .stylePanel(currentLook(), EggShape, accent = accent)
            .padding(horizontal = 16.dp, vertical = 10.dp)
            .testTag("egg_high_scores")
            .semantics(mergeDescendants = true) {},
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(Icons.Filled.EmojiEvents, contentDescription = null, tint = accent)
        Text("HIGH SCORE", style = MaterialTheme.typography.labelLarge, modifier = Modifier.weight(1f).padding(start = 10.dp))
        EggMode.entries.forEach { mode ->
            Column(Modifier.padding(start = 18.dp), horizontalAlignment = Alignment.End) {
                Text(mode.label, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Text(bests[mode.ordinal].toString(), style = MaterialTheme.typography.titleLarge.merge(NumberStyle), color = accent)
            }
        }
    }
}

/** How to play: Bruno shows each catching position in turn, with its button beside its name. */
@Composable
internal fun EggHelp(accent: Color, onBack: () -> Unit) = CappedFont {
    val still = LocalReducedMotion.current
    var shown by remember { mutableIntStateOf(0) }
    LaunchedEffect(still) {
        while (!still) {
            delay(1_400)
            shown = (shown + 1) % Lane.entries.size
        }
    }
    val lane = Lane.entries[shown]
    val measurer = rememberTextMeasurer()
    Column(Modifier.fillMaxSize().testTag("egg_help_page")) {
        PageBar("How to play", "Back to menu", onBack)
        PictureAndText(
            picture = { m ->
                EggScreenFrame(m.semantics { contentDescription = "The four catching positions: 1 upper left, 2 lower left, 3 upper right and 4 lower right, each at the end of a ramp." }) {
                    Canvas(Modifier.fillMaxSize()) {
                        inField {
                            for (l in Lane.entries) drawHen(l, 0f, resting = false, time = 0f)
                            drawFriend(0f, 0f)
                            drawEgg(EggField.rampPoint(lane, 0.86f))
                            for (l in Lane.entries) if (l != lane) drawCircle(Color(0xAA2B2A33), 9f, EggField.basket(l) + Offset(0f, 3f), style = Stroke(0.8f, pathEffect = androidx.compose.ui.graphics.PathEffect.dashPathEffect(floatArrayOf(2f, 2f))))
                            drawBear(BasketPose.at(lane), eggsInside = 1)
                        }
                        for (l in Lane.entries) positionNumber(measurer, l, l == lane, accent)
                    }
                }
            },
        ) {
            Text("Four catching positions", style = MaterialTheme.typography.titleMedium, color = accent)
            for (pair in listOf(Lane.UpperLeft to Lane.UpperRight, Lane.LowerLeft to Lane.LowerRight)) {
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    for (l in pair.toList()) Row(Modifier.weight(1f), verticalAlignment = Alignment.CenterVertically) {
                        Canvas(Modifier.size(44.dp)) { drawLaneButton(l, down = l == lane, selected = l == lane, accent) }
                        Text("${l.ordinal + 1}. ${l.label}", Modifier.padding(start = 8.dp), style = MaterialTheme.typography.bodyMedium, fontWeight = if (l == lane) FontWeight.Bold else null)
                    }
                }
            }
            for (rule in EggCatcherGame.rules) Row {
                Text("•  ", color = accent, style = MaterialTheme.typography.bodyMedium)
                Text(rule, style = MaterialTheme.typography.bodyMedium)
            }
        }
    }
}

private fun DrawScope.positionNumber(measurer: TextMeasurer, lane: Lane, on: Boolean, accent: Color) {
    val k = size.width / EggField.WIDTH
    val at = (EggField.basket(lane) + Offset(0f, if (on) -15f else 3f)) * k
    val r = 5.2f * k
    drawCircle(if (on) accent else Color(0xFFF7F4E8), r, at)
    drawCircle(Color(0xFF2B2A33), r, at, style = Stroke(0.8f * k))
    val text = measurer.measure((lane.ordinal + 1).toString(), TextStyle(fontFamily = Inter, fontWeight = FontWeight.Bold, fontSize = (7f * k).toSp(), color = Color(0xFF1B1D25)))
    drawText(text, topLeft = at - Offset(text.size.width / 2f, text.size.height / 2f))
}
