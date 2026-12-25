package com.akagames.app.games.spades

import com.akagames.app.games.lan.openLanSocket
import java.io.IOException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.BufferedWriter
import java.io.InputStream
import java.io.OutputStreamWriter
import java.net.Inet4Address
import java.net.InetSocketAddress
import java.net.NetworkInterface
import java.net.ServerSocket
import java.net.Socket
import java.net.SocketTimeoutException
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger

/**
 * One phone-to-phone connection over the local network: [SpadesMsg] lines both ways, sent from a
 * queue so the game never waits on the network. Each side pings every few seconds; when nothing has
 * arrived for [SpadesNet.QUIET_MS] the connection is taken as lost. [onMessage] and [onClosed] are
 * called on [deliver]'s dispatcher (the main thread in the app).
 */
class SpadesConnection(
    private val socket: Socket,
    private val parent: CoroutineScope,
    private val onMessage: (SpadesMsg) -> Unit,
    private val onClosed: () -> Unit,
) {
    private val scope = CoroutineScope(SupervisorJob(parent.coroutineContext[Job]) + Dispatchers.IO)
    private val deliver = parent.coroutineContext.minusKey(Job)
    private val outbox = Channel<String>(Channel.UNLIMITED)
    private val closed = AtomicBoolean(false)
    /** Set when this side closes on purpose: [onClosed] is only for losing the other side. */
    private val quiet = AtomicBoolean(false)

    init {
        socket.tcpNoDelay = true
        socket.soTimeout = SpadesNet.QUIET_MS.toInt()
        scope.launch { readLoop() }
        scope.launch { writeLoop() }
        scope.launch {
            while (isActive) {
                delay(SpadesNet.PING_MS)
                send(SpadesMsg.Ping)
            }
        }
    }

    fun send(msg: SpadesMsg) {
        if (!closed.get()) outbox.trySend(SpadesWire.encode(msg))
    }

    /** Sends whatever is queued, and [last] if given, then closes. */
    fun close(last: SpadesMsg? = null) {
        quiet.set(true)
        if (closed.get()) return
        if (last != null) outbox.trySend(SpadesWire.encode(last))
        // The write loop closes the socket once the queue is sent; this is in case it can't.
        outbox.close()
        scope.launch { delay(1_500); shutdown(notify = false) }
    }

    private suspend fun writeLoop() {
        try {
            val out = BufferedWriter(OutputStreamWriter(socket.getOutputStream(), Charsets.UTF_8))
            for (line in outbox) {
                out.write(line)
                out.write("\n")
                if (outbox.isEmpty) out.flush()
            }
            out.flush()
        } catch (_: Exception) {
        }
        shutdown(notify = true)
    }

    private suspend fun readLoop() {
        try {
            val input = java.io.BufferedInputStream(socket.getInputStream())
            while (true) {
                val line = readLine(input) ?: break
                val msg = SpadesWire.decode(line) ?: continue
                if (msg == SpadesMsg.Ping) continue
                withContext(deliver) { if (!closed.get() && !quiet.get()) onMessage(msg) }
            }
        } catch (_: SocketTimeoutException) {
        } catch (_: Exception) {
        }
        shutdown(notify = true)
    }

    /** One line, at most [SpadesWire.MAX_LINE] bytes; null at the end of the stream. */
    private fun readLine(input: InputStream): String? {
        val buf = java.io.ByteArrayOutputStream()
        while (true) {
            val b = input.read()
            if (b < 0) return if (buf.size() > 0) buf.toString("UTF-8") else null
            if (b == '\n'.code) return buf.toString("UTF-8")
            if (buf.size() >= SpadesWire.MAX_LINE) throw IOException("line too long")
            buf.write(b)
        }
    }

    private fun shutdown(notify: Boolean) {
        if (!closed.compareAndSet(false, true)) return
        runCatching { socket.close() }
        outbox.close()
        if (notify && !quiet.get()) parent.launch(deliver) { onClosed() }
        scope.cancel()
    }
}

/**
 * The host's side: listens on the local network and hands each phone that connects a key.
 * Messages and losses are passed on with that key, ready for [SpadesHostTable].
 */
class SpadesServer(
    private val scope: CoroutineScope,
    private val onMessage: (key: Int, SpadesMsg) -> Unit,
    private val onGone: (key: Int) -> Unit,
) {
    @Volatile private var server: ServerSocket? = null
    @Volatile private var stopped = false
    private val connections = mutableMapOf<Int, SpadesConnection>()
    private val nextKey = AtomicInteger(1)
    private var acceptJob: Job? = null

    /** Starts listening, on [SpadesNet.PORT] if free, and returns the port. */
    suspend fun start(): Int = withContext(Dispatchers.IO) {
        val socket = runCatching { ServerSocket().apply { reuseAddress = true; bind(InetSocketAddress(SpadesNet.PORT)) } }
            .getOrElse { ServerSocket(0) }
        server = socket
        // Closed again before it had even opened: don't go on listening.
        if (stopped) {
            socket.close()
            throw IOException("Closed before it opened")
        }
        acceptJob = scope.launch(Dispatchers.IO) {
            while (isActive) {
                val client = runCatching { socket.accept() }.getOrNull() ?: break
                val key = nextKey.getAndIncrement()
                withContext(scope.coroutineContext.minusKey(Job)) {
                    connections[key] = SpadesConnection(
                        client,
                        scope,
                        onMessage = { onMessage(key, it) },
                        onClosed = { if (connections.remove(key) != null) onGone(key) },
                    )
                }
            }
        }
        socket.localPort
    }

    fun send(key: Int, msg: SpadesMsg) {
        connections[key]?.send(msg)
    }

    /** Closes one phone's connection, after a final message already queued. */
    fun drop(key: Int) {
        connections.remove(key)?.close()
    }

    fun stop() {
        stopped = true
        acceptJob?.cancel()
        runCatching { server?.close() }
        connections.values.forEach { it.close() }
        connections.clear()
    }
}

object SpadesNet {
    /** The port a table listens on (another is picked if it's taken). */
    const val PORT = 47_321
    const val PING_MS = 3_000L
    /** A connection that has been silent this long has dropped. */
    const val QUIET_MS = 12_000L
    const val CONNECT_MS = 6_000

    /** Mobile data and VPN interfaces, whose addresses friends on the Wi-Fi can't reach. */
    private val MOBILE = listOf("rmnet", "ccmni", "pdp", "v4-", "tun", "ppp", "dummy", "clat")

    /** Opens a connection to a table at [host]:[port]; throws if it can't be reached. */
    suspend fun connect(
        host: String,
        port: Int,
        scope: CoroutineScope,
        onMessage: (SpadesMsg) -> Unit,
        onClosed: () -> Unit,
    ): SpadesConnection {
        val socket = openLanSocket(host, port, CONNECT_MS)
        return SpadesConnection(socket, scope, onMessage, onClosed)
    }

    /**
     * This phone's address on the local network (Wi-Fi or its own hotspot), for friends who type it
     * in. Private addresses only; null when the phone isn't on a local network.
     */
    fun localAddress(): String? = runCatching {
        NetworkInterface.getNetworkInterfaces().toList()
            .filter { it.isUp && !it.isLoopback && MOBILE.none { prefix -> it.name.startsWith(prefix) } }
            .sortedBy { if (it.name.startsWith("wlan") || it.name.startsWith("ap") || it.name.startsWith("swlan")) 0 else 1 }
            .flatMap { it.inetAddresses.toList() }
            .filterIsInstance<Inet4Address>()
            .firstOrNull { it.isSiteLocalAddress }
            ?.hostAddress
    }.getOrNull()

    /**
     * What a friend types to join: the address, with the port only when it isn't the usual one.
     * [parse] reads it back, accepting spaces and a missing port.
     */
    fun joinCode(address: String, port: Int) = if (port == PORT) address else "$address:$port"

    fun parse(code: String): Pair<String, Int>? {
        val text = code.trim().replace(" ", "")
        val host = text.substringBefore(':')
        val port = if (':' in text) text.substringAfter(':').toIntOrNull() ?: return null else PORT
        val parts = host.split('.')
        if (parts.size != 4 || parts.any { p -> p.toIntOrNull()?.let { it in 0..255 } != true }) return null
        if (port !in 1..65_535) return null
        return host to port
    }
}
