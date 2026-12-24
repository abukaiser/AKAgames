package com.akagames.app.home

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyGridScope
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.EmojiEvents
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.FavoriteBorder
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.akagames.app.GameDefinition
import com.akagames.app.theme.LocalDarkTheme
import com.akagames.app.theme.currentLook
import com.akagames.app.theme.stylePanel

private val Heart = Color(0xFFFF4D7E)

/**
 * The sheet that slides up when a game is tapped in the library: its artwork, what it is about,
 * the personal best, and buttons to favorite it or play. A [locked] game says so, and Play is disabled.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun GameDetailsSheet(
    game: GameDefinition,
    best: String?,
    favorite: Boolean,
    locked: Boolean,
    onFavorite: () -> Unit,
    onPlay: () -> Unit,
    onDismiss: () -> Unit,
) {
    val accent = game.accent.resolve(LocalDarkTheme.current)
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        dragHandle = null,
        shape = RoundedCornerShape(topStart = 8.dp, topEnd = 8.dp),
        containerColor = MaterialTheme.colorScheme.surfaceContainer,
        contentColor = MaterialTheme.colorScheme.onSurface,
    ) {
        Column(Modifier.verticalScroll(rememberScrollState()).navigationBarsPadding().testTag("game_details")) {
            Box(Modifier.fillMaxWidth().aspectRatio(2f)) {
                Image(
                    painterResource(game.banner),
                    contentDescription = null,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.matchParentSize(),
                )
                IconButton(
                    onClick = onDismiss,
                    modifier = Modifier.align(Alignment.TopEnd).padding(8.dp).clip(CircleShape).background(ArtScrim.copy(alpha = 0.55f)),
                ) {
                    Icon(Icons.Filled.Close, contentDescription = "Close", tint = OnArt)
                }
            }
            Column(Modifier.padding(start = 22.dp, end = 22.dp, top = 18.dp, bottom = 22.dp)) {
                Text(
                    game.title,
                    style = MaterialTheme.typography.headlineSmall.copy(fontWeight = FontWeight.ExtraBold),
                    modifier = Modifier.semantics { heading() },
                )
                Text(
                    game.category.label,
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Spacer(Modifier.size(10.dp))
                Text(game.description, style = MaterialTheme.typography.bodyLarge)
                if (best != null) {
                    Spacer(Modifier.size(12.dp))
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Filled.EmojiEvents, contentDescription = null, tint = accent, modifier = Modifier.size(20.dp))
                        Spacer(Modifier.width(8.dp))
                        Text(best, style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold), color = accent)
                    }
                }
                if (locked) {
                    Spacer(Modifier.size(14.dp))
                    LockedNotice()
                }
                Spacer(Modifier.size(20.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    OutlinedButton(
                        onClick = onFavorite,
                        shape = BoxShape,
                        modifier = Modifier.weight(1f).heightIn(min = 52.dp).testTag("detail_favorite").semantics {
                            stateDescription = if (favorite) "Favorite" else "Not a favorite"
                        },
                    ) {
                        Icon(
                            if (favorite) Icons.Filled.Favorite else Icons.Filled.FavoriteBorder,
                            contentDescription = null,
                            tint = if (favorite) Heart else MaterialTheme.colorScheme.onSurface,
                            modifier = Modifier.size(20.dp),
                        )
                        Spacer(Modifier.width(6.dp))
                        Text(if (favorite) "Saved" else "Favorite", maxLines = 1)
                    }
                    Button(
                        onClick = onPlay,
                        enabled = !locked,
                        shape = BoxShape,
                        modifier = Modifier.weight(1f).heightIn(min = 52.dp).testTag("detail_play"),
                    ) {
                        Icon(if (locked) Icons.Filled.Lock else Icons.Filled.PlayArrow, contentDescription = null, modifier = Modifier.size(20.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Play", maxLines = 1, fontWeight = FontWeight.Bold)
                    }
                }
            }
        }
    }
}

/** Says why Play is disabled. */
@Composable
private fun LockedNotice() {
    val colors = MaterialTheme.colorScheme
    Row(
        Modifier
            .fillMaxWidth()
            .clip(BoxShape)
            .background(colors.onSurface.copy(alpha = 0.08f))
            .padding(horizontal = 14.dp, vertical = 10.dp)
            .semantics(mergeDescendants = true) {}
            .testTag("detail_locked"),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(Icons.Filled.Lock, contentDescription = null, tint = colors.onSurfaceVariant, modifier = Modifier.size(20.dp))
        Spacer(Modifier.width(10.dp))
        Column {
            Text("This game is locked", style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold))
            Text("It can be played once it has been activated.", style = MaterialTheme.typography.bodyMedium, color = colors.onSurfaceVariant)
        }
    }
}

/** The top of the Stats tab: the robot avatar and how many games have a record. */
@Composable
internal fun StatsHeader(withProgress: Int) {
    Row(
        Modifier.fillMaxWidth().padding(top = 4.dp, bottom = 8.dp).testTag("stats_page"),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        RobotAvatar(60.dp)
        Spacer(Modifier.width(14.dp))
        Column {
            Text(
                "My stats",
                style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.ExtraBold),
                modifier = Modifier.semantics { heading() },
            )
            Text(
                when (withProgress) {
                    0 -> "No games with progress yet"
                    1 -> "1 game with progress"
                    else -> "$withProgress games with progress"
                },
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

/** The Stats tab's list: every game with a record, then a way to manage the records in Settings. */
internal fun LazyGridScope.statsItems(
    games: List<Pair<GameDefinition, String>>,
    onGame: (String) -> Unit,
    onManage: () -> Unit,
) {
    if (games.isEmpty()) {
        item(span = { GridItemSpan(maxLineSpan) }) {
            Column(
                Modifier.fillMaxWidth().padding(vertical = 28.dp).testTag("no_stats"),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Icon(Icons.Filled.EmojiEvents, contentDescription = null, modifier = Modifier.size(40.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
                Spacer(Modifier.size(8.dp))
                Text("No records yet", style = MaterialTheme.typography.titleMedium)
                Text(
                    "Play a game and your best results show up here.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
    items(games, key = { "stat_" + it.first.id }, span = { GridItemSpan(maxLineSpan) }) { (game, best) ->
        StatRow(game, best) { onGame(game.id) }
    }
    item(span = { GridItemSpan(maxLineSpan) }) {
        Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
            TextButton(onClick = onManage, modifier = Modifier.testTag("stats_manage")) { Text("Manage game records") }
        }
    }
}

@Composable
private fun StatRow(game: GameDefinition, best: String, onClick: () -> Unit) {
    val shape = BoxShape
    val accent = game.accent.resolve(LocalDarkTheme.current)
    Row(
        Modifier
            .fillMaxWidth()
            .stylePanel(currentLook(), shape)
            .clip(shape)
            .clickable(role = Role.Button, onClickLabel = "Show ${game.title}", onClick = onClick)
            .testTag("stat_${game.id}")
            .padding(10.dp),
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
            Text(best, style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.SemiBold), color = accent)
        }
    }
}
