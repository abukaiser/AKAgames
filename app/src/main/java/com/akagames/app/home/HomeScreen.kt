package com.akagames.app.home

import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.lifecycle.ViewModelProvider.AndroidViewModelFactory.Companion.APPLICATION_KEY
import com.akagames.app.AkaGamesApplication
import com.akagames.app.GameDefinition
import com.akagames.app.GameRegistry
import com.akagames.app.data.LibraryLayout
import com.akagames.app.theme.LocalDarkTheme
import com.akagames.app.ui.AkaIcons

@Composable
fun HomeScreen(onOpenGame: (String) -> Unit, onOpenSettings: () -> Unit) {
    val vm: HomeViewModel = viewModel {
        val c = (this[APPLICATION_KEY] as AkaGamesApplication).container
        HomeViewModel(c.settings, c.records)
    }
    val ui by vm.state.collectAsStateWithLifecycle()
    val games = GameRegistry.all
    val recent = GameRegistry.find(ui.recentGameId)

    BoxWithConstraints(Modifier.fillMaxSize()) {
        // Two columns when each card gets at least ~170dp at the current font scale, otherwise one.
        val fontScale = LocalDensity.current.fontScale.coerceAtLeast(1f)
        val twoColumns = maxWidth >= (170.dp * fontScale) * 2 + 48.dp
        val columns = if (ui.layout == LibraryLayout.Grid && twoColumns) 2 else 1
        val insets = WindowInsets.safeDrawing

        LazyVerticalGrid(
            columns = GridCells.Fixed(columns),
            modifier = Modifier.fillMaxSize().testTag("game_library"),
            contentPadding = PaddingValues(
                start = 16.dp,
                end = 16.dp,
                bottom = 24.dp + insets.only(WindowInsetsSides.Bottom).asPaddingValues().calculateBottomPadding(),
            ),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            item(span = { GridItemSpan(maxLineSpan) }) {
                Column(Modifier.windowInsetsPadding(insets.only(WindowInsetsSides.Top + WindowInsetsSides.Horizontal))) {
                    TopBar(onOpenSettings)
                    if (recent != null) {
                        PlayAgainEntry(recent) { onOpenGame(recent.id) }
                        Spacer(Modifier.size(8.dp))
                    }
                    SectionHeader(ui.layout, onToggle = vm::setLayout)
                }
            }
            items(games, key = { it.id }) { game ->
                val best = ui.bests[game.id]?.let { value -> game.record?.format?.invoke(value) }
                if (ui.layout == LibraryLayout.Grid) {
                    GameCard(game, best) { onOpenGame(game.id) }
                } else {
                    GameRow(game, best) { onOpenGame(game.id) }
                }
            }
        }
    }
}

@Composable
private fun TopBar(onOpenSettings: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().padding(top = 12.dp, bottom = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = buildTitle(),
            style = MaterialTheme.typography.headlineLarge,
            modifier = Modifier.weight(1f).semantics { heading() },
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        IconButton(onClick = onOpenSettings) {
            Icon(Icons.Filled.Settings, contentDescription = "Settings")
        }
    }
}

@Composable
private fun buildTitle() = androidx.compose.ui.text.buildAnnotatedString {
    val colors = MaterialTheme.colorScheme
    pushStyle(androidx.compose.ui.text.SpanStyle(color = colors.primary))
    append("AKA")
    pop()
    pushStyle(androidx.compose.ui.text.SpanStyle(color = colors.onBackground))
    append("games")
    pop()
}

@Composable
private fun PlayAgainEntry(game: GameDefinition, onClick: () -> Unit) {
    val accent = game.accent.resolve(LocalDarkTheme.current)
    Surface(
        onClick = onClick,
        shape = MaterialTheme.shapes.large,
        color = MaterialTheme.colorScheme.surfaceContainer,
        modifier = Modifier.fillMaxWidth().heightIn(min = 56.dp).testTag("play_again_entry"),
    ) {
        Row(
            Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Image(
                painterResource(game.artwork),
                contentDescription = null,
                modifier = Modifier.size(40.dp).clip(MaterialTheme.shapes.small),
            )
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text("Play again", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Text(game.title, style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            Surface(shape = CircleShape, color = accent, modifier = Modifier.size(40.dp)) {
                Icon(
                    Icons.Filled.PlayArrow,
                    contentDescription = null,
                    tint = com.akagames.app.ui.onAccentColor(),
                    modifier = Modifier.padding(8.dp),
                )
            }
        }
    }
}

@Composable
private fun SectionHeader(layout: LibraryLayout, onToggle: (LibraryLayout) -> Unit) {
    Row(Modifier.fillMaxWidth().padding(vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(
            "Games",
            style = MaterialTheme.typography.titleLarge,
            modifier = Modifier.weight(1f).semantics { heading() },
        )
        val next = if (layout == LibraryLayout.Grid) LibraryLayout.List else LibraryLayout.Grid
        IconButton(
            onClick = { onToggle(next) },
            modifier = Modifier.testTag("layout_toggle").semantics {
                stateDescription = if (layout == LibraryLayout.Grid) "Grid view" else "List view"
            },
        ) {
            Icon(
                if (layout == LibraryLayout.Grid) AkaIcons.ViewList else AkaIcons.GridView,
                contentDescription = if (layout == LibraryLayout.Grid) "Show as list" else "Show as grid",
            )
        }
    }
}

@Composable
private fun GameCard(game: GameDefinition, best: String?, onClick: () -> Unit) {
    val accent = game.accent.resolve(LocalDarkTheme.current)
    Card(
        onClick = onClick,
        shape = MaterialTheme.shapes.large,
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer),
        modifier = Modifier.fillMaxWidth().testTag("game_card_${game.id}").semantics { role = Role.Button },
    ) {
        Column(Modifier.padding(12.dp)) {
            Image(
                painterResource(game.artwork),
                contentDescription = null,
                modifier = Modifier
                    .fillMaxWidth()
                    .aspectRatio(1.5f)
                    .clip(MaterialTheme.shapes.medium),
                contentScale = androidx.compose.ui.layout.ContentScale.Fit,
            )
            Spacer(Modifier.size(10.dp))
            Text(game.title, style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.onSurface)
            Text(
                game.description,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            if (best != null) {
                Spacer(Modifier.size(6.dp))
                BestBadge(best, accent)
            }
        }
    }
}

@Composable
private fun GameRow(game: GameDefinition, best: String?, onClick: () -> Unit) {
    val accent = game.accent.resolve(LocalDarkTheme.current)
    Card(
        onClick = onClick,
        shape = MaterialTheme.shapes.large,
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer),
        modifier = Modifier.fillMaxWidth().testTag("game_row_${game.id}").semantics { role = Role.Button },
    ) {
        Row(Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
            Image(
                painterResource(game.artwork),
                contentDescription = null,
                modifier = Modifier.size(64.dp).clip(MaterialTheme.shapes.medium),
            )
            Spacer(Modifier.width(14.dp))
            Column(Modifier.weight(1f)) {
                Text(game.title, style = MaterialTheme.typography.titleMedium)
                Text(game.description, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                if (best != null) {
                    Spacer(Modifier.size(4.dp))
                    BestBadge(best, accent)
                }
            }
        }
    }
}

@Composable
private fun BestBadge(text: String, accent: Color) {
    Surface(shape = CircleShape, color = accent.copy(alpha = 0.16f)) {
        Text(
            text,
            style = MaterialTheme.typography.labelMedium,
            color = accent,
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
        )
    }
}
