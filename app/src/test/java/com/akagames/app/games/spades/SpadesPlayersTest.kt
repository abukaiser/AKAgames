package com.akagames.app.games.spades

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.random.Random

class SpadesPlayersTest {
    @Test fun `three different named players with faces join you at the table`() {
        repeat(200) { seed ->
            val players = SpadesPlayers.deal(Random(seed))
            assertEquals(4, players.size)
            assertEquals("You", players[0].name)
            assertNull(players[0].face)
            val others = players.drop(1)
            assertEquals("names are different", 3, others.map { it.name }.toSet().size)
            assertTrue(others.all { it.face != null })
            val feminine = others.count { it.face!!.style.feminine }
            assertTrue("a mix of women and men", feminine in 1..2)
            assertTrue("only men have beards", others.none { it.face!!.beard && it.face!!.style.feminine })
        }
    }

    @Test fun `the same seed seats the same players and new games seat new ones`() {
        assertEquals(SpadesPlayers.deal(Random(7)), SpadesPlayers.deal(Random(7)))
        val names = (0 until 20).map { SpadesPlayers.deal(Random(it)).drop(1).map { p -> p.name } }.toSet()
        assertTrue("tables vary", names.size > 15)
        assertNotEquals(SpadesPlayers.deal(Random(1)), SpadesPlayers.deal(Random(2)))
    }
}
