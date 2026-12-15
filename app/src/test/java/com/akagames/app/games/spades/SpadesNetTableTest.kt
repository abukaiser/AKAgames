package com.akagames.app.games.spades

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.asCoroutineDispatcher
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.concurrent.Executors
import kotlin.random.Random

/**
 * Four "phones" on one machine: a host with its [SpadesServer] and three friends connected over real
 * sockets on the loopback network. Each friend plays only from what its own phone is sent.
 */
class SpadesNetTableTest {
    private val main = Executors.newSingleThreadExecutor().asCoroutineDispatcher()

    private class Phone(val name: String) {
        var link: SpadesConnection? = null
        var lobby: SpadesMsg.Lobby? = null
        var table: SpadesMsg.Table? = null
        var rejected: String? = null
        val handsSeen = mutableSetOf<Card>()
    }

    @Test fun `three friends and a host play a whole game over the network`(): Unit = runBlocking(main) {
        val scope = CoroutineScope(SupervisorJob() + main)
        try {
            lateinit var host: SpadesHostTable
            val server = SpadesServer(scope, onMessage = { k, m -> host.onMessage(k, m) }, onGone = { host.onGone(it) })
            host = SpadesHostTable("Host", scope, Random(11), send = server::send, drop = server::drop, thinkMillis = 1, trickMillis = 1)
            val port = server.start()

            val phones = listOf(Phone("Sam"), Phone("Kim"), Phone("Lee"))
            for (p in phones) {
                p.link = SpadesNet.connect("127.0.0.1", port, scope, onMessage = { msg ->
                    when (msg) {
                        is SpadesMsg.Lobby -> p.lobby = msg
                        is SpadesMsg.Rejected -> p.rejected = msg.reason
                        is SpadesMsg.Table -> {
                            p.table = msg
                            val g = msg.game
                            // Never sees anyone else's cards.
                            assertTrue((1..3).all { g.hands[it].isEmpty() })
                            p.handsSeen += g.hands[0]
                            if (g.turn == 0 && !g.trickComplete) {
                                when (g.phase) {
                                    SpadesPhase.Bidding -> p.link!!.send(SpadesMsg.Bid(SpadesAi.bid(g, 0)))
                                    SpadesPhase.Playing -> p.link!!.send(SpadesMsg.Play(SpadesAi.choose(g, 0)))
                                    else -> Unit
                                }
                            }
                        }
                        else -> Unit
                    }
                }, onClosed = {})
                p.link!!.send(SpadesMsg.Hello(SpadesWire.PROTOCOL, p.name, "id-${p.name}"))
            }
            withTimeout(10_000) { while (host.view.value.waiting.size < 3) delay(10) }

            host.seatFriend(1, "id-Sam")
            host.seatFriend(2, "id-Kim")
            host.seatFriend(3, "id-Lee")
            withTimeout(5_000) { while (phones.any { it.lobby?.yourSeat == null }) delay(10) }
            assertEquals(listOf(1, 2, 3), phones.map { it.lobby!!.yourSeat })
            host.start()

            // The host plays its own seat; everyone else plays on their phones.
            withTimeout(60_000) {
                while (true) {
                    val g = host.view.value.game!!
                    when {
                        g.phase == SpadesPhase.GameOver -> break
                        g.phase == SpadesPhase.HandOver -> host.nextHand()
                        g.turn == 0 && g.phase == SpadesPhase.Bidding -> host.bid(SpadesAi.bid(g, 0))
                        g.turn == 0 && g.phase == SpadesPhase.Playing && !g.trickComplete -> host.play(SpadesAi.choose(g, 0))
                    }
                    delay(2)
                }
            }
            val end = host.view.value.game!!
            withTimeout(5_000) { while (phones.any { it.table?.game?.phase != SpadesPhase.GameOver }) delay(10) }
            // Kim is the host's partner; Sam and Lee are the opponents.
            assertEquals(end.scores, phones[1].table!!.game.scores)
            assertEquals(end.scores.reversed(), phones[0].table!!.game.scores)
            assertTrue(end.handNumber > 1)
            assertTrue(phones.all { it.rejected == null })

            // A fifth phone can't join a game in progress.
            val late = Phone("Late")
            late.link = SpadesNet.connect("127.0.0.1", port, scope, onMessage = { if (it is SpadesMsg.Rejected) late.rejected = it.reason }, onClosed = {})
            late.link!!.send(SpadesMsg.Hello(SpadesWire.PROTOCOL, "Late", "id-late"))
            withTimeout(5_000) { while (late.rejected == null) delay(10) }

            host.close()
            server.stop()
        } finally {
            withContext(main) { scope.cancel() }
        }
    }

    @Test fun `a dropped phone is noticed and can rejoin its seat`(): Unit = runBlocking(main) {
        val scope = CoroutineScope(SupervisorJob() + main)
        try {
            lateinit var host: SpadesHostTable
            val server = SpadesServer(scope, onMessage = { k, m -> host.onMessage(k, m) }, onGone = { host.onGone(it) })
            host = SpadesHostTable("Host", scope, Random(2), send = server::send, drop = server::drop, thinkMillis = 1, trickMillis = 1)
            val port = server.start()
            var table: SpadesMsg.Table? = null
            val first = SpadesNet.connect("127.0.0.1", port, scope, onMessage = {}, onClosed = {})
            first.send(SpadesMsg.Hello(SpadesWire.PROTOCOL, "Sam", "id-Sam"))
            withTimeout(5_000) { while (host.view.value.waiting.isEmpty()) delay(10) }
            host.seatFriend(2, "id-Sam")
            host.start()
            // The phone goes away without a word (closing the socket).
            first.close()
            withTimeout(5_000) { while ((host.seats()[2] as Seat.Friend).connected) delay(10) }

            val again = SpadesNet.connect("127.0.0.1", port, scope, onMessage = { if (it is SpadesMsg.Table) table = it }, onClosed = {})
            again.send(SpadesMsg.Hello(SpadesWire.PROTOCOL, "Sam", "id-Sam"))
            withTimeout(5_000) { while (table == null) delay(10) }
            assertEquals(Seat.Friend("Sam"), host.seats()[2])
            assertEquals(host.view.value.game!!.hands[2], table!!.game.hands[0])
            launch { host.close(); server.stop() }
        } finally {
            withContext(main) { scope.cancel() }
        }
    }
}
