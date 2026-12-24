package com.akagames.app.settings

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.automirrored.filled.ViewList
import androidx.compose.material.icons.filled.Animation
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.ColorLens
import androidx.compose.material.icons.filled.FontDownload
import androidx.compose.material.icons.filled.FormatSize
import androidx.compose.material.icons.filled.DarkMode
import androidx.compose.material.icons.filled.DeleteForever
import androidx.compose.material.icons.filled.EmojiEvents
import androidx.compose.material.icons.filled.ExitToApp
import androidx.compose.material.icons.filled.GridView
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.LightMode
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Palette
import androidx.compose.material.icons.filled.PhoneAndroid
import androidx.compose.material.icons.filled.SportsEsports
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.Autorenew
import androidx.compose.material.icons.filled.SystemUpdate
import androidx.compose.material.icons.filled.Tag
import androidx.compose.material.icons.filled.Update
import androidx.compose.material.icons.filled.Vibration
import androidx.compose.material.icons.filled.ViewModule
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.akagames.app.BuildConfig
import com.akagames.app.GameDefinition
import com.akagames.app.GameRegistry
import com.akagames.app.bestText
import com.akagames.app.data.AppSettings
import com.akagames.app.data.LibraryLayout
import com.akagames.app.data.ThemeMode
import com.akagames.app.about.DeveloperAvatar
import com.akagames.app.theme.AppFont
import com.akagames.app.theme.ColorTheme
import com.akagames.app.theme.FontSizes
import com.akagames.app.theme.InterfaceStyle
import com.akagames.app.theme.LocalDarkTheme
import com.akagames.app.theme.currentLook
import com.akagames.app.theme.stylePanel
import com.akagames.app.ui.AppLogo
import com.akagames.app.ui.MenuRoutes
import com.akagames.app.ui.SettingsSection
import com.akagames.app.ui.appContainer
import com.akagames.app.ui.updates.SendAppDialog
import com.akagames.app.ui.updates.UpdateDialog
import com.akagames.app.ui.updates.UpdateState
import com.akagames.app.ui.updates.UpdateViewModel
import com.akagames.app.ui.updates.VersionHistoryDialog
import com.akagames.app.ui.updates.updateRowText
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

/** Credit details, shown in Settings and on the About page. */
object DeveloperInfo {
    const val NAME = "Abu Kaiser"
    const val EMAIL = "abukaiser@gmail.com"
}

/**
 * Settings, grouped into categories with an accent badge and their rows on one card.
 * Opened from the ⋮ menu, [section] (a [SettingsSection] key) is scrolled into view.
 */
@Composable
fun SettingsScreen(
    onBack: () -> Unit,
    onRoute: (String) -> Unit = {},
    /** In-app updates; activity-scoped, created in MainActivity. Null hides the update rows. */
    updates: UpdateViewModel? = null,
    section: String? = null,
) {
    val container = appContainer()
    val store = container.settings
    val settings by store.settings.collectAsStateWithLifecycle(initialValue = AppSettings())
    val bests by container.records.bests.collectAsStateWithLifecycle(initialValue = emptyMap())
    val scope = rememberCoroutineScope()
    val snackbar = remember { SnackbarHostState() }
    var confirmReset by rememberSaveable { mutableStateOf(false) }
    var resetDone by rememberSaveable { mutableStateOf(false) }

    val updateState by (updates?.state ?: remember { MutableStateFlow<UpdateState>(UpdateState.Idle) })
        .collectAsStateWithLifecycle()
    var activeGamesOpen by remember { mutableStateOf(false) }
    var updateDialog by rememberSaveable { mutableStateOf<String?>(null) }
    if (updates != null) {
        when (updateDialog) {
            "check" -> UpdateDialog(updates) { updateDialog = null }
            "history" -> VersionHistoryDialog(updates) { updateDialog = null }
            "send" -> SendAppDialog(updates) { updateDialog = null }
        }
    }

    BackHandler(onBack = onBack)

    // Opened from the ⋮ menu at a category: jump to it once the list has been built.
    val listState = rememberLazyListState()
    LaunchedEffect(section) {
        val index = SettingsSection.ORDER.indexOf(section.orEmpty())
        if (index <= 0) return@LaunchedEffect
        snapshotFlow { listState.layoutInfo.totalItemsCount }.first { it > index }
        listState.scrollToItem(index)
    }

    Box(Modifier.fillMaxSize()) {
        Column(Modifier.fillMaxSize()) {
            Row(
                Modifier
                    .fillMaxWidth()
                    .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Top + WindowInsetsSides.Horizontal))
                    .defaultMinSize(minHeight = 64.dp)
                    .padding(horizontal = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back") }
                Text(
                    "Settings",
                    style = MaterialTheme.typography.titleLarge,
                    modifier = Modifier.padding(start = 4.dp).semantics { heading() },
                )
            }
            val bottom = WindowInsets.safeDrawing.only(WindowInsetsSides.Bottom).asPaddingValues().calculateBottomPadding()
            LazyColumn(
                Modifier.weight(1f).fillMaxWidth().testTag("settings_list"),
                state = listState,
                contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 32.dp + bottom),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                item { Box(Modifier.widthIn(max = 640.dp)) { AboutCard { onRoute(MenuRoutes.ABOUT) } } }
                item {
                    Box(Modifier.widthIn(max = 640.dp)) {
                        SettingsCategory(Icons.Filled.Palette, "Appearance") {
                            ChoiceBlock(Icons.Filled.DarkMode, "Light or dark", "Follow system matches your phone's setting") {
                                listOf(
                                    Triple(ThemeMode.Light, "Light mode", Icons.Filled.LightMode),
                                    Triple(ThemeMode.Dark, "Dark mode", Icons.Filled.DarkMode),
                                    Triple(ThemeMode.System, "Follow system", Icons.Filled.PhoneAndroid),
                                ).forEach { (mode, label, icon) ->
                                    ChoiceChip(label, settings.themeMode == mode, { scope.launch { store.setThemeMode(mode) } }, icon)
                                }
                            }
                            RowDivider()
                            val style = settings.interfaceStyle
                            ChoiceBlock(Icons.Filled.AutoAwesome, "Interface style", "${style.label}: ${style.blurb}") {
                                InterfaceStyle.entries.forEach { option ->
                                    StyleTile(option, settings.colorTheme, style == option) {
                                        scope.launch { store.setInterfaceStyle(option) }
                                    }
                                }
                            }
                            RowDivider()
                            ChoiceBlock(Icons.Filled.ColorLens, "Color theme", "Accent colors for menus, buttons and highlights") {
                                ColorTheme.entries.forEach { theme ->
                                    ColorThemeChip(theme, settings.colorTheme == theme) { scope.launch { store.setColorTheme(theme) } }
                                }
                            }
                            RowDivider()
                            ChoiceBlock(Icons.Filled.FontDownload, "Font") {
                                AppFont.entries.forEach { font ->
                                    FontChip(font, settings.font == font) { scope.launch { store.setFont(font) } }
                                }
                            }
                            RowDivider()
                            ChoiceBlock(Icons.Filled.FormatSize, "Font size", "Adds to your phone's own text size") {
                                FontSizes.STEPS.forEach { percent ->
                                    ChoiceChip("$percent%", settings.fontSize == percent, { scope.launch { store.setFontSize(percent) } })
                                }
                            }
                            TextPreview()
                            RowDivider()
                            SwitchRow(
                                Icons.Filled.Animation, "Reduce animations",
                                "Show results and moves without motion effects",
                                settings.reduceMotion, { on -> scope.launch { store.setReduceMotion(on) } },
                            )
                        }
                    }
                }
                item {
                    Box(Modifier.widthIn(max = 640.dp)) {
                        SettingsCategory(Icons.Filled.SportsEsports, "Games") {
                            NavRow(Icons.Filled.Lock, "Active Games", "Choose which games can be played. Needs a password.") {
                                activeGamesOpen = true
                            }
                            RowDivider()
                            ChoiceBlock(
                                Icons.Filled.ViewModule,
                                "Default layout",
                                "How the game library is shown. You can also switch it from the library's top bar.",
                            ) {
                                ChoiceChip("Grid view", settings.libraryLayout == LibraryLayout.Grid, {
                                    scope.launch { store.setLibraryLayout(LibraryLayout.Grid) }
                                }, Icons.Filled.GridView)
                                ChoiceChip("List view", settings.libraryLayout == LibraryLayout.List, {
                                    scope.launch { store.setLibraryLayout(LibraryLayout.List) }
                                }, Icons.AutoMirrored.Filled.ViewList)
                            }
                            RowDivider()
                            SwitchRow(
                                Icons.Filled.Vibration, "Vibration",
                                "A light tap when you touch the board and a buzz when a round ends",
                                settings.haptics, { on -> scope.launch { store.setHaptics(on) } },
                            )
                            RowDivider()
                            SwitchRow(
                                Icons.Filled.ExitToApp, "Confirm before leaving a round",
                                "Ask before Back or Restart ends a game in progress",
                                settings.confirmLeave, { on -> scope.launch { store.setConfirmLeave(on) } },
                            )
                        }
                    }
                }
                item {
                    Box(Modifier.widthIn(max = 640.dp)) {
                        SettingsCategory(Icons.Filled.EmojiEvents, "Game records") {
                            GameRegistry.all.forEach { game ->
                                RecordRow(game, game.bestText(bests))
                                RowDivider()
                            }
                            NavRow(
                                Icons.Filled.DeleteForever,
                                "Reset game records",
                                if (resetDone) "Game records cleared." else "Clears personal bests and the recent game",
                                tint = MaterialTheme.colorScheme.error,
                                titleColor = MaterialTheme.colorScheme.error,
                            ) { confirmReset = true }
                        }
                    }
                }
                item {
                    Box(Modifier.widthIn(max = 640.dp)) {
                        if (updates != null) {
                            SettingsCategory(Icons.Filled.SystemUpdate, "Updates") {
                                NavRow(Icons.Filled.Update, "Check for updates", updateRowText(updateState)) {
                                    updates.check()
                                    updateDialog = "check"
                                }
                                RowDivider()
                                SwitchRow(
                                    Icons.Filled.Autorenew, "Check automatically",
                                    "When AKAgames opens, ask GitHub (github.com) if there is a new version. The games themselves never use the internet.",
                                    settings.autoUpdateCheck, { on -> scope.launch { store.setAutoUpdateCheck(on) } },
                                )
                                RowDivider()
                                NavRow(Icons.Filled.History, "Version history", "What changed in each version") {
                                    updateDialog = "history"
                                }
                                RowDivider()
                                NavRow(Icons.Filled.Share, "Send the App", "Share a download link by WhatsApp, e-mail and more") {
                                    updateDialog = "send"
                                }
                            }
                        }
                    }
                }
                item {
                    Box(Modifier.widthIn(max = 640.dp)) {
                        SettingsCategory(Icons.Filled.Info, "About") {
                            NavRow(
                                Icons.Filled.Info,
                                "About AKAgames & the developer",
                                "Games, privacy and how to contact the developer",
                            ) { onRoute(MenuRoutes.ABOUT) }
                            RowDivider()
                            NavRow(Icons.Filled.Tag, "Version", "${BuildConfig.VERSION_NAME} (${BuildConfig.VERSION_CODE})", onClick = null)
                        }
                    }
                }
            }
        }
        SnackbarHost(
            snackbar,
            Modifier.align(Alignment.BottomCenter).windowInsetsPadding(WindowInsets.safeDrawing),
        )
    }

    if (activeGamesOpen) {
        ActiveGamesDialog(
            active = settings.activeGames,
            onDone = { ids ->
                activeGamesOpen = false
                // Not in this screen's scope: the choice must be saved even if Settings closes right after Done.
                container.background.launch { store.setActiveGames(ids) }
            },
            onDismiss = { activeGamesOpen = false },
        )
    }

    if (confirmReset) {
        AlertDialog(
            onDismissRequest = { confirmReset = false },
            title = { Text("Reset game records?") },
            text = { Text("All personal bests will be permanently deleted. Your settings won't change.") },
            confirmButton = {
                TextButton(onClick = {
                    confirmReset = false
                    scope.launch {
                        container.records.clearAll()
                        resetDone = true
                        snackbar.showSnackbar("Game records cleared.")
                    }
                }) { Text("Reset", color = MaterialTheme.colorScheme.error) }
            },
            dismissButton = { TextButton(onClick = { confirmReset = false }) { Text("Cancel") } },
        )
    }
}

/** One game's personal best, with its artwork as the icon. */
@Composable
private fun RecordRow(game: GameDefinition, best: String?) {
    val accent = game.accent.resolve(LocalDarkTheme.current)
    val value = when {
        game.record == null -> "No personal best is kept for this game"
        best == null -> "No record yet"
        else -> best
    }
    Row(
        Modifier
            .fillMaxWidth()
            .defaultMinSize(minHeight = 56.dp)
            .semantics(mergeDescendants = true) {}
            .padding(horizontal = 12.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Image(
            painterResource(game.artwork),
            contentDescription = null,
            modifier = Modifier.size(30.dp).clip(RoundedCornerShape(8.dp)).background(accent.copy(alpha = 0.16f)),
        )
        Column(Modifier.weight(1f).padding(start = 12.dp)) {
            Text(game.title, style = MaterialTheme.typography.bodyLarge)
            Text(
                value,
                style = MaterialTheme.typography.labelMedium,
                color = if (best != null) accent else MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

/** The card at the top: the developer's photo, the app logo, version and what the About page has. */
@Composable
private fun AboutCard(onClick: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    val shape = MaterialTheme.shapes.large
    val look = currentLook()
    Row(
        Modifier
            .padding(top = 8.dp)
            .fillMaxWidth()
            .stylePanel(look, shape)
            .clip(shape)
            .background(
                Brush.linearGradient(listOf(colors.primary.copy(alpha = 0.22f), colors.secondary.copy(alpha = 0.16f))),
            )
            .border(1.dp, colors.primary.copy(alpha = 0.35f), shape)
            .clickable(onClickLabel = "About AKAgames & the developer", onClick = onClick)
            .padding(14.dp)
            .testTag("about_card"),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        DeveloperAvatar(64.dp)
        Column(Modifier.weight(1f).padding(start = 14.dp, end = 6.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                AppLogo(22.dp, Modifier.padding(end = 8.dp))
                Text(
                    "About AKAgames & the developer",
                    style = MaterialTheme.typography.titleMedium,
                    color = colors.onSurface,
                    modifier = Modifier.weight(1f, fill = false),
                )
            }
            Text(
                "Version ${BuildConfig.VERSION_NAME} • Developed by: ${DeveloperInfo.NAME}",
                style = MaterialTheme.typography.bodyMedium,
                color = colors.onSurface.copy(alpha = 0.9f),
                modifier = Modifier.padding(top = 2.dp),
            )
            Text(
                "What the app does, privacy and how to contact the developer",
                style = MaterialTheme.typography.labelMedium,
                color = colors.onSurfaceVariant,
            )
        }
        Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, contentDescription = null, tint = colors.onSurfaceVariant)
    }
}
