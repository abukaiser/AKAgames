package com.akagames.app.games.racer

import com.akagames.app.games.racer.city.CarSpec
import com.akagames.app.games.racer.city.CityCar
import com.akagames.app.games.racer.city.CityProgress
import com.akagames.app.games.racer.city.Upgrade
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class CityGarageTest {
    @Test
    fun missionsOpenOneAfterAnother() {
        val p = CityProgress()
        assertTrue(p.unlocked(1))
        assertFalse(p.unlocked(2))
        val after = p.finish(1, 2, 150)
        assertTrue(after.unlocked(2))
        assertFalse(after.unlocked(3))
        assertEquals(150, after.coins)
        // A worse replay keeps the best stars.
        assertEquals(2, after.finish(1, 1, 10).starsFor(1))
        assertEquals(3, after.finish(1, 3, 10).starsFor(1))
    }

    @Test
    fun buyingNeedsCoinsAndSelectsTheCar() {
        val poor = CityProgress(coins = 1000)
        assertFalse(poor.canBuy(CityCar.Saloon))
        assertEquals(poor, poor.buy(CityCar.Saloon))
        val rich = CityProgress(coins = 2000).buy(CityCar.Saloon)
        assertEquals(500, rich.coins)
        assertEquals(CityCar.Saloon, rich.car)
        assertTrue(CityCar.Saloon in rich.owned)
        // Can't select a car you don't own.
        assertEquals(CityCar.Saloon, rich.select(CityCar.Sports).car)
        assertEquals(CityCar.Hatch, rich.select(CityCar.Hatch).car)
    }

    @Test
    fun upgradesCostMoreEachLevelAndStopAtTheTop() {
        var p = CityProgress(coins = 10_000)
        assertEquals(400, p.upgradeCost(CityCar.Hatch, Upgrade.Engine))
        p = p.upgrade(CityCar.Hatch, Upgrade.Engine)
        assertEquals(800, p.upgradeCost(CityCar.Hatch, Upgrade.Engine))
        p = p.upgrade(CityCar.Hatch, Upgrade.Engine).upgrade(CityCar.Hatch, Upgrade.Engine)
        assertNull(p.upgradeCost(CityCar.Hatch, Upgrade.Engine))
        assertEquals(10_000 - 400 - 800 - 1200, p.coins)
        assertEquals(p, p.upgrade(CityCar.Hatch, Upgrade.Engine))
        val spec = p.spec()
        assertTrue(spec.topSpeed > CarSpec.of(CityCar.Hatch).topSpeed)
        // Not on a car you don't own.
        assertEquals(p, p.upgrade(CityCar.Sports, Upgrade.Brakes))
    }

    @Test
    fun progressSurvivesTheTripThroughPreferences() {
        val p = CityProgress(coins = 5000)
            .finish(1, 3, 100).finish(2, 1, 50)
            .buy(CityCar.Cab)
            .upgrade(CityCar.Cab, Upgrade.Tyres)
            .upgrade(CityCar.Hatch, Upgrade.Economy)
        assertEquals(p, CityProgress.from(p.toPrefs()))
        // Junk is ignored.
        val junk = CityProgress.from(mapOf(CityProgress.COINS to "-4", CityProgress.CAR to "Tank", CityProgress.STARS to "x,3:9"))
        assertEquals(0, junk.coins)
        assertEquals(CityCar.Hatch, junk.car)
        assertEquals(3, junk.starsFor(3))
    }
}
