package com.akagames.app.games.spades

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.random.Random

class SpadesPlayersTest {
    @Test fun `the cast has different names, faces and star ratings`() {
        val cast = SpadesPlayers.cast
        assertTrue(cast.size >= 16)
        assertEquals(cast.size, cast.map { it.id }.toSet().size)
        assertTrue(cast.all { it.face != null && it.stars in 1..5 })
        assertEquals("every rating is used", (1..5).toSet(), cast.map { it.stars }.toSet())
        val feminine = cast.count { it.face!!.style.feminine }
        assertTrue("a mix of women and men", feminine in cast.size / 3..cast.size * 2 / 3)
        assertTrue("only men have beards", cast.none { it.face!!.beard && it.face!!.style.feminine })
    }

    @Test fun `the table seats your picks, with defaults for missing or repeated ones`() {
        val table = SpadesPlayers.table("Ana", "hank", "priya", "otis")
        assertEquals(listOf("Ana", "Priya", "Hank", "Otis"), table.map { it.name })
        assertNull(table[0].face)
        val defaults = SpadesPlayers.table("", null, null, null)
        assertEquals("You", defaults[0].name)
        assertEquals(SpadesPlayers.defaultSeats, listOf(defaults[2], defaults[1], defaults[3]).map { it.id })
        // The same character can't sit twice.
        val repeated = SpadesPlayers.table("You", "rosa", "rosa", "nobody")
        assertEquals(3, repeated.drop(1).map { it.id }.toSet().size)
    }

    @Test fun `change walks the cast and skips players already seated`() {
        val taken = listOf("rosa", "hank", "priya")
        val next = SpadesPlayers.next("rosa", taken)
        assertTrue(next.id !in taken)
        assertEquals("otis", next.id)
        // Walking all the way round visits every free character.
        var id = "rosa"
        val seen = mutableSetOf<String>()
        repeat(SpadesPlayers.cast.size) { id = SpadesPlayers.next(id, listOf("hank", "priya")).id; seen += id }
        assertEquals(SpadesPlayers.cast.size - 2, seen.size)
    }

    @Test fun `a random table seats three different players`() {
        repeat(50) { seed ->
            val players = SpadesPlayers.deal(Random(seed))
            assertEquals(4, players.size)
            assertEquals("You", players[0].name)
            assertEquals(3, players.drop(1).map { it.id }.toSet().size)
        }
        assertNotEquals(SpadesPlayers.deal(Random(1)), SpadesPlayers.deal(Random(2)))
    }
}
