package com.akagames.app.games.moto

/** How a bike is built, which sets its 3D body and what you see over the bars. */
enum class BikeStyle { Naked, Scooter, Cruiser, Sport, Trail, Cafe, Adventure, Touring }

/**
 * The bikes in the garage. Speeds are in km/h, acceleration and braking in metres a second squared.
 * All original designs.
 */
enum class Bike(
    val label: String,
    val price: Int,
    val topSpeed: Float,
    val acceleration: Float,
    val braking: Float,
    /** Multiplies how quickly the bike moves across the road. */
    val handling: Float,
    val style: BikeStyle,
    /** Main paint, and a second colour for the rider's suit and trim. */
    val paint: Long,
    val accent: Long,
    val blurb: String,
) {
    Rookie("Rookie 250", 0, 150f, 4.4f, 7.6f, 1.0f, BikeStyle.Naked, 0xFFF97316, 0xFF1F2937, "A light, friendly street bike to learn on."),
    Breeze("Breeze 150", 400, 118f, 3.8f, 7.2f, 1.28f, BikeStyle.Scooter, 0xFF5EC4B6, 0xFFF4EBDD, "A nimble scooter. Slow, but it darts through gaps."),
    Dart("Dart 250", 800, 140f, 4.7f, 7.5f, 1.32f, BikeStyle.Trail, 0xFFFACC15, 0xFF1E3A8A, "A tall, skinny trail bike that flicks from lane to lane."),
    Nomad("Nomad 900", 1500, 178f, 4.8f, 7.9f, 0.88f, BikeStyle.Cruiser, 0xFF2B2F38, 0xFF6B3F25, "A low cruiser with chrome and a big, lazy engine."),
    Classic("Classic 500", 2200, 172f, 5.0f, 8.2f, 1.08f, BikeStyle.Cafe, 0xFF14532D, 0xFFB08D57, "A café racer: low bars, a long tank and twin round clocks."),
    Ranger("Ranger 800", 2800, 196f, 5.3f, 8.6f, 1.02f, BikeStyle.Adventure, 0xFFD6C29A, 0xFF374151, "An adventure bike with a tall screen and metal panniers."),
    Raptor("Raptor 600", 3500, 228f, 6.0f, 9.0f, 1.1f, BikeStyle.Sport, 0xFF2563EB, 0xFF111827, "A sharp sport bike that loves to rev."),
    Voyager("Voyager 1300", 5000, 222f, 5.6f, 9.3f, 0.84f, BikeStyle.Touring, 0xFF7F1D1D, 0xFF1F2937, "A big tourer with a full fairing, a top box and a calm ride."),
    Storm("Storm 1000", 7000, 266f, 7.0f, 9.8f, 1.12f, BikeStyle.Sport, 0xFFF1F5F9, 0xFFB91C1C, "A superbike with a wall of power."),
    Pulse("Pulse E", 9000, 248f, 8.6f, 9.6f, 1.14f, BikeStyle.Naked, 0xFF22D3EE, 0xFF0F172A, "An electric streetfighter: silent, with instant pick-up."),
    Comet("Comet R", 12000, 305f, 8.0f, 10.6f, 1.18f, BikeStyle.Sport, 0xFFDC2626, 0xFF0F172A, "A race-bred superbike, light and razor sharp."),
    Apex("Apex X", 18000, 330f, 8.8f, 11.2f, 1.22f, BikeStyle.Sport, 0xFF111827, 0xFFFACC15, "A black-and-gold hyperbike, the top of the garage."),
    ;

    companion object {
        fun named(name: String?): Bike? = entries.firstOrNull { it.name == name }
    }
}

/** Each bike has its own upgrades, three levels each. */
enum class BikeUpgrade(val label: String, val effect: String, val baseCost: Int) {
    Engine("Engine", "Top speed and pick-up", 300),
    Brakes("Brakes", "Stops sooner", 200),
    Handling("Handling", "Quicker across the road", 250),
    ;

    /** Dearer on dearer bikes. */
    fun cost(bike: Bike, level: Int) = (baseCost * (level + 1) * (1f + bike.price / 6000f) / 10f).toInt() * 10

    companion object {
        const val MAX = 3
    }
}

/** What a bike can do with its upgrades. Speeds in m/s. */
class BikeSpec(
    val bike: Bike,
    val topSpeed: Float,
    val acceleration: Float,
    val braking: Float,
    val handling: Float,
) {
    companion object {
        fun of(bike: Bike, levels: Map<BikeUpgrade, Int> = emptyMap()): BikeSpec {
            val e = levels[BikeUpgrade.Engine] ?: 0
            val b = levels[BikeUpgrade.Brakes] ?: 0
            val h = levels[BikeUpgrade.Handling] ?: 0
            return BikeSpec(
                bike = bike,
                topSpeed = bike.topSpeed * (1f + 0.05f * e) / 3.6f,
                acceleration = bike.acceleration * (1f + 0.08f * e),
                braking = bike.braking * (1f + 0.1f * b),
                handling = bike.handling * (1f + 0.07f * h),
            )
        }
    }
}

/** Your coins, bikes and upgrades, stored with the game's preferences. */
data class MotoProgress(
    val coins: Int = 0,
    val owned: Set<Bike> = setOf(Bike.Rookie),
    val bike: Bike = Bike.Rookie,
    val upgrades: Map<Bike, Map<BikeUpgrade, Int>> = emptyMap(),
) {
    fun levels(b: Bike) = upgrades[b] ?: emptyMap()
    fun spec() = BikeSpec.of(bike, levels(bike))

    fun canBuy(b: Bike) = b !in owned && coins >= b.price
    fun buy(b: Bike) = if (canBuy(b)) copy(coins = coins - b.price, owned = owned + b, bike = b) else this
    fun select(b: Bike) = if (b in owned) copy(bike = b) else this

    fun upgradeCost(b: Bike, u: BikeUpgrade): Int? {
        val level = levels(b)[u] ?: 0
        return if (level >= BikeUpgrade.MAX) null else u.cost(b, level)
    }

    fun upgrade(b: Bike, u: BikeUpgrade): MotoProgress {
        val cost = upgradeCost(b, u) ?: return this
        if (b !in owned || coins < cost) return this
        return copy(coins = coins - cost, upgrades = upgrades + (b to levels(b) + (u to (levels(b)[u] ?: 0) + 1)))
    }

    fun earn(amount: Int) = copy(coins = coins + amount.coerceAtLeast(0))

    fun toPrefs(): Map<String, String> = mapOf(
        COINS to coins.toString(),
        OWNED to owned.sortedBy { it.ordinal }.joinToString(",") { it.name },
        BIKE to bike.name,
        UPGRADES to upgrades.entries.sortedBy { it.key.ordinal }.joinToString(";") { (b, m) ->
            b.name + ":" + BikeUpgrade.entries.joinToString(",") { (m[it] ?: 0).toString() }
        },
    )

    companion object {
        const val COINS = "moto_coins"
        const val OWNED = "moto_owned"
        const val BIKE = "moto_bike"
        const val UPGRADES = "moto_upgrades"

        fun from(map: Map<String, String>): MotoProgress {
            val owned = map[OWNED]?.split(",")?.mapNotNull { Bike.named(it) }?.toSet().orEmpty() + Bike.Rookie
            val upgrades = map[UPGRADES]?.split(";")?.mapNotNull { e ->
                val parts = e.split(":").takeIf { it.size == 2 } ?: return@mapNotNull null
                val b = Bike.named(parts[0]) ?: return@mapNotNull null
                b to parts[1].split(",").mapIndexedNotNull { i, v ->
                    val u = BikeUpgrade.entries.getOrNull(i) ?: return@mapIndexedNotNull null
                    u to (v.toIntOrNull() ?: 0).coerceIn(0, BikeUpgrade.MAX)
                }.filter { it.second > 0 }.toMap()
            }?.toMap().orEmpty()
            return MotoProgress(
                coins = (map[COINS]?.toIntOrNull() ?: 0).coerceAtLeast(0),
                owned = owned,
                bike = Bike.named(map[BIKE])?.takeIf { it in owned } ?: Bike.Rookie,
                upgrades = upgrades,
            )
        }
    }
}
