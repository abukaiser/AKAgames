package com.akagames.app.games.spades

import androidx.compose.ui.graphics.Color
import kotlin.random.Random

enum class HairStyle(val feminine: Boolean) {
    Crew(false), SidePart(false), Curly(false), Buzz(false), Bald(false),
    Long(true), Bob(true), Bun(true), Ponytail(true), CurlyLong(true),
}

/** How a computer player's face is painted (see SpadesFaces.kt). */
data class Face(
    val skin: Color,
    val hair: Color,
    val style: HairStyle,
    val shirt: Color,
    val beard: Boolean = false,
    val glasses: Boolean = false,
    val eyes: Color = Color(0xFF4A3426),
    val moustache: Boolean = false,
    val earrings: Boolean = false,
    /** Laugh lines and a softer jaw for the older characters. */
    val older: Boolean = false,
)

/**
 * A player at the table. Computer players come from a fixed cast, each with its own look and a
 * skill rating of 1–5 [stars]; [id] is how the seat and the stats are saved. You have no face.
 */
data class Player(val name: String, val face: Face?, val stars: Int = 0, val id: String = name.lowercase(), val avatar: String = "")

/**
 * The picture a person plays under, kept and sent as text: "" for the plain silhouette, "f:" and a
 * cast id for one of the drawn faces, or "p:" and a small JPEG photo in URL-safe base64.
 */
object SpadesAvatar {
    /** The longest avatar taken. Phones with an older version drop anything longer, so it can't simply be raised. */
    const val MAX = 12_000
    private val photo = Regex("p:[A-Za-z0-9_-]{16,$MAX}")

    fun face(id: String) = "f:$id"

    /** The drawn face [avatar] picks, if any. */
    fun faceOf(avatar: String): Face? = if (avatar.startsWith("f:")) SpadesPlayers.byId(avatar.drop(2))?.face else null

    /** The photo's JPEG bytes, if [avatar] is one. */
    fun photoOf(avatar: String): ByteArray? =
        if (avatar.startsWith("p:")) runCatching { java.util.Base64.getUrlDecoder().decode(avatar.drop(2)) }.getOrNull() else null

    fun photo(jpeg: ByteArray) = "p:" + java.util.Base64.getUrlEncoder().withoutPadding().encodeToString(jpeg)

    /** [text] if it is a well-formed avatar, else "" (so a broken or oversized one shows the silhouette). */
    fun clean(text: String?): String = when {
        text.isNullOrEmpty() -> ""
        text.startsWith("f:") -> text.takeIf { faceOf(it) != null }.orEmpty()
        else -> text.takeIf { photo.matches(it) }.orEmpty()
    }
}

/** The cast of computer players. You pick your partner and opponents from it before a game. */
object SpadesPlayers {
    private val skin = listOf(
        Color(0xFFFFE0C7), Color(0xFFF6CFAE), Color(0xFFE8B48C), Color(0xFFD39A6A),
        Color(0xFFB07A4F), Color(0xFF8D5A37), Color(0xFF6B4228),
    )
    private val black = Color(0xFF1F1A17)
    private val darkBrown = Color(0xFF3B2A20)
    private val brown = Color(0xFF5A3A22)
    private val chestnut = Color(0xFF8A5A2B)
    private val honey = Color(0xFFC7923E)
    private val blonde = Color(0xFFE2C077)
    private val auburn = Color(0xFF9C3D22)
    private val grey = Color(0xFFA3A3A8)
    private val white = Color(0xFFE5E5E7)
    private val blue = Color(0xFF3F6FA8)
    private val green = Color(0xFF4F7A4A)
    private val hazel = Color(0xFF7A5B2E)

    val cast: List<Player> = listOf(
        Player("Rosa", Face(skin[3], black, HairStyle.CurlyLong, Color(0xFFD9485F), earrings = true), 3),
        Player("Hank", Face(skin[1], grey, HairStyle.Bald, Color(0xFF3F5E8C), moustache = true, older = true, eyes = blue), 4),
        Player("Priya", Face(skin[4], black, HairStyle.Long, Color(0xFF0EA5A4), earrings = true), 5),
        Player("Otis", Face(skin[5], black, HairStyle.Buzz, Color(0xFFF59E0B), beard = true), 2),
        Player("Mabel", Face(skin[0], white, HairStyle.Bun, Color(0xFF8B5CF6), glasses = true, older = true, eyes = blue), 4),
        Player("Dev", Face(skin[4], darkBrown, HairStyle.SidePart, Color(0xFF1F2937), glasses = true), 3),
        Player("Lena", Face(skin[1], blonde, HairStyle.Ponytail, Color(0xFF10B981), eyes = green), 2),
        Player("Victor", Face(skin[2], darkBrown, HairStyle.Crew, Color(0xFF7F1D1D), beard = true, eyes = hazel), 5),
        Player("June", Face(skin[2], chestnut, HairStyle.Bob, Color(0xFFEC4899)), 1),
        Player("Malik", Face(skin[6], black, HairStyle.Curly, Color(0xFFF8FAFC)), 3),
        Player("Edith", Face(skin[1], grey, HairStyle.Bob, Color(0xFF64748B), glasses = true, older = true, earrings = true), 5),
        Player("Carlos", Face(skin[3], brown, HairStyle.SidePart, Color(0xFF2563EB), moustache = true), 2),
        Player("Ivy", Face(skin[0], auburn, HairStyle.Long, Color(0xFF166534), eyes = green), 3),
        Player("Bruno", Face(skin[2], grey, HairStyle.Crew, Color(0xFF92400E), beard = true, older = true), 4),
        Player("Nadia", Face(skin[5], darkBrown, HairStyle.Ponytail, Color(0xFFF97316), earrings = true), 4),
        Player("Felix", Face(skin[1], honey, HairStyle.Curly, Color(0xFF0369A1), eyes = blue), 1),
        Player("Gwen", Face(skin[3], darkBrown, HairStyle.Bun, Color(0xFFBE185D), glasses = true), 2),
        Player("Tariq", Face(skin[4], black, HairStyle.Crew, Color(0xFF334155), beard = true, glasses = true), 3),
    )

    fun byId(id: String?): Player? = cast.firstOrNull { it.id == id }

    /** The partner (North), then West and East, when nobody has been picked yet. */
    val defaultSeats = listOf("dev", "rosa", "lena")

    /** You: shown as a plain silhouette, with the name you chose. */
    fun you(name: String = "You", avatar: String = "") = Player(name.trim().ifEmpty { "You" }, null, 0, "you", SpadesAvatar.clean(avatar))

    /**
     * The next character after [current] in the cast who isn't already seated ([taken]); the "Change"
     * button walks through the whole cast this way.
     */
    fun next(current: String, taken: Collection<String>): Player {
        val start = cast.indexOfFirst { it.id == current }.coerceAtLeast(0)
        for (i in 1..cast.size) {
            val p = cast[(start + i) % cast.size]
            if (p.id !in taken) return p
        }
        return cast[start]
    }

    /** Seats 0–3: you, West, North (your partner) and East, from the saved picks (by id). */
    fun table(yourName: String, north: String?, west: String?, east: String?, avatar: String = ""): List<Player> {
        val picks = mutableListOf<Player>()
        listOf(north, west, east).forEachIndexed { i, id ->
            val chosen = byId(id)?.takeIf { p -> picks.none { it.id == p.id } }
                ?: byId(defaultSeats[i])?.takeIf { p -> picks.none { it.id == p.id } }
                ?: cast.first { p -> picks.none { it.id == p.id } }
            picks += chosen
        }
        val (n, w, e) = picks
        return listOf(you(yourName, avatar), w, n, e)
    }

    /** Three different characters at random, for a quick table (and tests). */
    fun deal(random: Random): List<Player> {
        val (n, w, e) = cast.shuffled(random).take(3)
        return listOf(you(), w, n, e)
    }
}
