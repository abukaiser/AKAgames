package com.akagames.app.games.lan

import com.akagames.app.FakeRecordStore
import com.akagames.app.games.hazari.FriendsStep
import com.akagames.app.games.hazari.HazariFriendsViewModel
import com.akagames.app.games.hazari.HazariLevel
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.asCoroutineDispatcher
import kotlinx.coroutines.async
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import java.net.InetSocketAddress
import java.net.ServerSocket
import java.net.Socket
import java.util.concurrent.Executors
import kotlin.random.Random

/** Joining a room that never answers, and giving up on it. */
@OptIn(ExperimentalCoroutinesApi::class)
class LanSocketTest {
    private val main = Executors.newSingleThreadExecutor().asCoroutineDispatcher()

    @Before fun setUp() = Dispatchers.setMain(main)
    @After fun tearDown() = Dispatchers.resetMain()

    /** An address that takes no more connections and never says so, as a phone that has left the Wi-Fi does. */
    private suspend fun silent(block: suspend (port: Int) -> Unit) {
        val server = ServerSocket(0, 1)
        val waiting = ArrayList<Socket>()
        try {
            withContext(Dispatchers.IO) {
                do {
                    val s = Socket().also { waiting += it }
                    val taken = runCatching { s.connect(InetSocketAddress("127.0.0.1", server.localPort), 200) }.isSuccess
                } while (taken && waiting.size < 20)
            }
            block(server.localPort)
        } finally {
            waiting.forEach { it.close() }
            server.close()
        }
    }

    @Test fun `cancelling gives up at once`() = runBlocking(main) {
        silent { port ->
            val job = async { openLanSocket("127.0.0.1", port, 6_000) }
            delay(200)
            assertTrue("still trying", job.isActive)
            withTimeout(1_000) { job.cancelAndJoin() }
        }
    }

    @Test fun `failing is null, being cancelled is passed on`() = runBlocking(main) {
        assertNull(orNullOnFailure { openLanSocket("127.0.0.1", 1, 1_000) })
        var passedOn = false
        try { orNullOnFailure<Unit> { throw CancellationException() } } catch (_: CancellationException) { passedOn = true }
        assertTrue(passedOn)
    }

    @Test fun `giving up on a silent room leaves the player's own next room open`() = runBlocking(main) {
        silent { port ->
            val vm = HazariFriendsViewModel(FakeRecordStore(), Random(1), discovery = null, localAddress = { "192.168.1.30" })
            try {
                vm.open()
                assertTrue(vm.join("127.0.0.1:$port", "Sam", "", "sam"))
                delay(200)
                vm.back()
                vm.host("Sam", "", 500, HazariLevel.Easy, 0)
                // Longer than a connection is waited for.
                delay(7_000)
                assertEquals(FriendsStep.Hosting, vm.friends.value.step)
            } finally {
                vm.close()
            }
        }
    }
}
