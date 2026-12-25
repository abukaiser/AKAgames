package com.akagames.app.games.memory

import com.akagames.app.theme.currentLook
import com.akagames.app.theme.stylePanel
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.akagames.app.GameRegistry
import com.akagames.app.pluralMoves
import com.akagames.app.theme.LocalDarkTheme
import com.akagames.app.theme.LocalReducedMotion
import com.akagames.app.ui.ContinueSavedGame
import com.akagames.app.ui.GameSave
import com.akagames.app.ui.GameScaffold
import com.akagames.app.ui.ResultKind
import com.akagames.app.ui.RoundResult
import com.akagames.app.ui.StatChip
import com.akagames.app.ui.gameViewModel

object MemoryMatchGame {
    const val ID = "memory"

    val rules = listOf(
        "All 16 cards start face down. Tap two cards to turn them over.",
        "If the symbols match, the pair stays face up.",
        "If they don't match, they are shown briefly and then turned back over.",
        "Each pair you try counts as one move. Find all eight pairs in as few moves as you can.",
    )

    @Composable
    fun Screen(onExit: () -> Unit) {
        val vm = gameViewModel { MemoryViewModel(it.records, it.random) }
        val ui by vm.state.collectAsStateWithLifecycle()
        val definition = GameRegistry.find(ID)!!
        val accent = definition.accent.resolve(LocalDarkTheme.current)
        val game = ui.game

        ContinueSavedGame(ID) { vm.resume(it) }
        GameScaffold(
            title = definition.title,
            accent = accent,
            howToPlay = rules,
            roundActive = game.hasStarted && !game.isComplete,
            result = if (game.isComplete) {
                RoundResult(
                    ResultKind.Win,
                    if (ui.newBest) "New best!" else "All pairs found!",
                    "You finished in ${pluralMoves(game.moves)}.",
                )
            } else null,
            onRestart = vm::restart,
            onExit = onExit,
            save = GameSave(ID, auto = true, vm::snapshot),
            hint = if (game.isComplete) null else "Tap two cards to find a matching pair.",
            stats = {
                StatChip("Moves", game.moves.toString(), accent)
                StatChip("Pairs", "${game.pairsFound}/${game.totalPairs}", accent)
            },
        ) { side ->
            Board(game, accent, side, vm::onCardTapped)
        }
    }
}

@Composable
private fun Board(game: MemoryState, accent: Color, side: Dp, onTap: (Int) -> Unit) {
    Column(Modifier.size(side).testTag("memory_board"), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        for (row in 0 until 4) {
            Row(Modifier.weight(1f), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                for (col in 0 until 4) {
                    val index = row * 4 + col
                    CardTile(
                        index = index,
                        card = game.cards[index],
                        enabled = !game.locked && !game.isComplete,
                        accent = accent,
                        modifier = Modifier.weight(1f).fillMaxSize(),
                        onTap = { onTap(index) },
                    )
                }
            }
        }
    }
}

@Composable
private fun CardTile(index: Int, card: MemoryCard, enabled: Boolean, accent: Color, modifier: Modifier, onTap: () -> Unit) {
    val reduced = LocalReducedMotion.current
    val rotation by animateFloatAsState(
        targetValue = if (card.faceUp || card.matched) 180f else 0f,
        animationSpec = if (reduced) snap() else tween(260),
        label = "flip",
    )
    val symbol = MemorySymbol.of(card.symbol)
    val showingFace = rotation > 90f
    val description = "Card ${index + 1}, " + when {
        card.matched -> "${symbol.label}, matched"
        card.faceUp -> symbol.label
        else -> "face down"
    }
    val colors = MaterialTheme.colorScheme
    val look = currentLook()
    Surface(
        onClick = onTap,
        enabled = enabled && !card.faceUp && !card.matched,
        shape = MaterialTheme.shapes.small,
        color = Color.Transparent,
        contentColor = colors.onSurface,
        border = if (card.matched) BorderStroke(2.dp, accent) else null,
        modifier = modifier
            .testTag("memory_card_$index")
            .semantics { contentDescription = description }
            .graphicsLayer {
                rotationY = rotation
                cameraDistance = 12f * density
            }
            .stylePanel(
                look,
                MaterialTheme.shapes.small,
                base = if (showingFace) colors.surfaceContainerHighest else accent.copy(alpha = 0.85f),
                accent = accent,
            ),
    ) {
        Box(
            Modifier
                .fillMaxSize()
                .graphicsLayer { if (showingFace) rotationY = 180f }
                .padding(if (showingFace) 14.dp else 8.dp),
            contentAlignment = Alignment.Center,
        ) {
            if (showingFace) {
                Canvas(Modifier.fillMaxSize().graphicsLayer { alpha = if (card.matched) 0.75f else 1f }) {
                    drawMemorySymbol(symbol)
                }
            } else {
                CardBack()
            }
        }
    }
}

@Composable
private fun CardBack() {
    val line = Color.White.copy(alpha = 0.35f)
    Canvas(Modifier.fillMaxSize()) {
        val s = size.minDimension
        val stroke = Stroke(width = s * 0.05f)
        drawRoundRect(line, style = stroke, cornerRadius = androidx.compose.ui.geometry.CornerRadius(s * 0.12f))
        drawCircle(line, radius = s * 0.18f, center = Offset(size.width / 2, size.height / 2), style = stroke)
    }
}
