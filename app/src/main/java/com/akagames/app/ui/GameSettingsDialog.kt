package com.akagames.app.ui

import androidx.compose.ui.unit.Density
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.text.TextAutoSize
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.akagames.app.theme.InterfaceStyle
import com.akagames.app.theme.darkLook
import com.akagames.app.theme.stylePanel

/** Colours of the in-game settings panel: dark wood with gold, like a card-room menu. */
object GamePanelColors {
    val Gold = Color(0xFFE3B341)
    val GoldDeep = Color(0xFFB8892A)
    val Ink = Color(0xFF111827)
    val Top = Color(0xFF1B2333)
    val Bottom = Color(0xFF0F1521)
    val Inset = Color(0xFF0A0F19)
    val Edge = Color.White.copy(alpha = 0.12f)
    val Green = listOf(Color(0xFF2FB463), Color(0xFF22924E))
}

/** Whether the rows are inside a compact [GameSettingsDialog]: smaller text and less space between them. */
private val LocalCompactRows = staticCompositionLocalOf { false }

/**
 * The in-game settings popup: a gold "Settings" title, the game's rows and a Done button.
 * Opening it should pause timed games. [compact] fits more on the screen, for games with many settings.
 */
@Composable
fun GameSettingsDialog(onDismiss: () -> Unit, title: String = "Settings", compact: Boolean = false, content: @Composable ColumnScope.() -> Unit) {
    Dialog(onDismissRequest = onDismiss, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        // Like the game tables, the popup caps very large font sizes so choices stay whole.
        val d = LocalDensity.current
        CompositionLocalProvider(
            LocalDensity provides Density(d.density, d.fontScale.coerceAtMost(if (compact) 1.15f else 1.3f)),
            LocalCompactRows provides compact,
            // The theme's text style has tall lines, which spread out small text.
            LocalTextStyle provides if (compact) LocalTextStyle.current.copy(lineHeight = TextUnit.Unspecified) else LocalTextStyle.current,
        ) {
        // Flat keeps the original card-room panel; the other interface styles draw it in their own way.
        val look = darkLook()
        val flat = look.style == InterfaceStyle.Flat
        val shape = RoundedCornerShape(8.dp)
        Surface(
            modifier = Modifier
                .padding(16.dp)
                .widthIn(max = 440.dp)
                .fillMaxWidth()
                .then(if (flat) Modifier else Modifier.stylePanel(look, shape, base = GamePanelColors.Top, solid = true))
                .testTag("game_settings"),
            shape = shape,
            color = Color.Transparent,
            contentColor = Color.White,
            border = if (flat) BorderStroke(1.dp, GamePanelColors.Edge) else null,
        ) {
            Column(
                Modifier
                    .then(
                        if (flat) Modifier.background(Brush.verticalGradient(listOf(GamePanelColors.Top, GamePanelColors.Bottom)))
                        else Modifier,
                    )
                    .verticalScroll(rememberScrollState())
                    .padding(bottom = 16.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Text(
                    title,
                    color = Color.White,
                    fontSize = if (compact) 19.sp else 22.sp,
                    fontWeight = FontWeight.SemiBold,
                    modifier = (if (compact) Modifier.padding(vertical = 8.dp) else Modifier.padding(top = 14.dp, bottom = 10.dp)).semantics { heading() },
                )
                Box(Modifier.fillMaxWidth().height(1.dp).background(GamePanelColors.Edge))
                Column(
                    Modifier
                        .padding(if (compact) 8.dp else 12.dp)
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(8.dp))
                        .background(GamePanelColors.Inset.copy(alpha = 0.7f)),
                ) { content() }
                Button(
                    onClick = onDismiss,
                    shape = RoundedCornerShape(8.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = Color.Transparent, contentColor = Color.White),
                    contentPadding = ButtonDefaults.ContentPadding,
                    modifier = Modifier
                        .padding(top = 4.dp)
                        .widthIn(min = 180.dp)
                        .heightIn(min = 52.dp)
                        .clip(RoundedCornerShape(8.dp))
                        .background(Brush.verticalGradient(GamePanelColors.Green))
                        .testTag("settings_done"),
                ) { Text("Done", fontSize = 17.sp, fontWeight = FontWeight.SemiBold) }
            }
        }
        }
    }
}

@Composable
private fun RowLabel(label: String, note: String?, modifier: Modifier = Modifier) {
    val compact = LocalCompactRows.current
    Column(modifier) {
        Text(label, fontSize = if (compact) 14.sp else 16.sp, lineHeight = if (compact) 18.sp else 21.sp, color = Color.White.copy(alpha = 0.92f))
        if (note != null) Text(note, fontSize = if (compact) 11.sp else 12.sp, lineHeight = if (compact) 14.sp else 16.sp, color = Color.White.copy(alpha = 0.6f))
    }
}

/**
 * A setting with two or three choices shown as a gold pill switch, e.g. On / Off or Easy / Normal / Hard.
 * Two choices sit beside the label unless [stacked], which puts them full width below it (for long choice names).
 */
@Composable
fun SettingChoiceRow(label: String, options: List<String>, selected: Int, onSelect: (Int) -> Unit, note: String? = null, stacked: Boolean = false) {
    val wide = options.size > 2 || stacked
    val compact = LocalCompactRows.current
    val pill = @Composable { modifier: Modifier ->
        Row(
            modifier
                .clip(RoundedCornerShape(8.dp))
                .background(Color.Black.copy(alpha = 0.45f))
                .border(1.dp, GamePanelColors.Edge, RoundedCornerShape(8.dp))
                .padding(3.dp)
                .selectableGroup(),
            horizontalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            options.forEachIndexed { i, option ->
                val on = i == selected
                Box(
                    Modifier
                        // Three or more choices share the full width equally.
                        .weight(1f, fill = wide)
                        .heightIn(min = if (compact) 34.dp else 40.dp)
                        .clip(RoundedCornerShape(8.dp))
                        .background(
                            if (on) Brush.verticalGradient(listOf(GamePanelColors.Gold, GamePanelColors.Gold))
                            else Brush.verticalGradient(listOf(Color.Transparent, Color.Transparent)),
                        )
                        .selectable(selected = on, role = Role.RadioButton) { onSelect(i) }
                        .semantics { contentDescription = "$label: $option" }
                        .padding(horizontal = if (wide) 4.dp else if (compact) 12.dp else 14.dp, vertical = if (compact) 5.dp else 8.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    // A name too long for its share of the row gets smaller rather than cut off.
                    val size = if (compact) 13.sp else 14.sp
                    BasicText(
                        option,
                        style = LocalTextStyle.current.copy(
                            fontWeight = FontWeight.SemiBold,
                            fontSize = size,
                            color = if (on) GamePanelColors.Ink else Color.White.copy(alpha = 0.8f),
                        ),
                        maxLines = 1,
                        softWrap = false,
                        autoSize = TextAutoSize.StepBased(minFontSize = 8.sp, maxFontSize = size, stepSize = 0.5.sp),
                    )
                }
            }
        }
    }
    SettingRowFrame {
        if (!wide) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                RowLabel(label, note, Modifier.weight(1f).padding(end = 8.dp))
                pill(Modifier)
            }
        } else {
            RowLabel(label, note)
            pill(Modifier.padding(top = if (compact) 4.dp else 8.dp).fillMaxWidth())
        }
    }
}

/** A 0–100% slider, e.g. the sound volume. */
@Composable
fun SettingSliderRow(label: String, value: Float, enabled: Boolean, onChange: (Float) -> Unit, onChangeFinished: () -> Unit = {}) {
    SettingRowFrame {
        Row(verticalAlignment = Alignment.CenterVertically) {
            RowLabel(label, null, Modifier.weight(1f))
            Text("${(value * 100).toInt()}%", fontSize = 15.sp, fontWeight = FontWeight.Bold, color = GamePanelColors.Gold.copy(alpha = if (enabled) 1f else 0.4f))
        }
        Slider(
            value = value,
            onValueChange = onChange,
            onValueChangeFinished = onChangeFinished,
            enabled = enabled,
            colors = SliderDefaults.colors(
                thumbColor = GamePanelColors.Gold,
                activeTrackColor = GamePanelColors.Gold,
                inactiveTrackColor = Color.White.copy(alpha = 0.2f),
            ),
            modifier = Modifier.fillMaxWidth().testTag("settings_volume").semantics { stateDescription = "${(value * 100).toInt()} percent" },
        )
    }
}

/** A row that opens something (How to play, New game) with a gold chevron. */
@Composable
fun SettingLinkRow(label: String, onClick: () -> Unit) {
    Row(
        Modifier
            .fillMaxWidth()
            .heightIn(min = if (LocalCompactRows.current) 48.dp else 56.dp)
            .clickable(role = Role.Button, onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(label, fontSize = if (LocalCompactRows.current) 14.sp else 16.sp, color = Color.White.copy(alpha = 0.92f), modifier = Modifier.weight(1f))
        Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, contentDescription = null, tint = Color.White.copy(alpha = 0.5f))
    }
    SettingDivider()
}

/** A band heading between groups of rows, like "How to play". */
@Composable
fun SettingSection(title: String) {
    Box(
        Modifier.fillMaxWidth().padding(start = 16.dp, end = 16.dp, top = if (LocalCompactRows.current) 10.dp else 14.dp, bottom = 4.dp),
        contentAlignment = Alignment.CenterStart,
    ) {
        Text(title.uppercase(), color = Color.White.copy(alpha = 0.55f), fontWeight = FontWeight.SemiBold, fontSize = 12.sp, letterSpacing = 1.2.sp, modifier = Modifier.semantics { heading() })
    }
}

@Composable
private fun SettingRowFrame(content: @Composable ColumnScope.() -> Unit) {
    Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = if (LocalCompactRows.current) 5.dp else 10.dp), content = content)
    SettingDivider()
}

@Composable
private fun SettingDivider() {
    Box(Modifier.fillMaxWidth().height(1.dp).background(Color.White.copy(alpha = 0.07f)))
}

/** Sound on/off, volume (with a preview when the slider is released) and the app-wide vibration switch. */
@Composable
fun SoundSettingRows(
    sound: SoundPrefs,
    onSound: (Boolean) -> Unit,
    onVolume: (Float) -> Unit,
    onPreview: () -> Unit,
    haptics: Boolean,
    onHaptics: (Boolean) -> Unit,
) {
    SettingChoiceRow("Sounds", listOf("ON", "OFF"), if (sound.on) 0 else 1, { onSound(it == 0) })
    SettingSliderRow("Volume", sound.volume, enabled = sound.on, onChange = onVolume, onChangeFinished = onPreview)
    SettingChoiceRow("Vibration", listOf("ON", "OFF"), if (haptics) 0 else 1, { onHaptics(it == 0) }, note = "For all games")
}
