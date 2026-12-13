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
    /** The size it hits things with, in metres. */
    val length: Float,
    val width: Float,
    /** The main colour, for the map, the bonnet in the cockpit and the icons. */
    val paint: Long,
    /** The 3D body: a town-car shape (0 hatchback, 1 saloon, 2 pickup, 3 cab, 4 coupé, 5 van), or [PICTURE] for a car drawn from its picture. */
    val body: Int = PICTURE,
) {
    Gt("Street GT", 0, 34f, 5.2f, 8.6f, 1.05f, 0.95f, 0.9f, 4.4f, 2.05f, 0xFFEA6A1F),
    Compact("City Hatch", 800, 32f, 5.0f, 8.4f, 1.12f, 0.8f, 1.0f, 3.9f, 1.8f, 0xFFDC2626, body = 0),
    Courier("Courier Van", 1200, 30f, 4.4f, 8.0f, 0.9f, 1.2f, 0.55f, 5.0f, 2.0f, 0xFFF1F5F9, body = 5),
    Sedan("Sedan", 1500, 36f, 5.6f, 9.0f, 1.05f, 1.0f, 0.95f, 4.5f, 1.85f, 0xFF1E40AF, body = 1),
    Ranger("Pickup", 2000, 35f, 5.4f, 8.6f, 0.95f, 1.25f, 0.6f, 5.0f, 1.95f, 0xFFB45309, body = 2),
    Volt("Volt", 2500, 40f, 6.2f, 9.4f, 1.1f, 1.05f, 1.0f, 4.5f, 2.15f, 0xFF1D4ED8),
    Taxi("Taxi", 3000, 38f, 6.0f, 9.4f, 1.12f, 0.9f, 0.85f, 4.5f, 1.85f, 0xFFFACC15, body = 3),
    Coupe("Coupé", 4000, 44f, 6.8f, 10f, 1.18f, 1.15f, 1.05f, 4.3f, 1.9f, 0xFF0D9488, body = 4),
    Phantom("Phantom", 5500, 45f, 7.0f, 10.2f, 1.16f, 1.15f, 1.05f, 4.6f, 2.1f, 0xFFE9E6F2),
    Formula("Formula", 9000, 52f, 8.2f, 11.5f, 1.28f, 1.3f, 1.25f, 4.8f, 2.05f, 0xFFA3E635),
    ;

    val fromPicture get() = body == PICTURE

    companion object {
        const val PICTURE = -1

        /** Saves from before these cars map to the nearest new one. */
        private val LEGACY = mapOf("Hatch" to Gt, "Saloon" to Volt, "Pickup" to Volt, "Cab" to Phantom, "Sports" to Formula)

        fun named(name: String?): CityCar? = entries.firstOrNull { it.name == name } ?: LEGACY[name]
    }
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
    val owned: Set<CityCar> = setOf(CityCar.Gt),
    val car: CityCar = CityCar.Gt,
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
            val owned = map[OWNED]?.split(",")?.mapNotNull { n -> CityCar.named(n) }?.toSet().orEmpty() + CityCar.Gt
            val stars = map[STARS]?.split(",")?.mapNotNull { e ->
                val (k, v) = e.split(":").takeIf { it.size == 2 } ?: return@mapNotNull null
                val m = k.toIntOrNull() ?: return@mapNotNull null
                val s = v.toIntOrNull()?.coerceIn(0, 3) ?: return@mapNotNull null
                m to s
            }?.toMap().orEmpty()
            val upgrades = map[UPGRADES]?.split(";")?.mapNotNull { e ->
                val parts = e.split(":").takeIf { it.size == 2 } ?: return@mapNotNull null
                val c = CityCar.named(parts[0]) ?: return@mapNotNull null
                val levels = parts[1].split(",").mapIndexedNotNull { i, v ->
                    val u = Upgrade.entries.getOrNull(i) ?: return@mapIndexedNotNull null
                    u to (v.toIntOrNull() ?: 0).coerceIn(0, Upgrade.MAX)
                }.filter { it.second > 0 }.toMap()
                c to levels
            }?.toMap().orEmpty()
            val car = CityCar.named(map[CAR])?.takeIf { it in owned } ?: CityCar.Gt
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
