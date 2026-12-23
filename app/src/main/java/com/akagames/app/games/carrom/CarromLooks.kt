package com.akagames.app.games.carrom

import androidx.annotation.DrawableRes
import androidx.compose.ui.graphics.Color
import com.akagames.app.R

/** What has to be done before a design can be used. New kinds of reward go here. */
sealed interface Unlock {
    data object Free : Unlock

    /** Win this many matches against the computer or friends. */
    data class Wins(val count: Int) : Unlock

    fun isOpen(stats: CarromStats): Boolean = when (this) {
        Free -> true
        is Wins -> stats.won >= count
    }
}

/** A design for one part of the equipment. Designs only change how things look, never how they move. */
interface CarromDesign {
    val label: String
    val unlock: Unlock
    val name: String
}

enum class BoardLook(
    override val label: String,
    @DrawableRes val picture: Int,
    override val unlock: Unlock,
    /** The room behind the board, from the lit middle to the dark edges. */
    val room: List<Color>,
) : CarromDesign {
    Classic("Classic wood", R.drawable.carrom_board_classic, Unlock.Free, listOf(Color(0xFF7A3218), Color(0xFF2B0F08))),
    Walnut("Dark walnut", R.drawable.carrom_board_walnut, Unlock.Free, listOf(Color(0xFF2F4858), Color(0xFF0C151C))),
    Royal("Royal", R.drawable.carrom_board_royal, Unlock.Wins(3), listOf(Color(0xFF5B1E6E), Color(0xFF1B0826))),
    Ocean("Lagoon", R.drawable.carrom_board_ocean, Unlock.Wins(8), listOf(Color(0xFF12657A), Color(0xFF041F2A))),
}

enum class CoinLook(
    override val label: String,
    @DrawableRes val white: Int,
    @DrawableRes val black: Int,
    @DrawableRes val queen: Int,
    override val unlock: Unlock,
) : CarromDesign {
    Classic("Classic", R.drawable.carrom_coin_classic_white, R.drawable.carrom_coin_classic_black, R.drawable.carrom_coin_classic_queen, Unlock.Free),
    Candy("Sunset", R.drawable.carrom_coin_candy_white, R.drawable.carrom_coin_candy_black, R.drawable.carrom_coin_candy_queen, Unlock.Free),
    Royal("Gold ring", R.drawable.carrom_coin_royal_white, R.drawable.carrom_coin_royal_black, R.drawable.carrom_coin_royal_queen, Unlock.Wins(2)),
    Mint("Mint", R.drawable.carrom_coin_mint_white, R.drawable.carrom_coin_mint_black, R.drawable.carrom_coin_mint_queen, Unlock.Wins(6)),
}

enum class StrikerLook(override val label: String, @DrawableRes val picture: Int, override val unlock: Unlock) : CarromDesign {
    Ivory("Ivory flower", R.drawable.carrom_striker_ivory, Unlock.Free),
    Ocean("Waves", R.drawable.carrom_striker_ocean, Unlock.Free),
    Leaf("Leaves", R.drawable.carrom_striker_leaf, Unlock.Wins(1)),
    Flame("Flame", R.drawable.carrom_striker_flame, Unlock.Wins(4)),
    Star("Star", R.drawable.carrom_striker_star, Unlock.Wins(7)),
    Mandala("Mandala", R.drawable.carrom_striker_mandala, Unlock.Wins(12)),
}
