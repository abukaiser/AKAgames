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
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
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
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties

/** Colours of the in-game settings panel: dark wood with gold, like a card-room menu. */
object GamePanelColors {
    val Gold = Color(0xFFF2C94C)
    val GoldDeep = Color(0xFFC99A1E)
    val Ink = Color(0xFF111827)
    val Top = Color(0xFF3A2C1E)
    val Bottom = Color(0xFF17110C)
    val Inset = Color(0xFF0F0B08)
    val Green = listOf(Color(0xFF7BD63B), Color(0xFF3E9A1A))
}

/**
 * The in-game settings popup: a gold "Settings" title, the game's rows and a Done button.
 * Opening it should pause timed games.
 */
@Composable
fun GameSettingsDialog(onDismiss: () -> Unit, title: String = "Settings", content: @Composable ColumnScope.() -> Unit) {
    Dialog(onDismissRequest = onDismiss, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        // Like the game tables, the popup caps very large font sizes so choices stay whole.
        val d = LocalDensity.current
        CompositionLocalProvider(LocalDensity provides Density(d.density, d.fontScale.coerceAtMost(1.3f))) {
        Surface(
            modifier = Modifier.padding(16.dp).widthIn(max = 440.dp).fillMaxWidth().testTag("game_settings"),
            shape = RoundedCornerShape(18.dp),
            color = Color.Transparent,
            contentColor = Color.White,
            border = BorderStroke(2.dp, GamePanelColors.Gold.copy(alpha = 0.85f)),
        ) {
            Column(
                Modifier
                    .background(Brush.verticalGradient(listOf(GamePanelColors.Top, GamePanelColors.Bottom)))
                    .verticalScroll(rememberScrollState())
                    .padding(bottom = 16.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Text(
                    title,
                    color = GamePanelColors.Gold,
                    fontSize = 28.sp,
                    fontWeight = FontWeight.ExtraBold,
                    modifier = Modifier.padding(top = 14.dp, bottom = 10.dp).semantics { heading() },
                )
                Box(Modifier.fillMaxWidth().height(1.5.dp).background(GamePanelColors.Gold.copy(alpha = 0.5f)))
                Column(
                    Modifier
                        .padding(12.dp)
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(12.dp))
                        .background(GamePanelColors.Inset.copy(alpha = 0.7f)),
                ) { content() }
                Button(
                    onClick = onDismiss,
                    shape = RoundedCornerShape(10.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = Color.Transparent, contentColor = Color.White),
                    contentPadding = ButtonDefaults.ContentPadding,
                    modifier = Modifier
                        .padding(top = 4.dp)
                        .widthIn(min = 180.dp)
                        .heightIn(min = 52.dp)
                        .clip(RoundedCornerShape(10.dp))
                        .background(Brush.verticalGradient(GamePanelColors.Green))
                        .border(1.5.dp, Color.White.copy(alpha = 0.5f), RoundedCornerShape(10.dp))
                        .testTag("settings_done"),
                ) { Text("DONE", fontSize = 20.sp, fontWeight = FontWeight.ExtraBold) }
            }
        }
        }
    }
}

@Composable
private fun RowLabel(label: String, note: String?, modifier: Modifier = Modifier) {
    Column(modifier) {
        Text(label, fontSize = 18.sp, lineHeight = 22.sp, color = Color.White.copy(alpha = 0.92f))
        if (note != null) Text(note, fontSize = 12.sp, lineHeight = 16.sp, color = Color.White.copy(alpha = 0.6f))
    }
}

/** A setting with two or three choices shown as a gold pill switch, e.g. On / Off or Easy / Normal / Hard. */
@Composable
fun SettingChoiceRow(label: String, options: List<String>, selected: Int, onSelect: (Int) -> Unit, note: String? = null) {
    val pill = @Composable { modifier: Modifier ->
        Row(
            modifier
                .clip(RoundedCornerShape(50))
                .background(Color.Black.copy(alpha = 0.45f))
                .border(1.dp, GamePanelColors.Gold.copy(alpha = 0.4f), RoundedCornerShape(50))
                .padding(3.dp)
                .selectableGroup(),
            horizontalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            options.forEachIndexed { i, option ->
                val on = i == selected
                Box(
                    Modifier
                        // Three or more choices share the full width equally.
                        .weight(1f, fill = options.size > 2)
                        .heightIn(min = 40.dp)
                        .clip(RoundedCornerShape(50))
                        .background(
                            if (on) Brush.verticalGradient(listOf(GamePanelColors.Gold, GamePanelColors.GoldDeep))
                            else Brush.verticalGradient(listOf(Color.Transparent, Color.Transparent)),
                        )
                        .selectable(selected = on, role = Role.RadioButton) { onSelect(i) }
                        .semantics { contentDescription = "$label: $option" }
                        .padding(horizontal = if (options.size > 2) 6.dp else 14.dp, vertical = 8.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        option,
                        fontWeight = FontWeight.Bold,
                        fontSize = 15.sp,
                        maxLines = 1,
                        color = if (on) GamePanelColors.Ink else Color.White.copy(alpha = 0.8f),
                    )
                }
            }
        }
    }
    SettingRowFrame {
        if (options.size <= 2) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                RowLabel(label, note, Modifier.weight(1f).padding(end = 8.dp))
                pill(Modifier)
            }
        } else {
            RowLabel(label, note)
            pill(Modifier.padding(top = 8.dp).fillMaxWidth())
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
            .heightIn(min = 56.dp)
            .clickable(role = Role.Button, onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(label, fontSize = 18.sp, color = Color.White.copy(alpha = 0.92f), modifier = Modifier.weight(1f))
        Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, contentDescription = null, tint = GamePanelColors.Gold)
    }
    SettingDivider()
}

/** A band heading between groups of rows, like "How to play". */
@Composable
fun SettingSection(title: String) {
    Box(
        Modifier.fillMaxWidth().background(GamePanelColors.Top.copy(alpha = 0.8f)).padding(vertical = 8.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(title, color = GamePanelColors.Gold, fontWeight = FontWeight.Bold, fontSize = 18.sp, textAlign = TextAlign.Center, modifier = Modifier.semantics { heading() })
    }
}

@Composable
private fun SettingRowFrame(content: @Composable ColumnScope.() -> Unit) {
    Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 10.dp), content = content)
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
