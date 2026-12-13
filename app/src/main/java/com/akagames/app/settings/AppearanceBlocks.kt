package com.akagames.app.settings

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.akagames.app.theme.AppFont
import com.akagames.app.theme.ColorTheme
import com.akagames.app.theme.InterfaceStyle
import com.akagames.app.theme.LocalDarkTheme
import com.akagames.app.theme.Look
import com.akagames.app.theme.appColorScheme
import com.akagames.app.theme.currentLook
import com.akagames.app.theme.family
import com.akagames.app.theme.styleBackdrop
import com.akagames.app.theme.stylePanel

private val TileShape = RoundedCornerShape(8.dp)

/** One interface style as a small picture of a panel drawn in that style, with its name below. */
@Composable
fun StyleTile(style: InterfaceStyle, colorTheme: ColorTheme, selected: Boolean, onClick: () -> Unit) {
    val dark = LocalDarkTheme.current
    val colors = remember(dark, colorTheme, style) { appColorScheme(dark, colorTheme, style) }
    val look = Look(style, colors, dark)
    val accent = MaterialTheme.colorScheme.primary
    Column(
        Modifier
            .width(112.dp)
            .selectable(selected = selected, role = Role.RadioButton, onClick = onClick)
            .testTag("style_${style.name}"),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Box(
            Modifier
                .fillMaxWidth()
                .height(66.dp)
                .clip(TileShape)
                .styleBackdrop(look)
                .border(
                    if (selected) 2.dp else 1.dp,
                    if (selected) accent else MaterialTheme.colorScheme.outlineVariant,
                    TileShape,
                )
                .padding(8.dp),
        ) {
            Column(
                Modifier.fillMaxWidth().height(50.dp).stylePanel(look, RoundedCornerShape(6.dp)).padding(8.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                Box(Modifier.fillMaxWidth(0.6f).height(4.dp).background(colors.onSurface.copy(alpha = 0.75f), CircleShape))
                Box(Modifier.fillMaxWidth(0.4f).height(4.dp).background(colors.onSurface.copy(alpha = 0.45f), CircleShape))
                Spacer(Modifier.height(2.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    Box(Modifier.size(22.dp, 9.dp).background(colors.surfaceContainerHighest, CircleShape))
                    Box(Modifier.size(22.dp, 9.dp).background(colors.primary, CircleShape))
                }
            }
        }
        Row(Modifier.padding(top = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            if (selected) Icon(Icons.Filled.Check, contentDescription = null, tint = accent, modifier = Modifier.size(16.dp))
            Text(
                style.label,
                style = MaterialTheme.typography.labelLarge,
                color = if (selected) accent else MaterialTheme.colorScheme.onSurface,
                textAlign = TextAlign.Center,
            )
        }
    }
}

/** A color theme: its swatch, a check when chosen, and its name. */
@Composable
fun ColorThemeChip(theme: ColorTheme, selected: Boolean, onClick: () -> Unit) {
    val dark = LocalDarkTheme.current
    FilterChip(
        selected = selected,
        onClick = onClick,
        label = { Text(theme.label) },
        leadingIcon = {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(
                    Modifier
                        .size(16.dp)
                        .background(if (theme == ColorTheme.Amoled && dark) Color.Black else theme.primary(dark), CircleShape)
                        .border(2.dp, theme.primary(dark), CircleShape),
                )
                if (selected) {
                    Icon(Icons.Filled.Check, contentDescription = null, modifier = Modifier.padding(start = 4.dp).size(16.dp))
                }
            }
        },
        colors = FilterChipDefaults.filterChipColors(
            selectedContainerColor = MaterialTheme.colorScheme.primaryContainer,
            selectedLabelColor = MaterialTheme.colorScheme.onPrimaryContainer,
            selectedLeadingIconColor = MaterialTheme.colorScheme.onPrimaryContainer,
        ),
        modifier = Modifier.testTag("color_${theme.name}"),
    )
}

/** A font choice, its name written in that font. */
@Composable
fun FontChip(font: AppFont, selected: Boolean, onClick: () -> Unit) {
    ChoiceChip(font.label, selected, onClick, fontFamily = font.family())
}

/** How text looks with the chosen font, size and accent. */
@Composable
fun TextPreview() {
    val look = currentLook()
    Column(
        Modifier
            .fillMaxWidth()
            .padding(horizontal = 12.dp, vertical = 8.dp)
            .stylePanel(look, MaterialTheme.shapes.medium, MaterialTheme.colorScheme.surfaceContainerHigh)
            .padding(14.dp)
            .testTag("text_preview"),
    ) {
        Text("Sample game title", style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.onSurface)
        Text(
            "This is how the game library, menus and settings text will look.",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Text(
            "Accent color",
            style = MaterialTheme.typography.labelLarge,
            color = MaterialTheme.colorScheme.primary,
            modifier = Modifier.padding(top = 4.dp),
        )
    }
}
