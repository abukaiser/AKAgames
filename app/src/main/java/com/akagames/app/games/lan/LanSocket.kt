package com.akagames.app.games.lan

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.asExecutor
import kotlinx.coroutines.suspendCancellableCoroutine
import java.net.InetSocketAddress
import java.net.Socket
import kotlin.coroutines.resumeWithException

/**
 * Opens a connection to a friend's phone at [host]:[port], for every game played over Wi-Fi; throws
 * if it can't be reached within [timeoutMs].
 *
 * Cancelling gives up at once rather than when the time is up, and the socket is closed whichever way
 * it ends, so a player who pressed Cancel leaves nothing behind on either phone.
 */
@OptIn(ExperimentalCoroutinesApi::class)
suspend fun openLanSocket(host: String, port: Int, timeoutMs: Int): Socket = suspendCancellableCoroutine { waiting ->
    val socket = Socket()
    fun close() { runCatching { socket.close() } }
    waiting.invokeOnCancellation { close() }
    // Connecting blocks and can't be interrupted; closing the socket is what ends it.
    Dispatchers.IO.asExecutor().execute {
        try {
            socket.connect(InetSocketAddress(host, port), timeoutMs)
            waiting.resume(socket) { _, _, _ -> close() }
        } catch (e: Exception) {
            close()
            if (waiting.isActive) waiting.resumeWithException(e)
        }
    }
}

/**
 * [block]'s result, or null if it failed. Unlike `runCatching`, being cancelled is not a failure: it
 * is passed on, so a job the player has given up on stops here instead of reporting a problem.
 */
suspend inline fun <T : Any> orNullOnFailure(block: () -> T): T? = try {
    block()
} catch (e: CancellationException) {
    throw e
} catch (_: Exception) {
    null
}
