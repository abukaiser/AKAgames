package com.akagames.app.games.racer.city

/**
 * The cars you can buy for City Missions, and what upgrades do. Speeds are in metres a second,
 * acceleration and braking in metres a second squared.
 */
enum class CityCar(
    val label: String,
    val price: Int,
    val topSpeed: Float,
    val acceleration: Float,
    val braking: Float,
    /** Multiplies how quickly the car turns. */
    val handling: Float,
    /** Multiplies the fuel used. */
    val thirst: Float,
    /** Multiplies the damage from a knock. */
    val toughness: Float,
    val length: Float,
    val width: Float,
    /** Roof and cabin shape for the drawing: 0 hatchback, 1 saloon, 2 pickup, 3 cab, 4 sports. */
    val shape: Int,
    val paint: Long,
) {
    Hatch("Hatchback", 0, 30f, 4.2f, 8f, 1.0f, 0.9f, 1.0f, 3.9f, 1.75f, 0, 0xFF3B82F6),
    Saloon("Saloon", 1500, 36f, 5.0f, 8.8f, 1.05f, 1.0f, 1.0f, 4.5f, 1.85f, 1, 0xFFE5E7EB),
    Pickup("Pickup", 3200, 34f, 4.8f, 8.4f, 0.92f, 1.25f, 0.6f, 5.0f, 1.95f, 2, 0xFFB91C1C),
    Cab("City Cab", 5000, 38f, 5.6f, 9.4f, 1.12f, 0.95f, 0.9f, 4.5f, 1.85f, 3, 0xFFFACC15),
    Sports("Sports", 9000, 50f, 7.4f, 11f, 1.22f, 1.3f, 1.1f, 4.3f, 1.9f, 4, 0xFF16A34A),
}

/** Each car has its own upgrades, three levels each. */
enum class Upgrade(val label: String, val effect: String, val baseCost: Int) {
    Engine("Engine", "Top speed and pick-up", 400),
    Brakes("Brakes", "Stops sooner", 300),
    Tyres("Tyres", "Grip and steering", 300),
    Economy("Economy", "Uses less fuel", 350),
    ;

    fun cost(level: Int) = baseCost * (level + 1)

    companion object {
        const val MAX = 3
    }
}

/** A car with its upgrades applied: what the physics uses. */
data class CarSpec(
    val car: CityCar,
    val topSpeed: Float,
    val acceleration: Float,
    val braking: Float,
    val handling: Float,
    val thirst: Float,
    val toughness: Float,
) {
    val length get() = car.length
    val width get() = car.width

    companion object {
        fun of(car: CityCar, levels: Map<Upgrade, Int> = emptyMap()): CarSpec {
            fun lv(u: Upgrade) = (levels[u] ?: 0).coerceIn(0, Upgrade.MAX)
            return CarSpec(
                car = car,
                topSpeed = car.topSpeed * (1f + 0.06f * lv(Upgrade.Engine)),
                acceleration = car.acceleration * (1f + 0.1f * lv(Upgrade.Engine)),
                braking = car.braking * (1f + 0.12f * lv(Upgrade.Brakes)),
                handling = car.handling * (1f + 0.06f * lv(Upgrade.Tyres)),
                thirst = car.thirst * (1f - 0.1f * lv(Upgrade.Economy)),
                toughness = car.toughness,
            )
        }
    }
}

/**
 * Your progress, stored as text in the game's preferences: coins, the stars of each mission,
 * the cars you own, the one you drive, and every car's upgrade levels.
 */
data class CityProgress(
    val coins: Int = 0,
    val stars: Map<Int, Int> = emptyMap(),
    val owned: Set<CityCar> = setOf(CityCar.Hatch),
    val car: CityCar = CityCar.Hatch,
    val upgrades: Map<CityCar, Map<Upgrade, Int>> = emptyMap(),
) {
    val totalStars get() = stars.values.sum()
    fun levels(car: CityCar) = upgrades[car] ?: emptyMap()
    fun spec() = CarSpec.of(car, levels(car))
    fun starsFor(mission: Int) = stars[mission] ?: 0

    /** Missions open one after another: the first is open, and each one you finish opens the next. */
    fun unlocked(mission: Int) = mission == 1 || starsFor(mission - 1) > 0

    fun canBuy(c: CityCar) = c !in owned && coins >= c.price
    fun buy(c: CityCar) = if (canBuy(c)) copy(coins = coins - c.price, owned = owned + c, car = c) else this
    fun select(c: CityCar) = if (c in owned) copy(car = c) else this

    fun upgradeCost(c: CityCar, u: Upgrade): Int? {
        val level = levels(c)[u] ?: 0
        return if (level >= Upgrade.MAX) null else u.cost(level)
    }

    fun upgrade(c: CityCar, u: Upgrade): CityProgress {
        val cost = upgradeCost(c, u) ?: return this
        if (c !in owned || coins < cost) return this
        val levels = levels(c) + (u to (levels(c)[u] ?: 0) + 1)
        return copy(coins = coins - cost, upgrades = upgrades + (c to levels))
    }

    /** Records a finished mission: keeps the best stars and pays [coins]. */
    fun finish(mission: Int, newStars: Int, coins: Int) =
        copy(coins = this.coins + coins, stars = stars + (mission to maxOf(starsFor(mission), newStars)))

    fun toPrefs(): Map<String, String> = mapOf(
        COINS to coins.toString(),
        STARS to stars.entries.sortedBy { it.key }.joinToString(",") { "${it.key}:${it.value}" },
        OWNED to owned.sortedBy { it.ordinal }.joinToString(",") { it.name },
        CAR to car.name,
        UPGRADES to upgrades.entries.sortedBy { it.key.ordinal }.joinToString(";") { (c, m) ->
            c.name + ":" + Upgrade.entries.joinToString(",") { (m[it] ?: 0).toString() }
        },
    )

    companion object {
        const val COINS = "city_coins"
        const val STARS = "city_stars"
        const val OWNED = "city_owned"
        const val CAR = "city_car"
        const val UPGRADES = "city_upgrades"

        fun from(map: Map<String, String>): CityProgress {
            val owned = map[OWNED]?.split(",")?.mapNotNull { n -> CityCar.entries.firstOrNull { it.name == n } }?.toSet().orEmpty() + CityCar.Hatch
            val stars = map[STARS]?.split(",")?.mapNotNull { e ->
                val (k, v) = e.split(":").takeIf { it.size == 2 } ?: return@mapNotNull null
                val m = k.toIntOrNull() ?: return@mapNotNull null
                val s = v.toIntOrNull()?.coerceIn(0, 3) ?: return@mapNotNull null
                m to s
            }?.toMap().orEmpty()
            val upgrades = map[UPGRADES]?.split(";")?.mapNotNull { e ->
                val parts = e.split(":").takeIf { it.size == 2 } ?: return@mapNotNull null
                val c = CityCar.entries.firstOrNull { it.name == parts[0] } ?: return@mapNotNull null
                val levels = parts[1].split(",").mapIndexedNotNull { i, v ->
                    val u = Upgrade.entries.getOrNull(i) ?: return@mapIndexedNotNull null
                    u to (v.toIntOrNull() ?: 0).coerceIn(0, Upgrade.MAX)
                }.toMap()
                c to levels
            }?.toMap().orEmpty()
            val car = CityCar.entries.firstOrNull { it.name == map[CAR] }?.takeIf { it in owned } ?: CityCar.Hatch
            return CityProgress(
                coins = (map[COINS]?.toIntOrNull() ?: 0).coerceAtLeast(0),
                stars = stars,
                owned = owned,
                car = car,
                upgrades = upgrades,
            )
        }
    }
}
