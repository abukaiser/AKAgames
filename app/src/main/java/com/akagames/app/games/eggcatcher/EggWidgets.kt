package com.akagames.app.games.eggcatcher

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.waitForUpOrCancellation
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.sizeIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.systemGestureExclusion
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Fill
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import com.akagames.app.ui.onAccentColor

internal const val FIELD_RATIO = EggField.WIDTH / EggField.HEIGHT
internal val EggShape = RoundedCornerShape(8.dp)

/** Like the app's other game tables, caps very large font sizes so the game stays whole. */
@Composable
internal fun CappedFont(max: Float = 1.3f, content: @Composable () -> Unit) {
    val d = LocalDensity.current
    CompositionLocalProvider(LocalDensity provides Density(d.density, d.fontScale.coerceAtMost(max)), content = content)
}

/** Draws in [EggField] units, filling the canvas. */
internal inline fun DrawScope.inField(crossinline block: DrawScope.() -> Unit) {
    val k = size.width / EggField.WIDTH
    scale(k, k, Offset.Zero) { block() }
}

/** The handheld's screen: the printed scenery behind, [content] (drawn or composed) in front, in a dark frame. */
@Composable
internal fun EggScreenFrame(modifier: Modifier = Modifier, content: @Composable () -> Unit) {
    Box(
        modifier
            .border(5.dp, Brush.verticalGradient(listOf(Color(0xFF16181F), Color(0xFF343843))), RoundedCornerShape(10.dp))
            .padding(5.dp)
            .clip(RoundedCornerShape(5.dp))
            .aspectRatio(FIELD_RATIO),
    ) {
        // The scenery reads nothing that changes, so it is drawn once and reused for every frame.
        Canvas(Modifier.fillMaxSize()) { inField { drawFarm() } }
        content()
    }
}

/**
 * One of the four direction buttons. It acts the moment it is touched, and answers anywhere in its
 * share of the controls, not only on the round button, so a hurried thumb still hits it.
 */
@Composable
internal fun LaneButton(lane: Lane, selected: Boolean, accent: Color, onPress: (Lane) -> Unit, modifier: Modifier = Modifier) {
    val press by rememberUpdatedState(onPress)
    var down by remember { mutableStateOf(false) }
    Box(
        modifier
            .testTag("egg_button_${lane.name}")
            // The screen's edges belong to the buttons here, not to the swipe-back gesture.
            .systemGestureExclusion()
            .semantics {
                role = Role.Button
                contentDescription = "Basket ${lane.label.lowercase()}"
                onClick { press(lane); true }
            }
            .pointerInput(lane) {
                awaitEachGesture {
                    awaitFirstDown(requireUnconsumed = false).consume()
                    down = true
                    press(lane)
                    try {
                        waitForUpOrCancellation()
                    } finally {
                        down = false
                    }
                }
            },
        contentAlignment = Alignment.Center,
    ) {
        Canvas(Modifier.padding(6.dp).sizeIn(maxWidth = 196.dp, maxHeight = 196.dp).aspectRatio(1f).fillMaxSize()) { drawLaneButton(lane, down, selected, accent) }
    }
}

/** The round button: raised, sunk while [down], and ringed in the accent colour where the basket is. */
internal fun DrawScope.drawLaneButton(lane: Lane, down: Boolean, selected: Boolean, accent: Color) {
    val r = size.minDimension / 2
    val c = Offset(size.width / 2, size.height / 2)
    val lift = if (down) 0f else r * 0.09f
    val face = if (down) lerp(accent, Color.Black, 0.25f) else accent
    drawCircle(Color(0xFF14161D), r, c)
    drawCircle(if (selected) Color.White else Color(0xFF3A3F4C), r * 0.96f, c, style = Stroke(r * (if (selected) 0.07f else 0.04f)))
    drawCircle(lerp(accent, Color.Black, 0.55f), r * 0.8f, c + Offset(0f, r * 0.05f))
    drawCircle(Brush.verticalGradient(listOf(lerp(face, Color.White, if (down) 0f else 0.28f), face), c.y - r * 0.8f, c.y + r * 0.8f), r * 0.8f, c - Offset(0f, lift))
    val degrees = when (lane) { Lane.UpperLeft -> -45f; Lane.UpperRight -> 45f; Lane.LowerRight -> 135f; Lane.LowerLeft -> -135f }
    rotate(degrees, c - Offset(0f, lift)) {
        val y = c.y - lift
        val arrow = Path().apply {
            moveTo(c.x, y - r * 0.46f); lineTo(c.x + r * 0.4f, y); lineTo(c.x + r * 0.15f, y); lineTo(c.x + r * 0.15f, y + r * 0.4f)
            lineTo(c.x - r * 0.15f, y + r * 0.4f); lineTo(c.x - r * 0.15f, y); lineTo(c.x - r * 0.4f, y); close()
        }
        drawPath(arrow, Color(0xFF1B1D25), style = Fill)
        drawPath(arrow, Color(0xFF1B1D25), style = Stroke(r * 0.06f, join = StrokeJoin.Round))
    }
}

@Composable
internal fun EggButton(text: String, accent: Color, tag: String, modifier: Modifier = Modifier, onClick: () -> Unit) {
    Button(
        onClick = onClick,
        shape = EggShape,
        colors = ButtonDefaults.buttonColors(containerColor = accent, contentColor = onAccentColor()),
        modifier = modifier.heightIn(min = 48.dp).testTag(tag),
    ) { Text(text, fontWeight = FontWeight.Bold, maxLines = 1) }
}

@Composable
internal fun EggOutlinedButton(text: String, tag: String, modifier: Modifier = Modifier, onClick: () -> Unit) {
    OutlinedButton(onClick = onClick, shape = EggShape, modifier = modifier.heightIn(min = 48.dp).testTag(tag)) { Text(text, maxLines = 1) }
}
