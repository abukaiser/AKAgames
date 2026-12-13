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
        val poor = CityProgress(coins = 2000)
        assertFalse(poor.canBuy(CityCar.Volt))
        assertEquals(poor, poor.buy(CityCar.Volt))
        val rich = CityProgress(coins = 3000).buy(CityCar.Volt)
        assertEquals(500, rich.coins)
        assertEquals(CityCar.Volt, rich.car)
        assertTrue(CityCar.Volt in rich.owned)
        // Can't select a car you don't own.
        assertEquals(CityCar.Volt, rich.select(CityCar.Formula).car)
        assertEquals(CityCar.Gt, rich.select(CityCar.Gt).car)
    }

    @Test
    fun upgradesCostMoreEachLevelAndStopAtTheTop() {
        var p = CityProgress(coins = 10_000)
        assertEquals(400, p.upgradeCost(CityCar.Gt, Upgrade.Engine))
        p = p.upgrade(CityCar.Gt, Upgrade.Engine)
        assertEquals(800, p.upgradeCost(CityCar.Gt, Upgrade.Engine))
        p = p.upgrade(CityCar.Gt, Upgrade.Engine).upgrade(CityCar.Gt, Upgrade.Engine)
        assertNull(p.upgradeCost(CityCar.Gt, Upgrade.Engine))
        assertEquals(10_000 - 400 - 800 - 1200, p.coins)
        assertEquals(p, p.upgrade(CityCar.Gt, Upgrade.Engine))
        val spec = p.spec()
        assertTrue(spec.topSpeed > CarSpec.of(CityCar.Gt).topSpeed)
        // Not on a car you don't own.
        assertEquals(p, p.upgrade(CityCar.Formula, Upgrade.Brakes))
    }

    @Test
    fun progressSurvivesTheTripThroughPreferences() {
        val p = CityProgress(coins = 7000)
            .finish(1, 3, 100).finish(2, 1, 50)
            .buy(CityCar.Phantom)
            .upgrade(CityCar.Phantom, Upgrade.Tyres)
            .upgrade(CityCar.Gt, Upgrade.Economy)
        assertEquals(p, CityProgress.from(p.toPrefs()))
        // Junk is ignored.
        val junk = CityProgress.from(mapOf(CityProgress.COINS to "-4", CityProgress.CAR to "Tank", CityProgress.STARS to "x,3:9"))
        assertEquals(0, junk.coins)
        assertEquals(CityCar.Gt, junk.car)
        assertEquals(3, junk.starsFor(3))
        // Saves from before the new cars keep what was bought.
        val old = CityProgress.from(
            mapOf(CityProgress.OWNED to "Hatch,Cab", CityProgress.CAR to "Cab", CityProgress.UPGRADES to "Cab:1,0,2,0"),
        )
        assertEquals(setOf(CityCar.Gt, CityCar.Phantom), old.owned)
        assertEquals(CityCar.Phantom, old.car)
        assertEquals(2, old.levels(CityCar.Phantom)[Upgrade.Tyres])
    }
}
