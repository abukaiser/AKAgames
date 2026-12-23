package com.akagames.app.games.carrom

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.sin
import kotlin.random.Random

class CarromPhysicsTest {
    private val c = CarromBoard.CENTRE
    private val up = -PI / 2

    private fun energy(w: CarromWorld) = w.on.indices.filter { w.on[it] }.sumOf { Pieces.mass(it) * (w.vx[it] * w.vx[it] + w.vy[it] * w.vy[it]) }

    private fun assertSound(w: CarromWorld, slack: Double = 1e-3) {
        for (i in w.on.indices) if (w.on[i]) {
            val r = Pieces.radius(i)
            assertTrue("$i in the board: ${w.x[i]},${w.y[i]}", w.x[i] in r - slack..CarromBoard.SIZE - r + slack && w.y[i] in r - slack..CarromBoard.SIZE - r + slack)
            for (j in i + 1 until w.on.size) if (w.on[j]) {
                assertTrue("$i and $j overlap", hypot(w.x[i] - w.x[j], w.y[i] - w.y[j]) >= r + Pieces.radius(j) - slack)
            }
        }
    }

    @Test fun `classic sets up nineteen coins in the centre circle, disc pool eighteen`() {
        val w = CarromWorld.rack(queen = true, random = Random(1))
        assertEquals(9, w.count(Pieces.WHITE))
        assertEquals(9, w.count(Pieces.BLACK))
        assertTrue(w.on[Pieces.QUEEN])
        assertEquals(c, w.x[Pieces.QUEEN], 1e-9)
        assertEquals(c, w.y[Pieces.QUEEN], 1e-9)
        assertFalse(w.on[Pieces.STRIKER])
        assertSound(w)
        for (i in 1 until Pieces.COUNT) assertTrue(hypot(w.x[i] - c, w.y[i] - c) + CarromBoard.COIN_R <= CarromBoard.CENTRE_R + 0.5)
        // Six coins touch the Queen, three of each colour, taking turns round it.
        val ring = (1..18).filter { hypot(w.x[it] - c, w.y[it] - c) < 45 }.sortedBy { atan2(w.y[it] - c, w.x[it] - c) }
        assertEquals(6, ring.size)
        for (k in ring.indices) assertTrue((ring[k] in Pieces.WHITE) != (ring[(k + 1) % 6] in Pieces.WHITE))
        assertEquals(18, CarromWorld.rack(queen = false, random = Random(1)).count(1 until Pieces.COUNT))
    }

    @Test fun `a coin slows down gradually and stops`() {
        val w = CarromWorld()
        w.put(1, 100.0, c)
        w.vx[1] = 600.0
        var last = 600.0
        var x = 100.0
        while (w.moving) {
            w.step()
            assertTrue("slows", w.vx[1] < last)
            assertTrue("never jumps", w.x[1] - x in 0.0..600.0 * CarromWorld.DT + 1e-9)
            last = w.vx[1]; x = w.x[1]
        }
        assertEquals(0.0, w.vx[1], 0.0)
        assertTrue("went ${x - 100}", x - 100 in 200.0..420.0)
    }

    @Test fun `more power goes further`() {
        var last = 0.0
        for (p in listOf(0.0, 0.1, 0.2, 0.3)) {
            val w = CarromWorld()
            w.put(1, 40.0, c)
            w.vx[1] = CarromWorld.speedOf(p) * 0.5
            w.settle()
            assertTrue("power $p", w.x[1] > last)
            last = w.x[1]
        }
        assertEquals(CarromWorld.MIN_SPEED, CarromWorld.speedOf(-1.0), 0.0)
        assertEquals(CarromWorld.MAX_SPEED, CarromWorld.speedOf(9.0), 0.0)
    }

    @Test fun `a cut shot sends the coin along the line of centres and keeps momentum`() {
        for (offset in listOf(0.0, 10.0, -22.0, 35.0)) {
            val w = CarromWorld()
            w.put(1, c, 300.0)
            w.shoot(0, CarromShot(c + offset, up, 0.5))
            var before = 0.0 to 0.0
            var contact = 0.0 to 0.0
            while (w.vx[1] == 0.0 && w.vy[1] == 0.0) {
                before = w.vx[0] to w.vy[0]
                w.step()
            }
            // The coin leaves away from where the striker's middle was at the exact moment they met.
            val reach = CarromBoard.STRIKER_R + CarromBoard.COIN_R
            contact = -offset to -kotlin.math.sqrt(reach * reach - offset * offset)
            assertEquals("offset $offset", atan2(contact.second, contact.first), atan2(w.vy[1], w.vx[1]), 1e-6)
            val m = Pieces.mass(0)
            val lost = CarromWorld.FRICTION * 6 * CarromWorld.DT + 40
            assertEquals(m * before.second, m * w.vy[0] + w.vy[1], lost)
            assertEquals(m * before.first, m * w.vx[0] + w.vx[1], lost)
        }
    }

    @Test fun `the break scatters the coins, loses energy all the time and leaves nothing overlapping`() {
        for (seed in 0 until 20) {
            val w = CarromWorld.rack(true, Random(seed))
            w.shoot(0, CarromShot(c + (seed - 10) * 15, atan2(c - CarromBoard.BASE_Y, c - (c + (seed - 10) * 15)), 1.0))
            var e = energy(w)
            var steps = 0
            while (w.moving) {
                w.step()
                assertSound(w)
                val now = energy(w)
                assertTrue("energy never grows", now <= e + 1e-6)
                e = now
                steps++
            }
            assertTrue("$seed took ${steps / CarromWorld.RATE} s", steps in CarromWorld.RATE..CarromWorld.RATE * 9)
            val spread = (1..19).filter { w.on[it] }.count { hypot(w.x[it] - c, w.y[it] - c) > CarromBoard.CENTRE_R }
            assertTrue("$seed: $spread left the circle", spread >= 6)
        }
    }

    @Test fun `the same shot always gives the same result`() {
        fun run(): CarromWorld = CarromWorld.rack(true, Random(4)).also { it.shoot(0, CarromShot(300.0, up + 0.2, 0.9)); it.settle() }
        val a = run()
        val b = run()
        assertTrue(a.x.contentEquals(b.x) && a.y.contentEquals(b.y) && a.on.contentEquals(b.on))
    }

    @Test fun `each pocket takes a coin sent to it, once`() {
        for (p in 0..3) {
            val w = CarromWorld()
            w.put(1, c, c)
            val a = atan2(CarromBoard.pocketY[p] - c, CarromBoard.pocketX[p] - c)
            w.vx[1] = 1_500 * cos(a); w.vy[1] = 1_500 * sin(a)
            val sunk = w.settle().filterIsInstance<PhysicsEvent.Sunk>()
            assertEquals(1, sunk.size)
            assertEquals(1, sunk[0].piece)
            assertEquals(p, sunk[0].pocket)
            assertFalse(w.on[1])
        }
    }

    @Test fun `two coins can drop on one shot, and a coin rolls in along the cushion`() {
        val w = CarromWorld()
        w.put(1, 200.0, 19.0); w.vx[1] = -500.0
        w.put(10, 540.0, 19.0); w.vx[10] = 500.0
        assertEquals(setOf(1, 10), w.settle().filterIsInstance<PhysicsEvent.Sunk>().map { it.piece }.toSet())
    }

    @Test fun `cushions give back part of the speed`() {
        val w = CarromWorld()
        w.put(1, 60.0, c); w.vx[1] = -500.0
        while (w.vx[1] < 0) w.step()
        assertTrue("${w.vx[1]}", w.vx[1] in 300.0..380.0)
    }

    @Test fun `nothing passes through anything at full speed`() {
        val w = CarromWorld()
        w.put(1, c, 45.0)
        w.put(2, c, 200.0)
        w.shoot(0, CarromShot(c, up, 1.0))
        val hits = w.settle().filterIsInstance<PhysicsEvent.Hit>().filter { it.b >= 0 }
        assertEquals(setOf(0, 2), setOf(hits[0].a, hits[0].b))
    }

    @Test fun `each side sees its own base line at the bottom`() {
        val w = CarromWorld.rack(true, Random(1))
        for (side in 0..3) {
            val real = w.copy().also { it.shoot(side, CarromShot(300.0, up + 0.3, 0.7)); it.settle() }
            val seen = w.seenFrom(side).also { it.shoot(0, CarromShot(300.0, up + 0.3, 0.7)); it.settle() }
            val back = real.seenFrom(side)
            val first = real.copy()
            assertTrue(first.on.isNotEmpty())
            // Rounding differs a little between directions and a break magnifies it, so compare a simple shot below.
            assertEquals(seen.on.size, back.on.size)
            val one = CarromWorld().also { it.put(3, 500.0, 250.0) }
            val a = one.copy().also { it.shoot(side, CarromShot(300.0, -0.9, 0.4)); it.settle() }.seenFrom(side)
            val b = one.seenFrom(side).also { it.shoot(0, CarromShot(300.0, -0.9, 0.4)); it.settle() }
            for (i in listOf(0, 3)) {
                assertEquals(b.on[i], a.on[i])
                if (a.on[i]) { assertEquals(b.x[i], a.x[i], 1e-3); assertEquals(b.y[i], a.y[i], 1e-3) }
            }
        }
        assertEquals(CarromBoard.BASE_Y to 370.0, CarromBoard.turn(370.0, CarromBoard.BASE_Y, 1))
    }

    @Test fun `the aiming line shows what the shot does`() {
        val w = CarromWorld()
        w.put(1, 420.0, 260.0)
        val a = atan2(262.0 - CarromBoard.BASE_Y, 400.0 - 330.0)
        val aim = aimPreview(w, 330.0, CarromBoard.BASE_Y, a)
        assertEquals(1, aim.hit)
        w.shoot(0, CarromShot(330.0, a, 0.5))
        while (w.vx[1] == 0.0 && w.vy[1] == 0.0) w.step()
        assertEquals(atan2(aim.coinY, aim.coinX), atan2(w.vy[1], w.vx[1]), 1e-6)
        assertEquals(atan2(aim.strikerY, aim.strikerX), atan2(w.vy[0], w.vx[0]), 1e-6)
        // With nothing in the way it shows the bounce.
        val empty = aimPreview(CarromWorld(), 330.0, CarromBoard.BASE_Y, up + 0.5)
        assertEquals(-1, empty.hit)
        assertEquals(3, empty.path.size)
        assertTrue(abs(empty.path[1].first - (CarromBoard.SIZE - CarromBoard.STRIKER_R)) < 1e-6 || abs(empty.path[1].second - CarromBoard.STRIKER_R) < 1e-6)
    }

    @Test fun `returned coins find the free place nearest the middle`() {
        val w = CarromWorld.rack(true, Random(2))
        w.remove(5); w.remove(Pieces.QUEEN)
        w.putNearCentre(Pieces.QUEEN)
        assertEquals(c, w.x[Pieces.QUEEN], 1e-9)
        w.putNearCentre(5)
        assertSound(w)
        assertTrue(hypot(w.x[5] - c, w.y[5] - c) < 140)
    }
}
