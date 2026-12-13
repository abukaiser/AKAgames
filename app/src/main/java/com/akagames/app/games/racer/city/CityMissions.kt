package com.akagames.app.games.racer.city

import com.akagames.app.games.racer.city.CityMap.BLOCK

/** Where something stands and which way it faces (0 is north, clockwise in radians). */
data class Pose(val x: Float, val y: Float, val heading: Float)

enum class Goal { Reach, Park, Tour }

enum class TimeOfDay(val label: String) { Day("Day"), Dusk("Dusk"), Night("Night") }

/** A place to reach. [stop] means you must come to a stop inside it; otherwise driving through counts. */
data class Spot(val x: Float, val y: Float, val radius: Float = 5.5f, val stop: Boolean = true)

/**
 * One mission. All of them are reached through the same town; [traffic] is how many other cars
 * drive around you.
 */
data class Mission(
    val number: Int,
    val title: String,
    val brief: String,
    val goal: Goal,
    val start: Pose,
    /** For Reach: one spot to stop in. For Tour: gates to drive through, in order, then a spot to stop in. */
    val spots: List<Spot> = emptyList(),
    /** For Park: the bay to park in. */
    val bay: CityMap.Bay? = null,
    val timeLimit: Float,
    /** Fuel at the start, in percent of a tank. */
    val fuel: Float = 100f,
    val failOnCrash: Boolean = false,
    val failOnRedLight: Boolean = false,
    val keepRight: Boolean = false,
    /** Metres a second; null for no limit. */
    val speedLimit: Float? = null,
    val traffic: Int = 10,
    val time: TimeOfDay = TimeOfDay.Day,
    val reward: Int = 150,
    /** The second star is for fuel left rather than time left. */
    val fuelStar: Boolean = false,
) {
    /** The short rule lines shown before you start. */
    val rules: List<String>
        get() = buildList {
            when (goal) {
                Goal.Reach -> add("Stop inside the green circle.")
                Goal.Park -> add("Park inside the marked bay and stop.")
                Goal.Tour -> add("Drive through every gate in order, then stop in the green circle.")
            }
            add("Time: ${timeLimit.toInt()} s")
            if (fuel < 100f) add("Fuel: only ${fuel.toInt()}% in the tank")
            if (failOnCrash) add("Don't touch anything")
            if (failOnRedLight) add("Stop at red lights")
            if (keepRight) add("Keep to the right-hand lane")
            speedLimit?.let { add("Speed limit: ${(it * 3.6f).toInt()} km/h") }
        }
}

object CityMissions {
    private fun lane(i: Int, j: Int, d: Dir, along: Float, offset: Float = CityMap.LANE_CENTER): Pose {
        val r = d.right()
        return Pose(i * BLOCK + d.dx * along + r.dx * offset, j * BLOCK + d.dy * along + r.dy * offset, d.heading)
    }

    /** A spot at the kerb on the right, [along] metres on from crossing (i, j) going [d]. */
    private fun kerb(i: Int, j: Int, d: Dir, along: Float, radius: Float = 5.5f): Spot {
        val p = lane(i, j, d, along, CityMap.SHOULDER_CENTER - 0.8f)
        return Spot(p.x, p.y, radius)
    }

    /** A gate across the whole street, [along] metres on from crossing (i, j) going [d]. */
    private fun gate(i: Int, j: Int, d: Dir, along: Float): Spot {
        val p = lane(i, j, d, along, 0f)
        return Spot(p.x, p.y, CityMap.ROAD_HALF + 0.5f, stop = false)
    }

    /** The [k]th free bay (no parked car) of car park (i, j), nearest the south edge first. */
    private fun freeBay(i: Int, j: Int, k: Int): CityMap.Bay {
        val b = CityMap.block(i, j)!!
        val free = CityMap.bays.filter { it !in CityMap.parkedCars && it.x > b.x0 && it.x < b.x1 && it.y > b.y0 && it.y < b.y1 }
            .sortedWith(compareBy({ it.y }, { it.x }))
        return free[k % free.size]
    }

    val all: List<Mission> = listOf(
        Mission(
            1, "First drive", "Learn the wheel and the pedals: drive up the street and stop at the kerb.",
            Goal.Reach, lane(1, 0, Dir.North, 14f), listOf(kerb(1, 2, Dir.North, 30f)),
            timeLimit = 70f, traffic = 4, reward = 120,
        ),
        Mission(
            2, "Round the corner", "Turn right at the second crossing and pull in at the kerb.",
            Goal.Reach, lane(0, 1, Dir.East, 14f), listOf(kerb(2, 1, Dir.North, 32f)),
            timeLimit = 70f, traffic = 6, reward = 130,
        ),
        Mission(
            3, "Into the bay", "Drive into the car park and park in the bay with the yellow lines.",
            Goal.Park, lane(3, 0, Dir.North, 18f), bay = freeBay(3, 1, 0),
            timeLimit = 80f, traffic = 4, reward = 160,
        ),
        Mission(
            4, "Watch the lights", "Drive three blocks north. Stop at every red light on the way.",
            Goal.Reach, lane(4, 0, Dir.North, 14f), listOf(kerb(4, 3, Dir.North, 30f)),
            timeLimit = 110f, failOnRedLight = true, traffic = 8, reward = 170,
        ),
        Mission(
            5, "Fuel saver", "The tank is nearly empty. Drive gently: hard on the gas burns fuel fast.",
            Goal.Reach, lane(0, 4, Dir.East, 14f), listOf(kerb(4, 4, Dir.East, 30f)),
            timeLimit = 120f, fuel = 26f, traffic = 6, reward = 180, fuelStar = true,
        ),
        Mission(
            6, "Rush hour", "The streets are busy and the parcel is late. Weave through, but don't wreck the car.",
            Goal.Reach, lane(5, 0, Dir.North, 14f), listOf(kerb(1, 5, Dir.West, 32f)),
            timeLimit = 110f, traffic = 18, reward = 200,
        ),
        Mission(
            7, "Keep right", "Stay in the right-hand lane all the way, turns included.",
            Goal.Reach, lane(2, 0, Dir.North, 14f), listOf(kerb(4, 2, Dir.East, 30f)),
            timeLimit = 100f, keepRight = true, traffic = 10, reward = 200,
        ),
        Mission(
            8, "School zone", "Keep under 50 km/h through the quiet streets.",
            Goal.Reach, lane(0, 3, Dir.East, 14f), listOf(kerb(3, 5, Dir.East, 20f)),
            timeLimit = 110f, speedLimit = 50f / 3.6f, traffic = 8, reward = 210,
        ),
        Mission(
            9, "City tour", "Drive through the four gates in order, then stop at the kerb.",
            Goal.Tour, lane(1, 0, Dir.East, 14f),
            listOf(gate(3, 0, Dir.North, 32f), gate(3, 2, Dir.West, 32f), gate(1, 2, Dir.North, 32f), gate(1, 4, Dir.East, 32f), kerb(3, 4, Dir.East, 30f)),
            timeLimit = 150f, traffic = 10, reward = 240,
        ),
        Mission(
            10, "Careful parking", "Park between the other cars without touching anything.",
            Goal.Park, lane(1, 2, Dir.North, 20f), bay = freeBay(1, 3, 2),
            timeLimit = 80f, failOnCrash = true, traffic = 6, reward = 240,
        ),
        Mission(
            11, "Night delivery", "Find the drop-off in the dark. Your headlights show the way.",
            Goal.Reach, lane(5, 5, Dir.South, 14f), listOf(kerb(1, 1, Dir.South, 30f)),
            timeLimit = 160f, traffic = 10, time = TimeOfDay.Night, reward = 260,
        ),
        Mission(
            12, "Clean record", "No knocks and no red lights, in evening traffic.",
            Goal.Reach, lane(0, 5, Dir.South, 14f), listOf(kerb(4, 1, Dir.South, 30f)),
            timeLimit = 130f, failOnCrash = true, failOnRedLight = true, traffic = 14, time = TimeOfDay.Dusk, reward = 280,
        ),
        Mission(
            13, "Long haul", "Cross the whole town on less than half a tank.",
            Goal.Reach, lane(0, 0, Dir.North, 14f), listOf(kerb(5, 5, Dir.South, 30f)),
            timeLimit = 150f, fuel = 42f, traffic = 12, reward = 300, fuelStar = true,
        ),
        Mission(
            14, "Downtown tour", "Five gates through the middle of town at dusk.",
            Goal.Tour, lane(0, 2, Dir.East, 14f),
            listOf(gate(2, 2, Dir.North, 32f), gate(2, 4, Dir.East, 32f), gate(4, 4, Dir.South, 32f), gate(4, 2, Dir.West, 32f), gate(3, 2, Dir.South, 32f), kerb(3, 0, Dir.West, 30f)),
            timeLimit = 170f, traffic = 14, time = TimeOfDay.Dusk, reward = 320,
        ),
        Mission(
            15, "Tight fit", "Night-time parking between parked cars. Not a scratch.",
            Goal.Park, lane(0, 3, Dir.East, 14f), bay = freeBay(1, 3, 4),
            timeLimit = 90f, failOnCrash = true, traffic = 8, time = TimeOfDay.Night, reward = 330,
        ),
        Mission(
            16, "Express", "A very short time to cross town. Find the fastest way.",
            Goal.Reach, lane(5, 1, Dir.West, 14f), listOf(kerb(0, 4, Dir.North, 30f)),
            timeLimit = 120f, traffic = 12, reward = 350,
        ),
        Mission(
            17, "Eco tour", "Four gates on less than half a tank.",
            Goal.Tour, lane(2, 0, Dir.East, 14f),
            listOf(gate(5, 0, Dir.North, 32f), gate(5, 3, Dir.West, 32f), gate(2, 3, Dir.North, 32f), gate(2, 5, Dir.West, 32f), kerb(0, 5, Dir.South, 30f)),
            timeLimit = 190f, fuel = 42f, traffic = 12, reward = 370, fuelStar = true,
        ),
        Mission(
            18, "Model driver", "Under 50 km/h, keep right and stop at red lights, in heavy traffic.",
            Goal.Reach, lane(5, 4, Dir.West, 14f), listOf(kerb(1, 0, Dir.East, 30f)),
            timeLimit = 160f, failOnRedLight = true, keepRight = true, speedLimit = 50f / 3.6f, traffic = 18, reward = 400,
        ),
        Mission(
            19, "Night parking", "Back to the car park in the dark, and quickly.",
            Goal.Park, lane(5, 2, Dir.West, 14f), bay = freeBay(3, 1, 3),
            timeLimit = 70f, traffic = 12, time = TimeOfDay.Night, reward = 420,
        ),
        Mission(
            20, "Grand tour", "Six gates right round town at night, stopping at every red light.",
            Goal.Tour, lane(0, 0, Dir.East, 14f),
            listOf(
                gate(4, 0, Dir.North, 32f), gate(5, 2, Dir.North, 32f), gate(4, 5, Dir.West, 32f),
                gate(1, 5, Dir.South, 32f), gate(0, 2, Dir.East, 32f), gate(2, 1, Dir.East, 32f), kerb(4, 1, Dir.North, 30f),
            ),
            timeLimit = 260f, failOnRedLight = true, traffic = 16, time = TimeOfDay.Night, reward = 500,
        ),
    )

    fun get(number: Int) = all.first { it.number == number }
}
