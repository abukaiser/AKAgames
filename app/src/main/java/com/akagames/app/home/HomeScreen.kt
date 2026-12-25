package com.akagames.app.home

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.interaction.collectIsDraggedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.TextAutoSize
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.BarChart
import androidx.compose.material.icons.filled.Brush
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.FavoriteBorder
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.SmartToy
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.ViewModelProvider.AndroidViewModelFactory.Companion.APPLICATION_KEY
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.akagames.app.AkaGamesApplication
import com.akagames.app.GameCategory
import com.akagames.app.GameDefinition
import com.akagames.app.GameRegistry
import com.akagames.app.bestText
import com.akagames.app.data.LibraryLayout
import com.akagames.app.filterGames
import com.akagames.app.theme.LocalDarkTheme
import com.akagames.app.theme.LocalReducedMotion
import com.akagames.app.theme.currentLook
import com.akagames.app.theme.stylePanel
import com.akagames.app.ui.AkaIcons
import com.akagames.app.ui.AppLogo
import com.akagames.app.ui.AppMenu
import com.akagames.app.ui.LocalAppSettings
import com.akagames.app.ui.SettingsSection
import kotlinx.coroutines.delay

/** The home tabs shown on this screen; Themes opens Settings › Appearance. */
private enum class HomeTab { Home, Favorites, Stats }

/** Games shown in the carousel after the one played last, in this order. */
private val FEATURED = listOf("racer", "moto", "hazari", "skypatrol", "spades")
private const val CAROUSEL_SIZE = 3

/** Text and scrims drawn over the painted artwork, which is colourful in light and dark themes alike. */
internal val OnArt = Color.White

/** Every box on the home screen (cards, banners, buttons, the bottom bar) has 8dp corners. */
internal val BoxShape = RoundedCornerShape(8.dp)
internal val ArtScrim = Color(0xFF0B1026)

/** The gray that replaces a game's accent on the carousel button while the game is locked. */
private val LockedPill = Color(0xFFB4B9C6)

@Composable
fun HomeScreen(onOpenGame: (String) -> Unit, onNavigate: (String) -> Unit) {
    val vm: HomeViewModel = viewModel {
        val c = (this[APPLICATION_KEY] as AkaGamesApplication).container
        HomeViewModel(c.settings, c.records)
    }
    val ui by vm.state.collectAsStateWithLifecycle()
    val activeGames = LocalAppSettings.current.activeGames
    var query by rememberSaveable { mutableStateOf("") }
    var searchOpen by rememberSaveable { mutableStateOf(false) }
    var categoryName by rememberSaveable { mutableStateOf<String?>(null) }
    var tabName by rememberSaveable { mutableStateOf(HomeTab.Home.name) }
    // The game whose details sheet is open, if any.
    var detailsId by rememberSaveable { mutableStateOf<String?>(null) }
    val tab = HomeTab.valueOf(tabName)
    val category = GameCategory.entries.firstOrNull { it.name == categoryName }
    val pool = if (tab == HomeTab.Favorites) GameRegistry.all.filter { it.id in ui.favorites } else GameRegistry.all
    val games = filterGames(pool, category, query)
    val closeSearch = { query = ""; searchOpen = false }
    val showTab: (HomeTab) -> Unit = { closeSearch(); categoryName = null; tabName = it.name }
    // Back undoes what was opened here, a step at a time, before it leaves the app.
    BackHandler(enabled = searchOpen || tab != HomeTab.Home) { if (searchOpen) closeSearch() else showTab(HomeTab.Home) }
    val featured = remember(ui.recentGameId) { featuredGames(ui.recentGameId) }

    Column(Modifier.fillMaxSize()) {
        BoxWithConstraints(Modifier.weight(1f).fillMaxWidth()) {
            // Two columns when each tile gets at least ~170dp at the current font scale, otherwise one.
            val fontScale = LocalDensity.current.fontScale.coerceAtLeast(1f)
            val twoColumns = maxWidth >= (170.dp * fontScale) * 2 + 48.dp
            val wide = maxWidth >= 600.dp
            val columns = when (ui.layout) {
                LibraryLayout.Grid -> if (twoColumns) (if (maxWidth >= 840.dp) 3 else 2) else 1
                LibraryLayout.List, LibraryLayout.Banner -> if (wide) 2 else 1
            }
            val insets = WindowInsets.safeDrawing

            LazyVerticalGrid(
                columns = GridCells.Fixed(columns),
                modifier = Modifier.fillMaxSize().testTag("game_library"),
                contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 16.dp),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                item(span = { GridItemSpan(maxLineSpan) }) {
                    Column(Modifier.windowInsetsPadding(insets.only(WindowInsetsSides.Top + WindowInsetsSides.Horizontal))) {
                        if (searchOpen) {
                            SearchBar(query, onQuery = { query = it }, onClose = closeSearch, onNavigate = onNavigate)
                        } else {
                            TopBar(
                                onSearch = {
                                    // Search covers every game (or every favorite), whatever category was picked.
                                    if (tab == HomeTab.Stats) tabName = HomeTab.Home.name
                                    categoryName = null
                                    searchOpen = true
                                },
                                onAvatar = { showTab(HomeTab.Stats) },
                                onNavigate = onNavigate,
                            )
                        }
                        if (tab == HomeTab.Stats) {
                            StatsHeader(GameRegistry.all.count { it.bestText(ui.bests) != null })
                        } else {
                            if (tab == HomeTab.Home && !searchOpen) {
                                HeroCarousel(featured, ui.recentGameId, activeGames, onPlay = onOpenGame, onLocked = { detailsId = it })
                                Spacer(Modifier.size(16.dp))
                                CategoryChips(category, onSelect = { categoryName = it?.name })
                                Spacer(Modifier.size(8.dp))
                            }
                            SectionHeader(
                                title = when {
                                    searchOpen -> "Search results"
                                    tab == HomeTab.Favorites -> "Favorites"
                                    category != null -> category.label
                                    else -> "All games"
                                },
                                count = games.size,
                                layout = ui.layout,
                                onLayout = vm::setLayout,
                            )
                        }
                    }
                }
                if (tab == HomeTab.Stats) {
                    statsItems(
                        games = GameRegistry.all.mapNotNull { g -> g.bestText(ui.bests)?.let { g to it } },
                        onGame = { detailsId = it },
                        onManage = { onNavigate(SettingsSection.route(SettingsSection.RECORDS)) },
                    )
                } else if (games.isEmpty()) {
                    item(span = { GridItemSpan(maxLineSpan) }) {
                        if (tab == HomeTab.Favorites && ui.favorites.isEmpty()) {
                            NoFavorites(onBrowse = { showTab(HomeTab.Home) })
                        } else {
                            NoGames(query, category, onClear = { query = ""; categoryName = null })
                        }
                    }
                }
                if (tab != HomeTab.Stats) items(games, key = { it.id }) { game ->
                    val best = game.bestText(ui.bests)
                    val favorite = game.id in ui.favorites
                    val onFavorite = { vm.toggleFavorite(game.id) }
                    val onDetails = { detailsId = game.id }
                    when (ui.layout) {
                        LibraryLayout.Grid -> GameTile(game, best, favorite, columns == 1, onFavorite, onDetails)
                        LibraryLayout.List -> GameRow(game, best, favorite, onFavorite, onDetails)
                        LibraryLayout.Banner -> GameBanner(game, best, favorite, onFavorite, onDetails)
                    }
                }
            }
        }
        BottomNav(
            tab = tab,
            onTab = showTab,
            onNavigate = onNavigate,
            modifier = Modifier
                .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Bottom + WindowInsetsSides.Horizontal))
                .padding(start = 16.dp, end = 16.dp, bottom = 12.dp, top = 4.dp),
        )
    }

    GameRegistry.find(detailsId)?.let { game ->
        GameDetailsSheet(
            game = game,
            best = game.bestText(ui.bests),
            favorite = game.id in ui.favorites,
            locked = game.id !in activeGames,
            onFavorite = { vm.toggleFavorite(game.id) },
            onPlay = { detailsId = null; onOpenGame(game.id) },
            onDismiss = { detailsId = null },
        )
    }
}

/** The game played last first (if any), then the featured games, [CAROUSEL_SIZE] in all. */
private fun featuredGames(recentId: String?): List<GameDefinition> {
    val ids = (listOfNotNull(recentId) + FEATURED).distinct()
    return ids.mapNotNull { GameRegistry.find(it) }.take(CAROUSEL_SIZE)
}

@Composable
private fun TopBar(onSearch: () -> Unit, onAvatar: () -> Unit, onNavigate: (String) -> Unit) {
    Row(
        Modifier.fillMaxWidth().padding(top = 12.dp, bottom = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        AppLogo(40.dp, Modifier.padding(end = 8.dp))
        // The whole name always shows: on a narrow screen or with large text it gets smaller instead of cut off.
        val titleStyle = MaterialTheme.typography.headlineMedium.copy(fontWeight = FontWeight.ExtraBold, color = MaterialTheme.colorScheme.onBackground)
        BasicText(
            text = buildTitle(),
            style = titleStyle,
            modifier = Modifier.weight(1f).semantics { heading() },
            maxLines = 1,
            autoSize = TextAutoSize.StepBased(minFontSize = 12.sp, maxFontSize = titleStyle.fontSize, stepSize = 0.5.sp),
        )
        IconButton(onClick = onSearch, modifier = Modifier.testTag("search_toggle")) {
            Icon(Icons.Filled.Search, contentDescription = "Search games", modifier = Modifier.size(28.dp))
        }
        Box(
            Modifier
                .size(48.dp)
                .clip(CircleShape)
                .clickable(role = Role.Button, onClick = onAvatar)
                .semantics { contentDescription = "My stats" }
                .testTag("avatar"),
            contentAlignment = Alignment.Center,
        ) { RobotAvatar(42.dp) }
        AppMenu(onNavigate)
    }
}

/** While searching, the search box takes the place of the logo and title; the ⋮ menu stays. */
@Composable
private fun SearchBar(query: String, onQuery: (String) -> Unit, onClose: () -> Unit, onNavigate: (String) -> Unit) {
    Row(
        Modifier.fillMaxWidth().padding(top = 8.dp, bottom = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        SearchField(query, onQuery, Modifier.weight(1f))
        IconButton(onClick = onClose, modifier = Modifier.testTag("search_close")) {
            Icon(Icons.Filled.Close, contentDescription = "Close search", modifier = Modifier.size(28.dp))
        }
        AppMenu(onNavigate)
    }
}

/** The round robot avatar, [size] across. */
@Composable
internal fun RobotAvatar(size: androidx.compose.ui.unit.Dp) {
    val colors = MaterialTheme.colorScheme
    Box(
        Modifier
            .size(size)
            .clip(CircleShape)
            .background(Brush.linearGradient(listOf(colors.secondary, colors.primary)))
            .border(BorderStroke(2.dp, colors.onBackground.copy(alpha = 0.15f)), CircleShape),
        contentAlignment = Alignment.Center,
    ) {
        Box(
            Modifier.size(size * 0.76f).clip(CircleShape).background(Color(0xFFF4F6FF)),
            contentAlignment = Alignment.Center,
        ) {
            Icon(Icons.Filled.SmartToy, contentDescription = null, tint = Color(0xFF3B2A8F), modifier = Modifier.size(size * 0.52f))
        }
    }
}

@Composable
private fun buildTitle() = buildAnnotatedString {
    val colors = MaterialTheme.colorScheme
    pushStyle(SpanStyle(color = colors.primary))
    append("AKA")
    pop()
    pushStyle(SpanStyle(color = colors.onBackground))
    append("games")
    pop()
}

/**
 * Big swipeable banners: the game played last ("Play again") and a few featured games. Tapping one
 * plays it, or calls [onLocked] if it isn't among [activeGames].
 */
@Composable
private fun HeroCarousel(
    games: List<GameDefinition>,
    recentId: String?,
    activeGames: Set<String>,
    onPlay: (String) -> Unit,
    onLocked: (String) -> Unit,
) {
    if (games.isEmpty()) return
    val pager = rememberPagerState { games.size }
    val reducedMotion = LocalReducedMotion.current
    val swiping by pager.interactionSource.collectIsDraggedAsState()
    // Moves on by itself every few seconds, unless the reader is swiping or prefers less motion. (It
    // waits on the swipe, not on any scrolling: its own would stop it, a frame after it began.)
    LaunchedEffect(pager, reducedMotion, swiping) {
        if (reducedMotion || swiping || games.size < 2) return@LaunchedEffect
        while (true) {
            delay(6_000)
            if (!pager.isScrollInProgress) pager.animateScrollToPage((pager.currentPage + 1) % games.size)
        }
    }
    Column(Modifier.fillMaxWidth().testTag("hero_carousel")) {
        HorizontalPager(
            state = pager,
            pageSpacing = 12.dp,
            modifier = Modifier.fillMaxWidth(),
        ) { page ->
            val game = games[page]
            val locked = game.id !in activeGames
            HeroSlide(game, playAgain = game.id == recentId, locked = locked) { if (locked) onLocked(game.id) else onPlay(game.id) }
        }
        Row(
            Modifier.fillMaxWidth().padding(top = 10.dp),
            horizontalArrangement = Arrangement.Center,
        ) {
            games.indices.forEach { i ->
                val active = i == pager.currentPage
                val width by animateDpAsState(if (active) 18.dp else 7.dp, tween(if (reducedMotion) 0 else 250), label = "dot")
                Box(
                    Modifier
                        .padding(horizontal = 3.dp)
                        .size(width = width, height = 7.dp)
                        .clip(CircleShape)
                        .background(
                            if (active) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.35f),
                        ),
                )
            }
        }
    }
}

@Composable
private fun HeroSlide(game: GameDefinition, playAgain: Boolean, locked: Boolean, onClick: () -> Unit) {
    val shape = BoxShape
    val accent = game.accent.onDark
    BoxWithConstraints(
        Modifier
            .fillMaxWidth()
            .clip(shape)
            .border(BorderStroke(1.dp, Color.White.copy(alpha = 0.14f)), shape)
            .clickable(role = Role.Button, onClickLabel = if (locked) "Show ${game.title}" else "Play ${game.title}", onClick = onClick)
            .testTag(if (playAgain) "play_again_entry" else "hero_${game.id}"),
    ) {
        Image(
            painterResource(game.banner),
            contentDescription = null,
            contentScale = ContentScale.Crop,
            modifier = Modifier.matchParentSize(),
        )
        Box(
            Modifier.matchParentSize().background(
                Brush.horizontalGradient(0f to ArtScrim.copy(alpha = 0.82f), 0.5f to ArtScrim.copy(alpha = 0.35f), 0.8f to Color.Transparent),
            ),
        )
        // About 2:1 like the artwork, but taller when large text needs the room.
        Column(
            Modifier.heightIn(min = maxWidth / 2.1f).fillMaxWidth(0.62f).padding(start = 18.dp, top = 14.dp, bottom = 14.dp),
            verticalArrangement = Arrangement.Center,
        ) {
            if (playAgain) {
                Text(
                    "PLAY AGAIN",
                    style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold, letterSpacing = MaterialTheme.typography.labelMedium.letterSpacing * 2),
                    color = OnArt.copy(alpha = 0.9f),
                )
            }
            Text(
                game.title,
                style = MaterialTheme.typography.headlineMedium.copy(fontWeight = FontWeight.ExtraBold),
                color = OnArt,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            Spacer(Modifier.size(10.dp))
            Row(
                Modifier
                    .clip(BoxShape)
                    .background(if (locked) LockedPill else accent)
                    .padding(start = 12.dp, end = 16.dp, top = 7.dp, bottom = 7.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(if (locked) Icons.Filled.Lock else Icons.Filled.PlayArrow, contentDescription = null, tint = Color(0xFF0A0F1F), modifier = Modifier.size(20.dp))
                Spacer(Modifier.width(4.dp))
                Text(
                    if (locked) "Locked" else "Play now",
                    style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold),
                    color = Color(0xFF0A0F1F),
                    maxLines = 1,
                )
            }
        }
    }
}

@Composable
private fun SectionHeader(title: String, count: Int, layout: LibraryLayout, onLayout: (LibraryLayout) -> Unit) {
    Row(Modifier.fillMaxWidth().padding(vertical = 2.dp), verticalAlignment = Alignment.CenterVertically) {
        Row(Modifier.weight(1f), verticalAlignment = Alignment.CenterVertically) {
            val style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.ExtraBold, color = MaterialTheme.colorScheme.onBackground)
            BasicText(
                title,
                style = style,
                maxLines = 1,
                autoSize = TextAutoSize.StepBased(minFontSize = 12.sp, maxFontSize = style.fontSize, stepSize = 0.5.sp),
                modifier = Modifier.weight(1f, fill = false).semantics { heading() },
            )
            Text(
                "  $count",
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                softWrap = false,
                modifier = Modifier.semantics { contentDescription = if (count == 1) "1 game" else "$count games" },
            )
        }
        LayoutButton(LibraryLayout.Grid, AkaIcons.GridView, "Show as grid", layout, onLayout)
        LayoutButton(LibraryLayout.List, AkaIcons.ViewList, "Show as list", layout, onLayout)
        LayoutButton(LibraryLayout.Banner, AkaIcons.ViewBanners, "Show as banners", layout, onLayout)
    }
}

@Composable
private fun LayoutButton(
    option: LibraryLayout,
    icon: ImageVector,
    label: String,
    current: LibraryLayout,
    onLayout: (LibraryLayout) -> Unit,
) {
    val selected = option == current
    IconButton(
        onClick = { onLayout(option) },
        modifier = Modifier.testTag("layout_${option.name}").semantics {
            this.selected = selected
            stateDescription = if (selected) "Selected" else "Not selected"
        },
    ) {
        Icon(
            icon,
            contentDescription = label,
            tint = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

@Composable
private fun SearchField(query: String, onQuery: (String) -> Unit, modifier: Modifier = Modifier) {
    val focus = LocalFocusManager.current
    val requester = remember { FocusRequester() }
    LaunchedEffect(Unit) { runCatching { requester.requestFocus() } }
    OutlinedTextField(
        value = query,
        onValueChange = onQuery,
        modifier = modifier.fillMaxWidth().focusRequester(requester).testTag("game_search"),
        placeholder = { Text("Search games") },
        leadingIcon = { Icon(Icons.Filled.Search, contentDescription = null) },
        trailingIcon = if (query.isNotEmpty()) {
            { IconButton(onClick = { onQuery("") }) { Icon(Icons.Filled.Close, contentDescription = "Clear search") } }
        } else null,
        singleLine = true,
        shape = BoxShape,
        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
        keyboardActions = KeyboardActions(onSearch = { focus.clearFocus() }),
    )
}

/** "All" and one pill per category; picking one shows only its games. */
@Composable
private fun CategoryChips(selected: GameCategory?, onSelect: (GameCategory?) -> Unit) {
    Row(
        Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).testTag("category_chips"),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        val colors = MaterialTheme.colorScheme
        val options = listOf<GameCategory?>(null) + GameCategory.entries
        options.forEach { c ->
            val isSelected = selected == c
            val count = GameRegistry.all.count { c == null || it.category == c }
            Surface(
                onClick = { onSelect(c) },
                selected = isSelected,
                shape = BoxShape,
                color = if (isSelected) colors.primary else Color.Transparent,
                contentColor = if (isSelected) colors.onPrimary else colors.onSurface,
                border = if (isSelected) null else BorderStroke(1.5.dp, colors.outline.copy(alpha = 0.7f)),
                modifier = Modifier
                    .heightIn(min = 48.dp)
                    .padding(vertical = 4.dp)
                    .testTag("category_${c?.name ?: "All"}")
                    .semantics { contentDescription = "${c?.label ?: "All games"}, $count" },
            ) {
                Box(Modifier.widthIn(min = 72.dp).padding(horizontal = 18.dp, vertical = 9.dp), contentAlignment = Alignment.Center) {
                    Text(
                        c?.shortLabel ?: "All",
                        style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold),
                    )
                }
            }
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
private fun NoFavorites(onBrowse: () -> Unit) {
    Column(
        Modifier.fillMaxWidth().padding(vertical = 32.dp).testTag("no_favorites"),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Icon(Icons.Filled.FavoriteBorder, contentDescription = null, modifier = Modifier.size(40.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
        Spacer(Modifier.size(8.dp))
        Text("No favorites yet", style = MaterialTheme.typography.titleMedium)
        Text(
            "Tap the heart on a game to keep it here.",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Spacer(Modifier.size(8.dp))
        TextButton(onClick = onBrowse) { Text("Browse games") }
    }
}

@Composable
private fun FavoriteButton(game: GameDefinition, favorite: Boolean, tint: Color, onToggle: () -> Unit) {
    IconButton(
        onClick = onToggle,
        modifier = Modifier.testTag("favorite_${game.id}").semantics {
            stateDescription = if (favorite) "Favorite" else "Not a favorite"
        },
    ) {
        Icon(
            if (favorite) Icons.Filled.Favorite else Icons.Filled.FavoriteBorder,
            contentDescription = if (favorite) "Remove ${game.title} from favorites" else "Add ${game.title} to favorites",
            tint = if (favorite) Color(0xFFFF4D7E) else tint,
        )
    }
}

/** A dark pill over the artwork with the personal best. */
@Composable
private fun BestBadge(text: String, modifier: Modifier = Modifier) {
    Text(
        text,
        style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
        color = OnArt,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
        modifier = modifier
            .clip(BoxShape)
            .background(ArtScrim.copy(alpha = 0.7f))
            .padding(horizontal = 10.dp, vertical = 4.dp),
    )
}

/** Common frame for the artwork-led layouts: the picture fills [shape] and is the button. */
@Composable
private fun ArtFrame(
    game: GameDefinition,
    tag: String,
    shape: Shape,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    content: @Composable androidx.compose.foundation.layout.BoxScope.() -> Unit,
) {
    Box(
        modifier
            .fillMaxWidth()
            .clip(shape)
            .border(BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f)), shape)
            .clickable(role = Role.Button, onClickLabel = "Play ${game.title}", onClick = onClick)
            .testTag(tag)
            .semantics { role = Role.Button },
    ) {
        Image(
            painterResource(game.banner),
            contentDescription = null,
            contentScale = ContentScale.Crop,
            modifier = Modifier.matchParentSize(),
        )
        content()
    }
}

/** Grid tile: the artwork with the title and a heart on a dark strip along its bottom. */
@Composable
private fun GameTile(game: GameDefinition, best: String?, favorite: Boolean, single: Boolean, onFavorite: () -> Unit, onClick: () -> Unit) {
    // Near-square side by side; a single column on a narrow screen keeps the artwork's own shape.
    ArtFrame(game, "game_card_${game.id}", BoxShape, onClick, Modifier.aspectRatio(if (single) 1.9f else 1.08f)) {
        if (best != null) BestBadge(best, Modifier.align(Alignment.TopStart).padding(8.dp))
        Row(
            Modifier
                .align(Alignment.BottomCenter)
                .fillMaxWidth()
                .background(ArtScrim.copy(alpha = 0.78f))
                .padding(start = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                game.title,
                style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                color = OnArt,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f),
            )
            FavoriteButton(game, favorite, OnArt, onFavorite)
        }
    }
}

/** List row: a thumbnail, the title and category, and a heart. */
@Composable
private fun GameRow(game: GameDefinition, best: String?, favorite: Boolean, onFavorite: () -> Unit, onClick: () -> Unit) {
    val shape = BoxShape
    val accent = game.accent.resolve(LocalDarkTheme.current)
    Row(
        Modifier
            .fillMaxWidth()
            .stylePanel(currentLook(), shape)
            .clip(shape)
            .clickable(role = Role.Button, onClickLabel = "Play ${game.title}", onClick = onClick)
            .testTag("game_row_${game.id}")
            .padding(start = 10.dp, top = 8.dp, bottom = 8.dp, end = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Image(
            painterResource(game.banner),
            contentDescription = null,
            contentScale = ContentScale.Crop,
            modifier = Modifier.size(width = 78.dp, height = 58.dp).clip(BoxShape),
        )
        Spacer(Modifier.width(14.dp))
        Column(Modifier.weight(1f)) {
            Text(game.title, style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold), maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(game.category.shortLabel, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            if (best != null) {
                Text(best, style = MaterialTheme.typography.labelMedium, color = accent, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
        FavoriteButton(game, favorite, MaterialTheme.colorScheme.onSurfaceVariant, onFavorite)
    }
}

/** Banner: the artwork across the full width, the title in large type over its left side. */
@Composable
private fun GameBanner(game: GameDefinition, best: String?, favorite: Boolean, onFavorite: () -> Unit, onClick: () -> Unit) {
    ArtFrame(game, "game_banner_${game.id}", BoxShape, onClick, Modifier.heightIn(min = 120.dp).aspectRatio(2.9f)) {
        Box(
            Modifier.matchParentSize().background(
                Brush.horizontalGradient(0f to ArtScrim.copy(alpha = 0.7f), 0.45f to ArtScrim.copy(alpha = 0.2f), 0.7f to Color.Transparent),
            ),
        )
        Column(
            Modifier.align(Alignment.CenterStart).fillMaxWidth(0.6f).padding(start = 18.dp, top = 10.dp, bottom = 10.dp),
        ) {
            Text(
                game.title,
                style = MaterialTheme.typography.headlineSmall.copy(fontWeight = FontWeight.ExtraBold),
                color = OnArt,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            if (best != null) {
                Spacer(Modifier.size(6.dp))
                BestBadge(best)
            }
        }
        Box(Modifier.align(Alignment.TopEnd)) { FavoriteButton(game, favorite, OnArt, onFavorite) }
    }
}

/** Home, Favorites, Stats and Themes (Settings › Appearance). */
@Composable
private fun BottomNav(tab: HomeTab, onTab: (HomeTab) -> Unit, onNavigate: (String) -> Unit, modifier: Modifier = Modifier) {
    val shape = BoxShape
    // With very large text the labels would not fit four across, so the bar shows icons only.
    val labels = LocalDensity.current.fontScale <= 1.35f
    Row(
        modifier
            .fillMaxWidth()
            .height(androidx.compose.foundation.layout.IntrinsicSize.Min)
            .heightIn(min = 64.dp)
            .stylePanel(currentLook(), shape)
            .padding(6.dp)
            .testTag("bottom_nav"),
        horizontalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        NavItem("Home", labels, Icons.Filled.Home, tab == HomeTab.Home, "nav_home") { onTab(HomeTab.Home) }
        NavItem("Favorites", labels, Icons.Filled.FavoriteBorder, tab == HomeTab.Favorites, "nav_favorites") { onTab(HomeTab.Favorites) }
        NavItem("Stats", labels, Icons.Filled.BarChart, tab == HomeTab.Stats, "nav_stats") { onTab(HomeTab.Stats) }
        NavItem("Themes", labels, Icons.Filled.Brush, false, "nav_themes") { onNavigate(SettingsSection.route(SettingsSection.APPEARANCE)) }
    }
}

@Composable
private fun androidx.compose.foundation.layout.RowScope.NavItem(
    label: String,
    showLabel: Boolean,
    icon: ImageVector,
    selected: Boolean,
    tag: String,
    onClick: () -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    val tint = if (selected) colors.primary else colors.onSurface
    Column(
        Modifier
            .weight(1f)
            .fillMaxHeight()
            .clip(BoxShape)
            .background(if (selected) colors.primary.copy(alpha = 0.14f) else Color.Transparent)
            .clickable(role = Role.Tab, onClick = onClick)
            .padding(vertical = 6.dp)
            .semantics {
                this.selected = selected
                if (!showLabel) contentDescription = label
            }
            .testTag(tag),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        Icon(icon, contentDescription = null, tint = tint, modifier = Modifier.size(24.dp))
        if (showLabel) Text(
            label,
            style = MaterialTheme.typography.labelMedium.copy(fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium),
            color = tint,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}
