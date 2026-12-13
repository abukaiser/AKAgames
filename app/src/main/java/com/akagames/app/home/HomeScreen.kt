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
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Check
import androidx.compose.material3.FilterChip
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.TextButton
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.text.input.ImeAction
import com.akagames.app.GameCategory
import com.akagames.app.filterGames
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
import com.akagames.app.bestText
import com.akagames.app.data.LibraryLayout
import com.akagames.app.theme.LocalDarkTheme
import com.akagames.app.theme.currentLook
import com.akagames.app.theme.stylePanel
import com.akagames.app.ui.AkaIcons
import com.akagames.app.ui.AppLogo
import com.akagames.app.ui.AppMenu

@Composable
fun HomeScreen(onOpenGame: (String) -> Unit, onNavigate: (String) -> Unit) {
    val vm: HomeViewModel = viewModel {
        val c = (this[APPLICATION_KEY] as AkaGamesApplication).container
        HomeViewModel(c.settings, c.records)
    }
    val ui by vm.state.collectAsStateWithLifecycle()
    val recent = GameRegistry.find(ui.recentGameId)
    var query by rememberSaveable { mutableStateOf("") }
    var categoryName by rememberSaveable { mutableStateOf<String?>(null) }
    val category = GameCategory.entries.firstOrNull { it.name == categoryName }
    val games = filterGames(GameRegistry.all, category, query)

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
                    TopBar(onNavigate)
                    if (recent != null) {
                        PlayAgainEntry(recent) { onOpenGame(recent.id) }
                        Spacer(Modifier.size(8.dp))
                    }
                    SearchField(query, onQuery = { query = it })
                    Spacer(Modifier.size(8.dp))
                    CategoryChips(category, onSelect = { categoryName = it?.name })
                    SectionHeader(category?.label ?: "Games", games.size, ui.layout, onToggle = vm::setLayout)
                }
            }
            if (games.isEmpty()) {
                item(span = { GridItemSpan(maxLineSpan) }) {
                    NoGames(query, category, onClear = { query = ""; categoryName = null })
                }
            }
            items(games, key = { it.id }) { game ->
                val best = game.bestText(ui.bests)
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
private fun TopBar(onNavigate: (String) -> Unit) {
    Row(
        Modifier.fillMaxWidth().padding(top = 12.dp, bottom = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        AppLogo(40.dp, Modifier.padding(end = 12.dp))
        Text(
            text = buildTitle(),
            style = MaterialTheme.typography.headlineLarge,
            modifier = Modifier.weight(1f).semantics { heading() },
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        AppMenu(onNavigate)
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
        color = Color.Transparent,
        contentColor = MaterialTheme.colorScheme.onSurface,
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 56.dp)
            .stylePanel(currentLook(), MaterialTheme.shapes.large)
            .testTag("play_again_entry"),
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
private fun SectionHeader(title: String, count: Int, layout: LibraryLayout, onToggle: (LibraryLayout) -> Unit) {
    Row(Modifier.fillMaxWidth().padding(vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(
            title,
            style = MaterialTheme.typography.titleLarge,
            modifier = Modifier.semantics { heading() },
        )
        Text(
            "  $count",
            style = MaterialTheme.typography.titleMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.weight(1f).semantics { contentDescription = if (count == 1) "1 game" else "$count games" },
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
private fun SearchField(query: String, onQuery: (String) -> Unit) {
    val focus = LocalFocusManager.current
    OutlinedTextField(
        value = query,
        onValueChange = onQuery,
        modifier = Modifier.fillMaxWidth().testTag("game_search"),
        placeholder = { Text("Search games") },
        leadingIcon = { Icon(Icons.Filled.Search, contentDescription = null) },
        trailingIcon = if (query.isNotEmpty()) {
            { IconButton(onClick = { onQuery("") }) { Icon(Icons.Filled.Close, contentDescription = "Clear search") } }
        } else null,
        singleLine = true,
        shape = MaterialTheme.shapes.large,
        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
        keyboardActions = KeyboardActions(onSearch = { focus.clearFocus() }),
    )
}

/** "All" and one chip per category; picking one shows only its games. */
@Composable
private fun CategoryChips(selected: GameCategory?, onSelect: (GameCategory?) -> Unit) {
    Row(
        Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).testTag("category_chips"),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        val options = listOf<GameCategory?>(null) + GameCategory.entries
        options.forEach { c ->
            val count = GameRegistry.all.count { c == null || it.category == c }
            FilterChip(
                selected = selected == c,
                onClick = { onSelect(c) },
                label = { Text("${c?.label ?: "All"} ($count)") },
                leadingIcon = if (selected == c) {
                    { Icon(Icons.Filled.Check, contentDescription = null, modifier = Modifier.size(18.dp)) }
                } else null,
                modifier = Modifier.heightIn(min = 48.dp).testTag("category_${c?.name ?: "All"}"),
            )
        }
    }
}

@Composable
private fun NoGames(query: String, category: GameCategory?, onClear: () -> Unit) {
    Column(
        Modifier.fillMaxWidth().padding(vertical = 32.dp).testTag("no_games"),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Icon(Icons.Filled.Search, contentDescription = null, modifier = Modifier.size(40.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
        Spacer(Modifier.size(8.dp))
        Text(
            if (query.isBlank()) "No games in ${category?.label ?: "this category"} yet" else "No games match \"${query.trim()}\"",
            style = MaterialTheme.typography.titleMedium,
        )
        Spacer(Modifier.size(8.dp))
        TextButton(onClick = onClear) { Text("Show all games") }
    }
}

@Composable
private fun GameCard(game: GameDefinition, best: String?, onClick: () -> Unit) {
    val accent = game.accent.resolve(LocalDarkTheme.current)
    Card(
        onClick = onClick,
        shape = MaterialTheme.shapes.large,
        colors = CardDefaults.cardColors(containerColor = Color.Transparent, contentColor = MaterialTheme.colorScheme.onSurface),
        modifier = Modifier.fillMaxWidth().stylePanel(currentLook(), MaterialTheme.shapes.large).testTag("game_card_${game.id}").semantics { role = Role.Button },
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
        colors = CardDefaults.cardColors(containerColor = Color.Transparent, contentColor = MaterialTheme.colorScheme.onSurface),
        modifier = Modifier.fillMaxWidth().stylePanel(currentLook(), MaterialTheme.shapes.large).testTag("game_row_${game.id}").semantics { role = Role.Button },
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
