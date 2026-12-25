package com.akagames.app

import androidx.annotation.DrawableRes
import androidx.compose.runtime.Composable
import com.akagames.app.data.ScoreDirection
import com.akagames.app.games.arrows.ArrowOutGame
import com.akagames.app.games.blocks.BlockEscapeGame
import com.akagames.app.games.carrom.CarromGame
import com.akagames.app.games.chess.ChessClub
import com.akagames.app.games.eggcatcher.EggCatcherGame
import com.akagames.app.games.glowgrid.GlowGridGame
import com.akagames.app.games.hazari.HazariGame
import com.akagames.app.games.ludo.LudoGame
import com.akagames.app.games.memory.MemoryMatchGame
import com.akagames.app.games.moto.MotoRushGame
import com.akagames.app.games.numberslide.NumberSlideGame
import com.akagames.app.games.racer.HighwayDashGame
import com.akagames.app.games.skyline.SkylineGame
import com.akagames.app.games.skypatrol.SkyPatrolGame
import com.akagames.app.games.spades.SpadesGame
import com.akagames.app.games.tictactoe.TicTacToeGame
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

/** The home screen's categories. */
enum class GameCategory(val label: String, val shortLabel: String = label) {
    Arcade("Arcade"),
    Puzzle("Puzzle"),
    CardsAndBoard("Cards & Board", "Cards"),
}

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
    /** Wide (about 2:1) painted artwork for the home screen's carousel, tiles and banners. */
    @DrawableRes val banner: Int,
    val accent: GameAccent,
    val category: GameCategory,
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
            banner = R.drawable.banner_tictactoe,
            accent = Accents.Cyan,
            category = GameCategory.CardsAndBoard,
            content = { onExit -> TicTacToeGame.Screen(onExit) },
        ),
        GameDefinition(
            id = MemoryMatchGame.ID,
            title = "Memory Match",
            description = "Flip cards and find the pairs.",
            artwork = R.drawable.art_memory,
            banner = R.drawable.banner_memory,
            accent = Accents.Violet,
            category = GameCategory.Puzzle,
            record = RecordSpec(ScoreDirection.LowerIsBetter) { "Best: ${pluralMoves(it)}" },
            content = { onExit -> MemoryMatchGame.Screen(onExit) },
        ),
        GameDefinition(
            id = NumberSlideGame.ID,
            title = "Number Slide",
            description = "Slide the tiles into order.",
            artwork = R.drawable.art_numberslide,
            banner = R.drawable.banner_numberslide,
            accent = Accents.Amber,
            category = GameCategory.Puzzle,
            record = RecordSpec(ScoreDirection.LowerIsBetter) { "Best: ${pluralMoves(it)}" },
            content = { onExit -> NumberSlideGame.Screen(onExit) },
        ),
        GameDefinition(
            id = BlockEscapeGame.ID,
            title = "Block Escape",
            description = "Slide the wooden blocks to free the red block.",
            artwork = R.drawable.art_blocks,
            banner = R.drawable.banner_blocks,
            accent = Accents.Lime,
            category = GameCategory.Puzzle,
            record = RecordSpec(ScoreDirection.HigherIsBetter) { if (it == 1) "1 level solved" else "$it levels solved" },
            content = { onExit -> BlockEscapeGame.Screen(onExit) },
        ),
        GameDefinition(
            id = ArrowOutGame.ID,
            title = "Arrow Out",
            description = "Tap the arrows off the board, each in turn, without a bump.",
            artwork = R.drawable.art_arrows,
            banner = R.drawable.banner_arrows,
            accent = Accents.Pink,
            category = GameCategory.Puzzle,
            record = RecordSpec(ScoreDirection.HigherIsBetter) { if (it == 1) "1 level cleared" else "$it levels cleared" },
            content = { onExit -> ArrowOutGame.Screen(onExit) },
        ),
        GameDefinition(
            id = GlowGridGame.ID,
            title = "Glow Grid",
            description = "Drop the glowing pieces, fill rows and columns, and watch them burst.",
            artwork = R.drawable.art_glowgrid,
            banner = R.drawable.banner_glowgrid,
            accent = Accents.Violet,
            category = GameCategory.Puzzle,
            record = RecordSpec(ScoreDirection.HigherIsBetter, summary = GlowGridGame::bestSummary) { "Best: $it" },
            content = { onExit -> GlowGridGame.Screen(onExit) },
        ),
        GameDefinition(
            id = SkylineGame.ID,
            title = "Skyline Sprint",
            description = "Run over the rooftops in 3D: jump, slide and dodge, collect coins, unlock characters and finish the day's missions.",
            artwork = R.drawable.art_skyline,
            banner = R.drawable.banner_skyline,
            accent = Accents.Violet,
            category = GameCategory.Arcade,
            record = RecordSpec(ScoreDirection.HigherIsBetter) { "Best: $it" },
            content = { onExit -> SkylineGame.Screen(onExit) },
        ),
        GameDefinition(
            id = SkyPatrolGame.ID,
            title = "Sky Patrol",
            description = "Fly, dodge and shoot down waves of enemy planes.",
            artwork = R.drawable.art_skypatrol,
            banner = R.drawable.banner_skypatrol,
            accent = Accents.Sky,
            category = GameCategory.Arcade,
            record = RecordSpec(ScoreDirection.HigherIsBetter, summary = SkyPatrolGame::bestSummary) { "Best score: $it" },
            content = { onExit -> SkyPatrolGame.Screen(onExit) },
        ),
        GameDefinition(
            id = HighwayDashGame.ID,
            title = "Highway Dash",
            description = "City missions in 3D traffic: drive, park and beat the clock, or race the endless highway.",
            artwork = R.drawable.art_racer,
            banner = R.drawable.banner_racer,
            accent = Accents.Pink,
            category = GameCategory.Arcade,
            record = RecordSpec(ScoreDirection.HigherIsBetter, summary = HighwayDashGame::bestSummary) { "Best score: $it" },
            content = { onExit -> HighwayDashGame.Screen(onExit) },
        ),
        GameDefinition(
            id = MotoRushGame.ID,
            title = "Moto Rush",
            description = "Ride a motorbike through highway traffic: near misses, oncoming lanes and the clock.",
            artwork = R.drawable.art_moto,
            banner = R.drawable.banner_moto,
            accent = Accents.Amber,
            category = GameCategory.Arcade,
            record = RecordSpec(ScoreDirection.HigherIsBetter, summary = MotoRushGame::bestSummary) { "Best score: $it" },
            content = { onExit -> MotoRushGame.Screen(onExit) },
        ),
        GameDefinition(
            id = EggCatcherGame.ID,
            title = "Egg Catcher",
            description = "Move the basket fast and catch the eggs rolling from four hen coops, like on an old handheld.",
            artwork = R.drawable.art_eggcatcher,
            banner = R.drawable.banner_eggcatcher,
            accent = Accents.Amber,
            category = GameCategory.Arcade,
            record = RecordSpec(ScoreDirection.HigherIsBetter, summary = EggCatcherGame::bestSummary) { "Best score: $it" },
            content = { onExit -> EggCatcherGame.Screen(onExit) },
        ),
        GameDefinition(
            id = SpadesGame.ID,
            title = "Spades",
            description = "Pick your partner and rivals, then bid and take tricks. Spades are trump.",
            artwork = R.drawable.art_spades,
            banner = R.drawable.banner_spades,
            accent = Accents.Emerald,
            category = GameCategory.CardsAndBoard,
            record = RecordSpec(ScoreDirection.HigherIsBetter) { if (it == 1) "1 game won" else "$it games won" },
            content = { onExit -> SpadesGame.Screen(onExit) },
        ),
        GameDefinition(
            id = HazariGame.ID,
            title = "Hazari",
            description = "হাজারী: arrange 13 cards into 3-3-3-4 groups and race to 1000 points against the computer or friends on Wi-Fi.",
            artwork = R.drawable.art_hazari,
            banner = R.drawable.banner_hazari,
            accent = Accents.Amber,
            category = GameCategory.CardsAndBoard,
            record = RecordSpec(ScoreDirection.HigherIsBetter) { if (it == 1) "1 match won" else "$it matches won" },
            content = { onExit -> HazariGame.Screen(onExit) },
        ),
        GameDefinition(
            id = CarromGame.ID,
            title = "Carrom",
            description = "Flick the striker and pocket your coins: Classic, Freestyle and Disc Pool, against the computer or 2 to 4 friends.",
            artwork = R.drawable.art_carrom,
            banner = R.drawable.banner_carrom,
            accent = Accents.Amber,
            category = GameCategory.CardsAndBoard,
            record = RecordSpec(ScoreDirection.HigherIsBetter) { if (it == 1) "1 match won" else "$it matches won" },
            content = { onExit -> CarromGame.Screen(onExit) },
        ),
        GameDefinition(
            id = ChessClub.ID,
            title = "Chess",
            description = "The classic game: seven computer levels up to grandmaster, or a friend on their own phone over Wi-Fi.",
            artwork = R.drawable.art_chess,
            banner = R.drawable.banner_chess,
            accent = Accents.Emerald,
            category = GameCategory.CardsAndBoard,
            record = RecordSpec(ScoreDirection.HigherIsBetter) { if (it == 1) "1 game won" else "$it games won" },
            content = { onExit -> ChessClub.Screen(onExit) },
        ),
        GameDefinition(
            id = LudoGame.ID,
            title = "Ludo",
            description = "Roll the die, race four tokens home and send your rivals back: 2 to 4 players, against the computer or friends on Wi-Fi.",
            artwork = R.drawable.art_ludo,
            banner = R.drawable.banner_ludo,
            accent = Accents.Pink,
            category = GameCategory.CardsAndBoard,
            record = RecordSpec(ScoreDirection.HigherIsBetter) { if (it == 1) "1 game won" else "$it games won" },
            content = { onExit -> LudoGame.Screen(onExit) },
        ),
    )

    init {
        require(all.map { it.id }.toSet().size == all.size) { "Game IDs must be unique" }
    }

    fun find(id: String?): GameDefinition? = all.firstOrNull { it.id == id }
}

fun pluralMoves(n: Int): String = if (n == 1) "1 move" else "$n moves"

/**
 * The games to show for a [category] (null for all) and a search [query]. Every word of the query
 * must appear in the game's title, description or category, ignoring case.
 */
fun filterGames(games: List<GameDefinition>, category: GameCategory?, query: String): List<GameDefinition> {
    val words = query.trim().lowercase().split(Regex("\\s+")).filter { it.isNotEmpty() }
    return games.filter { g ->
        (category == null || g.category == category) &&
            words.all { w -> listOf(g.title, g.description, g.category.label).any { it.lowercase().contains(w) } }
    }
}
