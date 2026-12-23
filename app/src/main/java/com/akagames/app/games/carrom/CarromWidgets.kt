package com.akagames.app.games.carrom

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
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
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.text.TextAutoSize
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.Icon
import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.akagames.app.games.spades.RoundIconButton
import com.akagames.app.games.spades.tablePanel
import com.akagames.app.games.spades.tableSp
import kotlin.math.hypot

/** The room the board stands in: lamplight in the middle, dark at the edges. */
internal fun Modifier.carromRoom(colors: List<Color>): Modifier = drawBehind {
    drawRect(Brush.radialGradient(colors, Offset(size.width / 2, size.height * 0.42f), hypot(size.width, size.height) * 0.62f))
}

internal val PanelShape = RoundedCornerShape(16.dp)
private val ButtonShape = RoundedCornerShape(14.dp)
internal val Soft = Color.White.copy(alpha = 0.75f)

/** A scrolling page of Carrom's menus, no wider than a phone. */
@Composable
internal fun CarromPage(title: String, onBack: () -> Unit, tag: String, content: @Composable ColumnScope.() -> Unit) {
    Column(Modifier.fillMaxSize(), horizontalAlignment = Alignment.CenterHorizontally) {
        Row(Modifier.widthIn(max = 560.dp).fillMaxWidth().padding(horizontal = 12.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            RoundIconButton(Icons.AutoMirrored.Filled.ArrowBack, "Back", onBack)
            Spacer(Modifier.width(12.dp))
            Text(title, color = Color.White, fontWeight = FontWeight.ExtraBold, fontSize = tableSp(22.dp), modifier = Modifier.weight(1f).semantics { heading() })
        }
        Column(
            Modifier.weight(1f).widthIn(max = 560.dp).fillMaxWidth().verticalScroll(rememberScrollState()).padding(start = 14.dp, end = 14.dp, bottom = 20.dp).testTag(tag),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(12.dp),
            content = content,
        )
    }
}

@Composable
internal fun CarromPanel(modifier: Modifier = Modifier, content: @Composable ColumnScope.() -> Unit) {
    Column(modifier.fillMaxWidth().tablePanel(PanelShape, 1.dp, CarromGold.copy(alpha = 0.3f)).padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp), content = content)
}

@Composable
internal fun PanelTitle(text: String) {
    Text(text, color = CarromGold, fontWeight = FontWeight.Bold, fontSize = tableSp(15.dp), modifier = Modifier.semantics { heading() })
}

@Composable
internal fun Note(text: String, modifier: Modifier = Modifier, color: Color = Soft, align: TextAlign = TextAlign.Start) {
    Text(text, color = color, fontSize = tableSp(13.dp), lineHeight = tableSp(18.dp), textAlign = align, modifier = modifier)
}

/** The gold button for the main thing to do. */
@Composable
internal fun GoldButton(label: String, onClick: () -> Unit, modifier: Modifier = Modifier, note: String? = null, enabled: Boolean = true) {
    val fill = if (enabled) listOf(Color(0xFFFFE08A), Color(0xFFF2A93B)) else listOf(Color(0xFF8A8071), Color(0xFF6E6558))
    Column(
        modifier
            .heightIn(min = 52.dp)
            .clip(ButtonShape)
            .background(Brush.verticalGradient(fill))
            .border(1.dp, Color.White.copy(alpha = 0.55f), ButtonShape)
            .clickable(enabled = enabled, role = Role.Button, onClick = onClick)
            .padding(horizontal = 18.dp, vertical = 8.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        val ink = Color(0xFF3B1D08)
        Text(label, color = ink, fontWeight = FontWeight.ExtraBold, fontSize = tableSp(18.dp), textAlign = TextAlign.Center)
        if (note != null) Text(note, color = ink.copy(alpha = 0.8f), fontWeight = FontWeight.Medium, fontSize = tableSp(12.dp), textAlign = TextAlign.Center)
    }
}

/** A menu row with a symbol, a name and what it does. */
@Composable
internal fun MenuRow(icon: ImageVector, label: String, note: String?, onClick: () -> Unit, modifier: Modifier = Modifier) {
    Row(
        modifier
            .fillMaxWidth()
            .heightIn(min = 56.dp)
            .tablePanel(ButtonShape)
            .clip(ButtonShape)
            .clickable(role = Role.Button, onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.size(38.dp).clip(RoundedCornerShape(10.dp)).background(CarromGold.copy(alpha = 0.16f)), contentAlignment = Alignment.Center) {
            Icon(icon, contentDescription = null, tint = CarromGold)
        }
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(label, color = Color.White, fontWeight = FontWeight.Bold, fontSize = tableSp(16.dp))
            if (note != null) Text(note, color = Soft, fontSize = tableSp(12.dp), lineHeight = tableSp(16.dp))
        }
    }
}

/** A quieter button. */
@Composable
internal fun PlainButton(label: String, onClick: () -> Unit, modifier: Modifier = Modifier, icon: ImageVector? = null) {
    Row(
        modifier
            .heightIn(min = 48.dp)
            .clip(ButtonShape)
            .background(Color.White.copy(alpha = 0.1f))
            .border(1.dp, Color.White.copy(alpha = 0.25f), ButtonShape)
            .clickable(role = Role.Button, onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 8.dp),
        horizontalArrangement = Arrangement.Center,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (icon != null) {
            Icon(icon, contentDescription = null, tint = CarromGold, modifier = Modifier.size(20.dp))
            Spacer(Modifier.width(8.dp))
        }
        Text(label, color = Color.White, fontWeight = FontWeight.Bold, fontSize = tableSp(14.dp), textAlign = TextAlign.Center)
    }
}

/** A choice between a few things, side by side. */
@Composable
internal fun Choices(label: String, options: List<String>, selected: Int, onSelect: (Int) -> Unit, modifier: Modifier = Modifier) {
    Column(modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text(label, color = Soft, fontWeight = FontWeight.SemiBold, fontSize = tableSp(13.dp))
        Row(Modifier.fillMaxWidth().selectableGroup(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            options.forEachIndexed { i, option ->
                val on = i == selected
                Box(
                    Modifier
                        .weight(1f)
                        .heightIn(min = 48.dp)
                        .clip(RoundedCornerShape(12.dp))
                        .background(if (on) CarromGold else Color.Black.copy(alpha = 0.35f))
                        .border(1.dp, if (on) Color.White.copy(alpha = 0.6f) else Color.White.copy(alpha = 0.18f), RoundedCornerShape(12.dp))
                        .selectable(selected = on, role = Role.RadioButton) { onSelect(i) }
                        .semantics { contentDescription = "$label: $option" }
                        .padding(horizontal = 4.dp, vertical = 6.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    // A name too long for its share of the row gets smaller rather than broken up.
                    val size = tableSp(14.dp)
                    BasicText(
                        option, maxLines = 1, softWrap = false,
                        style = LocalTextStyle.current.copy(color = if (on) Color(0xFF3B1D08) else Color.White, fontWeight = FontWeight.Bold, fontSize = size),
                        autoSize = TextAutoSize.StepBased(minFontSize = 8.sp, maxFontSize = size, stepSize = 0.5.sp),
                    )
                }
            }
        }
    }
}
