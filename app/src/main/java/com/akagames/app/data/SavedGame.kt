package com.akagames.app.data

/**
 * A game in progress, saved when you leave it so you can carry on later. It is kept with the game's
 * options, as text under [KEY], with a one-line description of where you were under [ABOUT].
 *
 * The text is one "name=value" per line; each game writes and reads its own names, and a game that
 * cannot read a save (from an older version, say) simply starts afresh.
 */
object SavedGame {
    const val KEY = "save"
    const val ABOUT = "save_about"

    fun write(values: Map<String, String>): String =
        values.entries.joinToString("\n") { (k, v) ->
            require('=' !in k && '\n' !in k && '\n' !in v) { "Bad save entry $k" }
            "$k=$v"
        }

    fun read(text: String): Map<String, String> =
        text.lineSequence().mapNotNull { line ->
            val i = line.indexOf('=')
            if (i <= 0) null else line.substring(0, i) to line.substring(i + 1)
        }.toMap()

    /** Whole numbers, joined with commas. */
    fun ints(values: List<Int>) = values.joinToString(",")

    fun ints(text: String?): List<Int>? =
        text?.let { t -> if (t.isEmpty()) emptyList() else t.split(',').map { it.toIntOrNull() ?: return null } }

    suspend fun save(prefs: GamePrefsRepository, gameId: String, values: Map<String, String>, about: String) {
        prefs.setAll(gameId, mapOf(KEY to write(values), ABOUT to about.replace('\n', ' ')))
    }

    suspend fun clear(prefs: GamePrefsRepository, gameId: String) {
        prefs.remove(gameId, KEY, ABOUT)
    }
}
