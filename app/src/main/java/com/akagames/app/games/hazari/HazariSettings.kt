package com.akagames.app.games.hazari

import com.akagames.app.games.spades.CardBackColor
import com.akagames.app.games.spades.CardStyle
import com.akagames.app.games.spades.SpadesAvatar
import com.akagames.app.games.spades.TableBackground
import com.akagames.app.ui.SoundPrefs

/** How fast cards move and computer players act; Off skips the animations (and the pauses are shortest). */
enum class HazariSpeed(val factor: Float, val animated: Boolean) {
    Slow(1.5f, true), Normal(1f, true), Fast(0.55f, true), Off(0.4f, false);

    fun timing() = HazariTiming(
        arrangeMillis = (2_200 * factor).toLong().coerceAtLeast(600),
        playMillis = (900 * factor).toLong(),
        collectMillis = (2_000 * factor).toLong().coerceAtLeast(700),
    )
}

enum class HazariLanguage { English, Bangla }

/**
 * Hazari's own options, kept with the app's other per-game options (see GamePrefsRepository).
 * Vibration is the app-wide setting and is not duplicated here.
 */
data class HazariSettings(
    val sound: SoundPrefs = SoundPrefs(),
    val name: String = "",
    val avatar: String = "",
    val level: HazariLevel = HazariLevel.Medium,
    val target: Int = HazariRules.DEFAULT_TARGET,
    /** Seconds to arrange; 0 means no limit. */
    val arrangeSeconds: Int = 0,
    val speed: HazariSpeed = HazariSpeed.Normal,
    val sort: HazariSort = HazariSort.Rank,
    /** Start each deal with the cards already in suggested groups. */
    val autoArrange: Boolean = false,
    val hints: Boolean = true,
    /** Play your groups for you when it's your turn. */
    val autoPlay: Boolean = false,
    val language: HazariLanguage = HazariLanguage.English,
    val background: TableBackground = TableBackground.Felt,
    val cardBack: CardBackColor = CardBackColor.Red,
    val cardStyle: CardStyle = CardStyle.Classic,
    /** Custom Game Rules for new matches (and rooms this phone hosts). */
    val rules: HazariRuleSet = HazariRuleSet.STANDARD,
) {
    companion object {
        const val NAME = "name"
        const val AVATAR = "avatar"
        const val LEVEL = "level"
        const val TARGET = "target"
        const val ARRANGE = "arrange"
        const val SPEED = "speed"
        const val SORT = "sort"
        const val AUTO_ARRANGE = "autoarrange"
        const val HINTS = "hints"
        const val AUTO_PLAY = "autoplay"
        const val LANGUAGE = "language"
        const val BACKGROUND = "background"
        const val CARD_BACK = "cardback"
        const val CARD_STYLE = "cardstyle"
        const val RULES = "rules"
        /** This phone's id at tables with friends, so it gets its seat back after a dropped connection. */
        const val FRIEND_ID = "friendid"
        const val MAX_NAME = 12
        val ARRANGE_CHOICES = listOf(0, 60, 90, 120)

        fun from(map: Map<String, String>) = HazariSettings(
            sound = SoundPrefs.from(map),
            name = map[NAME]?.take(MAX_NAME)?.trim().orEmpty(),
            avatar = SpadesAvatar.clean(map[AVATAR]),
            level = HazariLevel.entries.firstOrNull { it.name == map[LEVEL] } ?: HazariLevel.Medium,
            target = map[TARGET]?.toIntOrNull()?.takeIf { it in HazariRules.TARGETS } ?: HazariRules.DEFAULT_TARGET,
            arrangeSeconds = map[ARRANGE]?.toIntOrNull()?.takeIf { it in ARRANGE_CHOICES } ?: 0,
            speed = HazariSpeed.entries.firstOrNull { it.name == map[SPEED] } ?: HazariSpeed.Normal,
            sort = HazariSort.entries.firstOrNull { it.name == map[SORT] } ?: HazariSort.Rank,
            autoArrange = map[AUTO_ARRANGE] == "on",
            hints = map[HINTS] != "off",
            autoPlay = map[AUTO_PLAY] == "on",
            language = HazariLanguage.entries.firstOrNull { it.name == map[LANGUAGE] } ?: HazariLanguage.English,
            background = TableBackground.entries.firstOrNull { it.name == map[BACKGROUND] } ?: TableBackground.Felt,
            cardBack = CardBackColor.entries.firstOrNull { it.name == map[CARD_BACK] } ?: CardBackColor.Red,
            cardStyle = CardStyle.entries.firstOrNull { it.name == map[CARD_STYLE] } ?: CardStyle.Classic,
            rules = HazariRuleSet.decode(map[RULES]),
        )
    }
}
