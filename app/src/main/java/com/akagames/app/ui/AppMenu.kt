package com.akagames.app.ui

import androidx.compose.foundation.Image
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.EmojiEvents
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Palette
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.SportsEsports
import androidx.compose.material.icons.filled.SystemUpdate
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.Dp
import com.akagames.app.R

/** Categories of the Settings screen that the ⋮ menu opens directly (scrolled to). */
object SettingsSection {
    const val APPEARANCE = "appearance"
    const val GAMES = "games"
    const val RECORDS = "records"
    const val UPDATES = "updates"
    const val ABOUT = "about"

    /** In the order the Settings list shows them, after the About card at index 0. */
    val ORDER = listOf("", APPEARANCE, GAMES, RECORDS, UPDATES, ABOUT)

    fun route(section: String? = null): String = "settings?section=${section.orEmpty()}"
}

/** Destinations outside Settings. */
object MenuRoutes {
    const val ABOUT = "about"
}

private data class MenuEntry(val label: String, val icon: ImageVector, val route: String)

private val MENU_ENTRIES = listOf(
    MenuEntry("Settings", Icons.Filled.Settings, SettingsSection.route()),
    MenuEntry("Appearance", Icons.Filled.Palette, SettingsSection.route(SettingsSection.APPEARANCE)),
    MenuEntry("Games", Icons.Filled.SportsEsports, SettingsSection.route(SettingsSection.GAMES)),
    MenuEntry("Game records", Icons.Filled.EmojiEvents, SettingsSection.route(SettingsSection.RECORDS)),
    MenuEntry("Updates", Icons.Filled.SystemUpdate, SettingsSection.route(SettingsSection.UPDATES)),
    MenuEntry("About", Icons.Filled.Info, MenuRoutes.ABOUT),
)

/**
 * The app menu at the top right of the home screen. [onNavigate] opens a route. [trigger] draws the
 * button that opens it (a ⋮ by default) and is given the click handler.
 */
@Composable
fun AppMenu(
    onNavigate: (String) -> Unit,
    trigger: @Composable (open: () -> Unit) -> Unit = { open ->
        IconButton(onClick = open) { Icon(Icons.Filled.MoreVert, contentDescription = "More options") }
    },
) {
    var open by remember { mutableStateOf(false) }
    Box {
        trigger { open = true }
        DropdownMenu(
            expanded = open,
            onDismissRequest = { open = false },
            containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
        ) {
            MENU_ENTRIES.forEachIndexed { i, e ->
                DropdownMenuItem(
                    text = { Text(e.label) },
                    leadingIcon = {
                        Icon(
                            e.icon,
                            contentDescription = null,
                            tint = if (i == 0) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    },
                    onClick = { open = false; onNavigate(e.route) },
                )
                if (i == 0) HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
            }
        }
    }
}

/** The AKAgames logo on its cream tile, as on the launcher icon. */
@Composable
fun AppLogo(size: Dp, modifier: Modifier = Modifier) {
    val shape = RoundedCornerShape(size * 0.22f)
    Image(
        painter = painterResource(R.drawable.akagames_logo),
        contentDescription = null,
        contentScale = ContentScale.Crop,
        modifier = modifier
            .size(size)
            .clip(shape)
            .border(androidx.compose.foundation.BorderStroke(size / 64, MaterialTheme.colorScheme.outlineVariant), shape),
    )
}
