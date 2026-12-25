package com.akagames.app.games.numberslide

import com.akagames.app.theme.currentLook
import com.akagames.app.theme.stylePanel
import androidx.compose.animation.core.animateIntOffsetAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.Spring
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.size
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.akagames.app.GameRegistry
import com.akagames.app.pluralMoves
import com.akagames.app.theme.LocalDarkTheme
import com.akagames.app.theme.LocalReducedMotion
import com.akagames.app.theme.NumberStyle
import com.akagames.app.ui.ContinueSavedGame
import com.akagames.app.ui.GameSave
import com.akagames.app.ui.GameScaffold
import com.akagames.app.ui.ResultKind
import com.akagames.app.ui.RoundResult
import com.akagames.app.ui.StatChip
import com.akagames.app.ui.gameViewModel
import com.akagames.app.ui.onAccentColor
import com.akagames.app.ui.rememberBest

object NumberSlideGame {
    const val ID = "numberslide"

    val rules = listOf(
        "Tiles 1 to 8 are mixed up on a 3×3 board with one empty space.",
        "Tap a tile next to the empty space to slide it into the gap.",
        "Put the tiles in order — 1, 2, 3 across the top — with the gap in the bottom-right corner.",
        "Every board can be solved. Use as few moves as you can.",
    )

    @Composable
    fun Screen(onExit: () -> Unit) {
        val vm = gameViewModel { NumberSlideViewModel(it.records, it.random) }
        val ui by vm.state.collectAsStateWithLifecycle()
        val best by rememberBest(ID)
        val definition = GameRegistry.find(ID)!!
        val accent = definition.accent.resolve(LocalDarkTheme.current)
        val game = ui.game

        ContinueSavedGame(ID) { vm.resume(it) }
        GameScaffold(
            title = definition.title,
            accent = accent,
            howToPlay = rules,
            roundActive = game.moves > 0 && !game.isSolved,
            result = if (game.isSolved) {
                RoundResult(ResultKind.Win, if (ui.newBest) "New best!" else "Solved!", "You finished in ${pluralMoves(game.moves)}.")
            } else null,
            onRestart = vm::restart,
            onExit = onExit,
            save = GameSave(ID, auto = true, vm::snapshot),
            hint = if (game.isSolved) null else "Tap a tile next to the gap to slide it.",
            stats = {
                StatChip("Moves", game.moves.toString(), accent)
                StatChip("Best", best?.toString() ?: "—", MaterialTheme.colorScheme.secondary)
            },
        ) { side ->
            Board(game, accent, side, vm::onTileTapped)
        }
    }
}

@Composable
private fun Board(game: SlideState, accent: Color, side: Dp, onTap: (Int) -> Unit) {
    val gap = 8.dp
    val padding = 8.dp
    val cell = (side - padding * 2 - gap * 2) / 3
    val density = LocalDensity.current
    val reduced = LocalReducedMotion.current
    val look = currentLook()
    Box(
        Modifier
            .size(side)
            .testTag("slide_board")
            .stylePanel(look, MaterialTheme.shapes.large, accent = accent),
    ) {
        for (value in 1..8) key(value) {
            val index = game.tiles.indexOf(value)
            val row = index / 3
            val col = index % 3
            val target = with(density) {
                IntOffset((padding + (cell + gap) * col).roundToPx(), (padding + (cell + gap) * row).roundToPx())
            }
            val offset by animateIntOffsetAsState(
                target,
                animationSpec = if (reduced) snap() else spring(stiffness = Spring.StiffnessMediumLow),
                label = "tile",
            )
            val movable = !game.isSolved && NumberSlideRules.canMove(game.tiles, index)
            val inPlace = game.tiles[value - 1] == value
            Surface(
                onClick = { onTap(index) },
                enabled = movable,
                shape = MaterialTheme.shapes.medium,
                color = Color.Transparent,
                contentColor = onAccentColor(),
                border = if (movable) BorderStroke(3.dp, MaterialTheme.colorScheme.onSurface.copy(alpha = 0.5f)) else null,
                modifier = Modifier
                    .offset { offset }
                    .size(cell)
                    .stylePanel(
                        look,
                        MaterialTheme.shapes.medium,
                        base = if (inPlace) accent else accent.copy(alpha = 0.55f),
                        accent = accent,
                        solid = true,
                    )
                    .testTag("slide_tile_$value")
                    .semantics {
                        contentDescription = "Tile $value, row ${row + 1}, column ${col + 1}" + if (movable) ", can move" else ""
                    },
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Text(
                        value.toString(),
                        style = NumberStyle,
                        // Sized from the tile, so digits always fit regardless of the font scale setting.
                        fontSize = with(density) { (cell * 0.42f).toSp() },
                    )
                }
            }
        }
    }
}
