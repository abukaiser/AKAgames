package com.akagames.app.games.spades

import androidx.compose.ui.graphics.Color
import kotlin.random.Random

enum class HairStyle(val feminine: Boolean) {
    Crew(false), SidePart(false), Curly(false), Buzz(false), Bald(false),
    Long(true), Bob(true), Bun(true), Ponytail(true), CurlyLong(true),
}

/** How a computer player's face is drawn (see SpadesFaces.kt). */
data class Face(
    val skin: Color,
    val hair: Color,
    val style: HairStyle,
    val shirt: Color,
    val beard: Boolean = false,
    val glasses: Boolean = false,
)

/** A computer player at the table: a first name and a face. */
data class Player(val name: String, val face: Face?)

/** The people you play with. Every new game seats three different ones. */
object SpadesPlayers {
    private val women = listOf("Joy", "Mia", "Ava", "Lily", "Nora", "Zara", "Emma", "Sara", "Aisha", "Priya", "Mei", "Lucy", "Ella", "Rosa", "Hana", "Ivy")
    private val men = listOf("Tom", "Sam", "Leo", "Max", "Ben", "Omar", "Ravi", "Kenji", "Diego", "Noah", "Adam", "Ali", "Jack", "Luca", "Finn", "Raj")

    private val skins = listOf(
        Color(0xFFFFE0C7), Color(0xFFF6CFAE), Color(0xFFE8B48C), Color(0xFFD39A6A),
        Color(0xFFB07A4F), Color(0xFF8D5A37), Color(0xFF6B4228),
    )
    private val hairs = listOf(
        Color(0xFF1F1A17), Color(0xFF3B2A20), Color(0xFF5A3A22), Color(0xFF8A5A2B),
        Color(0xFFC7923E), Color(0xFFE2C077), Color(0xFF9C3D22), Color(0xFF8E8E93),
    )
    private val shirts = listOf(
        Color(0xFFF8FAFC), Color(0xFF1F2937), Color(0xFF0EA5A4), Color(0xFFF59E0B),
        Color(0xFF8B5CF6), Color(0xFF10B981), Color(0xFFEC4899), Color(0xFF64748B),
    )

    /** You: shown as a plain silhouette. */
    val you = Player("You", null)

    /** Seats 0–3: you, then three different computer players (a mix of women and men). */
    fun deal(random: Random): List<Player> {
        val womenFirst = random.nextBoolean()
        // Two of one and one of the other, in a random order around the table.
        val feminine = listOf(womenFirst, !womenFirst, random.nextBoolean()).shuffled(random)
        val names = mutableSetOf<String>()
        val shirtColors = shirts.shuffled(random)
        val players = feminine.mapIndexed { i, f ->
            val pool = (if (f) women else men).filter { it !in names }
            val name = pool.random(random).also { names += it }
            val style = HairStyle.entries.filter { it.feminine == f }.random(random)
            // Grey (the last colour) only for men, and always for the bald ones.
            val hair = if (style == HairStyle.Bald) hairs.last() else (if (f) hairs.dropLast(1) else hairs).random(random)
            Player(
                name,
                Face(
                    skin = skins.random(random),
                    hair = hair,
                    style = style,
                    shirt = shirtColors[i],
                    beard = !f && random.nextInt(3) == 0,
                    glasses = random.nextInt(4) == 0,
                ),
            )
        }
        return listOf(you) + players
    }
}
