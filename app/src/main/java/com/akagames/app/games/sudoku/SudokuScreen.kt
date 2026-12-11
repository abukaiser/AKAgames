package com.akagames.app.games.sudoku

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Backspace
import androidx.compose.material.icons.filled.EditNote
import androidx.compose.material.icons.filled.Lightbulb
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.text.TextAutoSize
import androidx.compose.material3.Icon
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.akagames.app.GameRegistry
import com.akagames.app.theme.LocalDarkTheme
import com.akagames.app.theme.NumberStyle
import com.akagames.app.ui.GameScaffold
import com.akagames.app.ui.ResultKind
import com.akagames.app.ui.RoundResult
import com.akagames.app.ui.StatChip
import com.akagames.app.ui.gameViewModel
import com.akagames.app.ui.rememberBest

object SudokuGame {
    const val ID = "sudoku"

    /** Each difficulty keeps its own best time. */
    fun recordId(difficulty: SudokuDifficulty) = "${ID}_${difficulty.name.lowercase()}"

    /** "Best: Easy 4:07 · Hard 12:30", listing the difficulties that have a record. */
    fun bestSummary(bests: Map<String, Int>): String? {
        val parts = SudokuDifficulty.entries.mapNotNull { d -> bests[recordId(d)]?.let { "${d.label} ${formatTime(it)}" } }
        return if (parts.isEmpty()) null else "Best: " + parts.joinToString(" · ")
    }

    val rules = listOf(
        "Fill every empty cell with a number from 1 to 9.",
        "Each row, each column and each 3×3 box must contain every number exactly once.",
        "Tap a cell, then a number. Notes turns numbers into small pencil marks.",
        "A wrong number turns red and counts as a mistake. Three mistakes end the round.",
        "Hint fills in a cell for you, up to three times a puzzle. Every puzzle has exactly one solution.",
    )

    @Composable
    fun Screen(onExit: () -> Unit) {
        val vm = gameViewModel { SudokuViewModel(it.records, it.random) }
        val ui by vm.state.collectAsStateWithLifecycle()
        val game = ui.game
        val best by rememberBest(recordId(game.difficulty))
        val definition = GameRegistry.find(ID)!!
        val accent = definition.accent.resolve(LocalDarkTheme.current)

        // The clock stops while the app is in the background.
        LifecycleEventEffect(Lifecycle.Event.ON_PAUSE) { vm.pause() }
        LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { vm.resume() }

        GameScaffold(
            title = definition.title,
            accent = accent,
            howToPlay = rules,
            roundActive = game.inputs > 0 && !game.isOver,
            result = result(ui),
            onRestart = { vm.restart() },
            onExit = onExit,
            onInterrupt = vm::pause,
            hint = when {
                game.isOver -> null
                ui.paused -> "Paused. Tap the board to carry on."
                game.notesMode -> "Notes on: numbers are added as pencil marks."
                game.selected == null -> "Tap a cell, then a number."
                else -> null
            },
            stats = {
                StatChip("Time", formatTime(ui.seconds), accent)
                StatChip("Mistakes", "${game.mistakes}/${SudokuRules.MAX_MISTAKES}", if (game.mistakes > 0) MaterialTheme.colorScheme.error else accent)
                StatChip("Best", best?.let(::formatTime) ?: "—", MaterialTheme.colorScheme.secondary)
            },
            controls = {
                Controls(ui, accent, vm::restart, vm::onDigit, vm::onErase, vm::onToggleNotes, vm::onHint)
            },
        ) { side ->
            Board(game, accent, side, vm::onCellTapped)
        }
    }

    private fun result(ui: SudokuUiState): RoundResult? {
        val g = ui.game
        return when {
            g.isSolved -> RoundResult(
                ResultKind.Win,
                if (ui.newBest) "New best!" else "Solved!",
                "${g.difficulty.label} puzzle in ${formatTime(ui.seconds)}, " +
                    "${plural(g.mistakes, "mistake")} and ${plural(g.hintsUsed, "hint")}.",
            )
            g.isLost -> RoundResult(ResultKind.Loss, "Out of mistakes", "That was ${SudokuRules.MAX_MISTAKES} wrong numbers. Try a new puzzle.")
            else -> null
        }
    }

    private fun plural(n: Int, word: String) = when (n) {
        0 -> "no ${word}s"
        1 -> "1 $word"
        else -> "$n ${word}s"
    }
}

@Composable
private fun Board(game: SudokuState, accent: Color, side: Dp, onTap: (Int) -> Unit) {
    val colors = MaterialTheme.colorScheme
    val cell = side / 9
    val density = LocalDensity.current
    val thin = colors.outlineVariant
    val thick = colors.onSurface.copy(alpha = 0.7f)
    val selected = game.selected
    val selectedDigit = selected?.let { game.entries[it] }?.takeIf { it != 0 }
    Column(
        Modifier
            .size(side)
            .testTag("sudoku_board")
            .background(colors.surfaceContainer)
            .drawWithContent {
                drawContent()
                val step = size.width / 9
                for (k in 0..9) {
                    val major = k % 3 == 0
                    val w = if (major) 2.dp.toPx() else 1.dp.toPx()
                    val c = if (major) thick else thin
                    val p = (k * step).coerceIn(w / 2, size.width - w / 2)
                    drawLine(c, Offset(p, 0f), Offset(p, size.height), w)
                    drawLine(c, Offset(0f, p), Offset(size.width, p), w)
                }
            },
    ) {
        for (r in 0 until 9) {
            Row {
                for (c in 0 until 9) {
                    val i = r * 9 + c
                    val value = game.entries[i]
                    val wrong = game.isWrong(i)
                    val background = when {
                        i == selected -> accent.copy(alpha = 0.38f)
                        wrong -> colors.error.copy(alpha = 0.16f)
                        selectedDigit != null && value == selectedDigit -> accent.copy(alpha = 0.24f)
                        selected != null && SudokuRules.sees(i, selected) -> accent.copy(alpha = 0.10f)
                        else -> Color.Transparent
                    }
                    val description = buildString {
                        append("Row ${r + 1}, column ${c + 1}, ")
                        append(if (value == 0) "empty" else value.toString())
                        if (game.isGiven(i)) append(", given")
                        if (wrong) append(", wrong")
                        val notes = (1..9).filter { SudokuRules.hasNote(game, i, it) }
                        if (value == 0 && notes.isNotEmpty()) append(", notes ${notes.joinToString(" ")}")
                    }
                    Box(
                        Modifier
                            .size(cell)
                            .background(background)
                            .clickable(enabled = !game.isOver, role = Role.Button) { onTap(i) }
                            .testTag("sudoku_cell_$i")
                            .semantics {
                                contentDescription = description
                                this.selected = i == selected
                            },
                        contentAlignment = Alignment.Center,
                    ) {
                        if (value != 0) {
                            Text(
                                value.toString(),
                                style = NumberStyle,
                                fontWeight = if (game.isGiven(i)) FontWeight.Bold else FontWeight.Medium,
                                color = when {
                                    game.isGiven(i) -> colors.onSurface
                                    wrong -> colors.error
                                    else -> accent
                                },
                                // Sized from the cell so digits fit whatever the font scale.
                                fontSize = with(density) { (cell * 0.6f).toSp() },
                            )
                        } else if (game.notes[i] != 0) {
                            Notes(game, i, cell)
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun Notes(game: SudokuState, index: Int, cell: Dp) {
    val density = LocalDensity.current
    Column(Modifier.fillMaxSize().padding(1.dp)) {
        for (r in 0 until 3) {
            Row(Modifier.weight(1f)) {
                for (c in 0 until 3) {
                    val d = r * 3 + c + 1
                    Box(Modifier.weight(1f).fillMaxSize(), contentAlignment = Alignment.Center) {
                        if (SudokuRules.hasNote(game, index, d)) {
                            Text(
                                d.toString(),
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                fontSize = with(density) { (cell * 0.24f).toSp() },
                            )
                        }
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun Controls(
    ui: SudokuUiState,
    accent: Color,
    onNewPuzzle: (SudokuDifficulty) -> Unit,
    onDigit: (Int) -> Unit,
    onErase: () -> Unit,
    onNotes: () -> Unit,
    onHint: () -> Unit,
) {
    val game = ui.game
    val canChangeDifficulty = game.inputs == 0 || game.isOver
    // With very large text, labels don't fit: tools become icons (still labelled for screen readers).
    val compact = LocalDensity.current.fontScale > 1.3f
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        val levels = SudokuDifficulty.entries
        SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
            levels.forEachIndexed { i, level ->
                SegmentedButton(
                    selected = game.difficulty == level,
                    onClick = { if (game.difficulty != level) onNewPuzzle(level) },
                    enabled = canChangeDifficulty,
                    shape = SegmentedButtonDefaults.itemShape(i, levels.size),
                    icon = { if (!compact) SegmentedButtonDefaults.Icon(game.difficulty == level) },
                ) {
                    if (compact) {
                        // Shrinks to fit the button rather than clipping "Medium".
                        BasicText(
                            level.label,
                            maxLines = 1,
                            style = MaterialTheme.typography.labelLarge.copy(color = LocalContentColor.current),
                            autoSize = TextAutoSize.StepBased(minFontSize = 10.sp),
                        )
                    } else {
                        Text(level.label, maxLines = 1)
                    }
                }
            }
        }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            ToolButton("Erase", Icons.AutoMirrored.Filled.Backspace, compact, active = false, enabled = !game.isOver, onClick = onErase)
            ToolButton(if (game.notesMode) "Notes on" else "Notes", Icons.Filled.EditNote, compact, active = game.notesMode, enabled = !game.isOver, onClick = onNotes)
            ToolButton("Hint (${game.hintsLeft})", Icons.Filled.Lightbulb, compact, active = false, enabled = !game.isOver && game.hintsLeft > 0, onClick = onHint)
        }
        // Two rows of digits keep every key at least 48 dp wide on a phone.
        BoxWithConstraints(Modifier.fillMaxWidth()) {
            val perRow = if (maxWidth / 9 >= 48.dp) 9 else 5
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                (1..9).chunked(perRow).forEach { digits ->
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp, Alignment.CenterHorizontally)) {
                        digits.forEach { d ->
                            val done = game.placedCount(d) >= 9
                            Surface(
                                onClick = { onDigit(d) },
                                enabled = !game.isOver && !done,
                                shape = MaterialTheme.shapes.medium,
                                color = if (done) MaterialTheme.colorScheme.surfaceContainer else accent.copy(alpha = 0.16f),
                                contentColor = if (done) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.onSurface,
                                modifier = Modifier
                                    .weight(1f, fill = true)
                                    .heightIn(min = 48.dp)
                                    .testTag("sudoku_digit_$d")
                                    .semantics {
                                        contentDescription = "Number $d"
                                        if (done) stateDescription = "all placed"
                                    },
                            ) {
                                Box(contentAlignment = Alignment.Center) {
                                    Text(d.toString(), style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.SemiBold)
                                }
                            }
                        }
                        // Keep the last, shorter row's keys the same width as the first.
                        repeat(perRow - digits.size) { Spacer(Modifier.weight(1f)) }
                    }
                }
            }
        }
    }
}

@Composable
private fun androidx.compose.foundation.layout.RowScope.ToolButton(
    label: String,
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    iconOnly: Boolean,
    active: Boolean,
    enabled: Boolean,
    onClick: () -> Unit,
) {
    val content: @Composable androidx.compose.foundation.layout.RowScope.() -> Unit = {
        if (iconOnly) {
            Icon(icon, contentDescription = label, modifier = Modifier.size(24.dp))
        } else {
            Icon(icon, contentDescription = null, modifier = Modifier.size(18.dp))
            Spacer(Modifier.width(6.dp))
            Text(label, maxLines = 1)
        }
    }
    val modifier = Modifier.weight(1f).heightIn(min = 48.dp)
    val padding = androidx.compose.foundation.layout.PaddingValues(horizontal = 8.dp, vertical = 8.dp)
    if (active) {
        FilledTonalButton(onClick = onClick, enabled = enabled, modifier = modifier, contentPadding = padding, content = content)
    } else {
        OutlinedButton(onClick = onClick, enabled = enabled, modifier = modifier, contentPadding = padding, content = content)
    }
}
