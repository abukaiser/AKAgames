package com.akagames.app.home

import com.akagames.app.GameCategory
import com.akagames.app.GameRegistry
import com.akagames.app.filterGames
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class GameFilterTest {
    private fun ids(category: GameCategory?, query: String) = filterGames(GameRegistry.all, category, query).map { it.id }

    @Test fun `every game has a category and all of them show by default`() {
        assertEquals(GameRegistry.all.map { it.id }, ids(null, ""))
        assertEquals(GameRegistry.all.size, GameCategory.entries.sumOf { c -> ids(c, "").size })
        assertTrue(GameCategory.entries.all { ids(it, "").isNotEmpty() })
    }

    @Test fun `categories show only their games`() {
        assertEquals(listOf("skyline", "skypatrol", "racer", "moto", "eggcatcher"), ids(GameCategory.Arcade, ""))
        assertEquals(listOf("memory", "numberslide", "blocks", "arrows", "glowgrid"), ids(GameCategory.Puzzle, ""))
        assertEquals(listOf("tictactoe", "spades", "hazari", "carrom", "chess", "ludo"), ids(GameCategory.CardsAndBoard, ""))
    }

    @Test fun `search matches titles, descriptions and categories, ignoring case`() {
        assertEquals(listOf("racer", "moto"), ids(null, "highway"))
        assertEquals(listOf("racer", "moto"), ids(null, "  TRAFFIC "))
        assertEquals(listOf("moto"), ids(null, "motorbike"))
        assertEquals(listOf("spades"), ids(null, "trump"))
        assertEquals(listOf("hazari"), ids(null, "hazari"))
        assertEquals(listOf("hazari"), ids(null, "হাজারী"))
        assertEquals(listOf("skyline", "skypatrol", "racer", "moto", "eggcatcher"), ids(null, "arcade"))
        assertEquals(listOf("numberslide", "blocks", "skyline"), ids(null, "slide"))
        assertEquals(listOf("skyline"), ids(null, "rooftops"))
        assertEquals(listOf("eggcatcher"), ids(null, "egg"))
        assertEquals(listOf("carrom"), ids(null, "carrom"))
        assertEquals(listOf("carrom"), ids(null, "striker"))
        // Every word must match.
        assertEquals(listOf("blocks"), ids(null, "slide block"))
        assertEquals(listOf("arrows"), ids(null, "ARROW"))
        assertEquals(listOf("chess"), ids(null, "chess"))
        assertEquals(listOf("ludo"), ids(null, "ludo"))
        assertEquals(emptyList<String>(), ids(null, "backgammon"))
        // Search and category together.
        assertEquals(emptyList<String>(), ids(GameCategory.Arcade, "trump"))
    }
}
