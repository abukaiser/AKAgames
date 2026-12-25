package com.akagames.app.games.tictactoe

import com.akagames.app.theme.currentLook
import com.akagames.app.theme.stylePanel
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.akagames.app.GameRegistry
import com.akagames.app.theme.LocalDarkTheme
import com.akagames.app.theme.LocalReducedMotion
import com.akagames.app.ui.ContinueSavedGame
import com.akagames.app.ui.GameSave
import com.akagames.app.ui.GameScaffold
import com.akagames.app.ui.ResultKind
import com.akagames.app.ui.RoundResult
import com.akagames.app.ui.StatChip
import com.akagames.app.ui.gameViewModel

object TicTacToeGame {
    const val ID = "tictactoe"

    val rules = listOf(
        "Players take turns placing X and O on the 3×3 board. X always goes first.",
        "Get three of your marks in a row — across, down, or diagonally — to win.",
        "If all nine squares fill up with no line, the round is a draw.",
        "Choose Vs Computer (you are X) or Two Players before the first move.",
    )

    @Composable
    fun Screen(onExit: () -> Unit) {
        val vm = gameViewModel { TicTacToeViewModel(it.records, it.random) }
        val ui by vm.state.collectAsStateWithLifecycle()
        val definition = GameRegistry.find(ID)!!
        val accent = definition.accent.resolve(LocalDarkTheme.current)

        ContinueSavedGame(ID) { vm.resume(it) }
        GameScaffold(
            title = definition.title,
            accent = accent,
            howToPlay = rules,
            roundActive = ui.roundActive,
            result = resultFor(ui),
            onRestart = vm::restart,
            onExit = onExit,
            save = GameSave(ID, auto = true, vm::snapshot),
            hint = turnText(ui),
            stats = {
                StatChip("X", if (ui.mode == TicTacToeMode.VsComputer) "You" else "Player 1", accent)
                StatChip("O", if (ui.mode == TicTacToeMode.VsComputer) "CPU" else "Player 2", MaterialTheme.colorScheme.secondary)
            },
            controls = { ModePicker(ui, vm::setMode) },
        ) { side ->
            Board(ui, accent, side, vm::onCellTapped)
        }
    }

    private fun turnText(ui: TicTacToeUiState): String {
        val b = ui.board
        return when {
            b.isOver -> "Round over"
            ui.computerThinking -> "Computer is thinking…"
            ui.mode == TicTacToeMode.VsComputer -> "Your turn — you are X"
            else -> "${b.toMove}'s turn"
        }
    }

    private fun resultFor(ui: TicTacToeUiState): RoundResult? {
        val b = ui.board
        return when {
            b.winner != null && ui.mode == TicTacToeMode.VsComputer ->
                if (b.winner == ui.computerMark) RoundResult(ResultKind.Loss, "Computer wins", "Three O's in a row.")
                else RoundResult(ResultKind.Win, "You win!", "Three X's in a row.")
            b.winner != null -> RoundResult(ResultKind.Win, "${b.winner} wins!", "Three in a row.")
            b.isDraw -> RoundResult(ResultKind.Draw, "It's a draw", "The board is full with no line.")
            else -> null
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun ModePicker(ui: TicTacToeUiState, onMode: (TicTacToeMode) -> Unit) {
    val modes = listOf(TicTacToeMode.VsComputer to "Vs Computer", TicTacToeMode.TwoPlayers to "Two Players")
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
            modes.forEachIndexed { i, (mode, label) ->
                SegmentedButton(
                    selected = ui.mode == mode,
                    onClick = { onMode(mode) },
                    enabled = ui.canChangeMode,
                    shape = SegmentedButtonDefaults.itemShape(i, modes.size, RoundedCornerShape(8.dp)),
                ) { Text(label, maxLines = 1) }
            }
        }
        if (!ui.canChangeMode) {
            Text(
                "Mode can be changed before the first move.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(top = 6.dp),
            )
        }
    }
}

@Composable
private fun Board(ui: TicTacToeUiState, accent: Color, side: Dp, onTap: (Int) -> Unit) {
    Column(
        Modifier.size(side).testTag("ttt_board"),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        for (row in 0 until 3) {
            Row(Modifier.weight(1f), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                for (col in 0 until 3) {
                    val index = row * 3 + col
                    Cell(
                        index = index,
                        mark = ui.board.cells[index],
                        highlighted = index in ui.board.winningLine,
                        enabled = ui.acceptsInput && ui.board.cells[index] == null &&
                            ui.board.toMove != ui.computerMark,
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
private fun Cell(
    index: Int,
    mark: Mark?,
    highlighted: Boolean,
    enabled: Boolean,
    accent: Color,
    modifier: Modifier,
    onTap: () -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    val container by animateColorAsState(
        if (highlighted) accent.copy(alpha = 0.28f) else colors.surfaceContainer,
        label = "cell",
    )
    val row = index / 3 + 1
    val col = index % 3 + 1
    val label = "Row $row, column $col, " + when (mark) {
        null -> "empty"
        else -> mark.name + if (highlighted) ", winning line" else ""
    }
    Surface(
        onClick = onTap,
        enabled = enabled,
        shape = MaterialTheme.shapes.medium,
        color = Color.Transparent,
        contentColor = colors.onSurface,
        border = if (highlighted) BorderStroke(3.dp, accent) else null,
        modifier = modifier
            .aspectRatio(1f)
            .stylePanel(currentLook(), MaterialTheme.shapes.medium, base = container, accent = accent)
            .testTag("ttt_cell_$index")
            .semantics { contentDescription = label },
    ) {
        Box(Modifier.padding(18.dp), contentAlignment = Alignment.Center) {
            if (mark != null) MarkGlyph(mark, if (mark == Mark.X) accent else colors.secondary)
        }
    }
}

/** X is two strokes and O is a ring, so marks stay distinguishable without colour. */
@Composable
private fun MarkGlyph(mark: Mark, color: Color) {
    val reduced = LocalReducedMotion.current
    val progress = remember { Animatable(if (reduced) 1f else 0f) }
    LaunchedEffect(Unit) { if (!reduced) progress.animateTo(1f, tween(180)) }
    Canvas(Modifier.fillMaxSize()) {
        val stroke = size.minDimension * 0.14f
        val p = progress.value
        if (mark == Mark.X) {
            val a = minOf(p * 2f, 1f)
            val b = ((p - 0.5f) * 2f).coerceIn(0f, 1f)
            drawLine(color, Offset.Zero, Offset(size.width * a, size.height * a), stroke, StrokeCap.Round)
            if (b > 0f) drawLine(color, Offset(size.width, 0f), Offset(size.width * (1 - b), size.height * b), stroke, StrokeCap.Round)
        } else {
            val inset = stroke / 2
            drawArc(
                color, -90f, 360f * p, false,
                topLeft = Offset(inset, inset),
                size = androidx.compose.ui.geometry.Size(size.width - stroke, size.height - stroke),
                style = Stroke(stroke, cap = StrokeCap.Round),
            )
        }
    }
}
