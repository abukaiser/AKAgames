package com.akagames.app

import androidx.annotation.DrawableRes
import androidx.compose.runtime.Composable
import com.akagames.app.data.ScoreDirection
import com.akagames.app.games.memory.MemoryMatchGame
import com.akagames.app.games.numberslide.NumberSlideGame
import com.akagames.app.games.skypatrol.SkyPatrolGame
import com.akagames.app.games.snake.SnakeGame
import com.akagames.app.games.spades.SpadesGame
import com.akagames.app.games.tictactoe.TicTacToeGame
import com.akagames.app.games.sudoku.SudokuGame
import com.akagames.app.games.sudoku.formatTime
import com.akagames.app.theme.Accents
import com.akagames.app.theme.GameAccent

/** How a game's personal best is stored and shown on the home screen. */
data class RecordSpec(
    val direction: ScoreDirection,
    /**
     * For games that keep several records (one per difficulty, stored under their own keys):
     * the line shown for all of them, or null if none is set yet. Without it, the game's own key is shown.
     */
    val summary: ((bests: Map<String, Int>) -> String?)? = null,
    /** Formats a stored best for the library, e.g. "Best: 18 moves". */
    val format: (Int) -> String,
)

/**
 * Everything the app needs to list and launch a game.
 *
 * @param id stable identifier used for navigation and stored records. Never change it after release.
 * @param content the game's screen. It receives a callback that returns to the game library.
 */
data class GameDefinition(
    val id: String,
    val title: String,
    val description: String,
    @DrawableRes val artwork: Int,
    val accent: GameAccent,
    val record: RecordSpec? = null,
    val content: @Composable (onExit: () -> Unit) -> Unit,
)

/** The personal-best line for [game] from all stored [bests], or null if there is none yet. */
fun GameDefinition.bestText(bests: Map<String, Int>): String? {
    val spec = record ?: return null
    return spec.summary?.invoke(bests) ?: bests[id]?.let(spec.format)
}

/**
 * The single list of games. The home grid, the home list, "Play again" and navigation all read from
 * here, so registering a new game is one entry in [all].
 */
object GameRegistry {
    val all: List<GameDefinition> = listOf(
        GameDefinition(
            id = TicTacToeGame.ID,
            title = "Tic-Tac-Toe",
            description = "Get three in a row.",
            artwork = R.drawable.art_tictactoe,
            accent = Accents.Cyan,
            content = { onExit -> TicTacToeGame.Screen(onExit) },
        ),
        GameDefinition(
            id = MemoryMatchGame.ID,
            title = "Memory Match",
            description = "Flip cards and find the pairs.",
            artwork = R.drawable.art_memory,
            accent = Accents.Violet,
            record = RecordSpec(ScoreDirection.LowerIsBetter) { "Best: ${pluralMoves(it)}" },
            content = { onExit -> MemoryMatchGame.Screen(onExit) },
        ),
        GameDefinition(
            id = SnakeGame.ID,
            title = "Snake",
            description = "Collect food and beat your best score.",
            artwork = R.drawable.art_snake,
            accent = Accents.Lime,
            record = RecordSpec(ScoreDirection.HigherIsBetter) { "Best score: $it" },
            content = { onExit -> SnakeGame.Screen(onExit) },
        ),
        GameDefinition(
            id = NumberSlideGame.ID,
            title = "Number Slide",
            description = "Slide the tiles into order.",
            artwork = R.drawable.art_numberslide,
            accent = Accents.Amber,
            record = RecordSpec(ScoreDirection.LowerIsBetter) { "Best: ${pluralMoves(it)}" },
            content = { onExit -> NumberSlideGame.Screen(onExit) },
        ),
        GameDefinition(
            id = SudokuGame.ID,
            title = "Sudoku",
            description = "Fill the grid so every row, column and box has 1 to 9.",
            artwork = R.drawable.art_sudoku,
            accent = Accents.Pink,
            record = RecordSpec(ScoreDirection.LowerIsBetter, format = { "Best: ${formatTime(it)}" }, summary = SudokuGame::bestSummary),
            content = { onExit -> SudokuGame.Screen(onExit) },
        ),
        GameDefinition(
            id = SkyPatrolGame.ID,
            title = "Sky Patrol",
            description = "Fly, dodge and shoot down waves of enemy planes.",
            artwork = R.drawable.art_skypatrol,
            accent = Accents.Sky,
            record = RecordSpec(ScoreDirection.HigherIsBetter, summary = SkyPatrolGame::bestSummary) { "Best score: $it" },
            content = { onExit -> SkyPatrolGame.Screen(onExit) },
        ),
        GameDefinition(
            id = SpadesGame.ID,
            title = "Spades",
            description = "Bid and take tricks with your partner. Spades are trump.",
            artwork = R.drawable.art_spades,
            accent = Accents.Emerald,
            record = RecordSpec(ScoreDirection.HigherIsBetter) { if (it == 1) "1 game won" else "$it games won" },
            content = { onExit -> SpadesGame.Screen(onExit) },
        ),
    )

    init {
        require(all.map { it.id }.toSet().size == all.size) { "Game IDs must be unique" }
    }

    fun find(id: String?): GameDefinition? = all.firstOrNull { it.id == id }
}

fun pluralMoves(n: Int): String = if (n == 1) "1 move" else "$n moves"
