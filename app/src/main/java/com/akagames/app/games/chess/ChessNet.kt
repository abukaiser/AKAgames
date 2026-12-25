package com.akagames.app.games.chess

import com.akagames.app.games.carrom.CarromNet
import com.akagames.app.games.lan.openLanSocket
import java.io.IOException
import java.util.Locale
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
import java.net.InetSocketAddress
import java.net.ServerSocket
import java.net.Socket
import java.net.SocketTimeoutException
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger

/**
 * One phone-to-phone connection on the local network: [ChessMsg] lines both ways, sent from a
 * queue so the game never waits on the network. Each side pings every few seconds; a connection
 * that has been silent for [ChessNet.QUIET_MS] is taken as lost. Callbacks run on the parent
 * scope's dispatcher (the main thread in the app). The same design as Carrom's and the card games' friends tables.
 */
class ChessConnection(
    private val socket: Socket,
    private val parent: CoroutineScope,
    private val onMessage: (ChessMsg) -> Unit,
    private val onClosed: () -> Unit,
) {
    private val scope = CoroutineScope(SupervisorJob(parent.coroutineContext[Job]) + Dispatchers.IO)
    private val deliver = parent.coroutineContext.minusKey(Job)
    private val outbox = Channel<String>(Channel.UNLIMITED)
    private val closed = AtomicBoolean(false)
    private val quiet = AtomicBoolean(false)

    init {
        socket.tcpNoDelay = true
        socket.soTimeout = ChessNet.QUIET_MS.toInt()
        scope.launch { readLoop() }
        scope.launch { writeLoop() }
        scope.launch {
            while (isActive) {
                delay(ChessNet.PING_MS)
                send(ChessMsg.Ping)
            }
        }
    }

    fun send(msg: ChessMsg) {
        if (!closed.get()) outbox.trySend(ChessWire.encode(msg))
    }

    /** Sends whatever is queued, and [last] if given, then closes without reporting a loss. */
    fun close(last: ChessMsg? = null) {
        quiet.set(true)
        if (closed.get()) return
        if (last != null) outbox.trySend(ChessWire.encode(last))
        outbox.close()
        scope.launch { delay(1_500); shutdown(notify = false) }
    }

    /** Breaks the connection off as a lost network would, for tests. */
    internal fun cut() { runCatching { socket.close() } }

    @OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)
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
                val msg = ChessWire.decode(line) ?: continue
                if (msg == ChessMsg.Ping) continue
                // Nothing more once this side has said goodbye, even if it is still on its way.
                withContext(deliver) { if (!closed.get() && !quiet.get()) onMessage(msg) }
            }
        } catch (_: SocketTimeoutException) {
        } catch (_: Exception) {
        }
        shutdown(notify = true)
    }

    private fun readLine(input: InputStream): String? {
        val buf = java.io.ByteArrayOutputStream()
        while (true) {
            val b = input.read()
            if (b < 0) return if (buf.size() > 0) buf.toString("UTF-8") else null
            if (b == '\n'.code) return buf.toString("UTF-8")
            if (buf.size() >= ChessWire.MAX_LINE) throw IOException("line too long")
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

/** The host's side: listens on the local network and gives each phone that connects a key. */
class ChessServer(
    private val scope: CoroutineScope,
    private val onMessage: (key: Int, ChessMsg) -> Unit,
    private val onGone: (key: Int) -> Unit,
) {
    @Volatile private var server: ServerSocket? = null
    @Volatile private var stopped = false
    private val connections = mutableMapOf<Int, ChessConnection>()
    private val nextKey = AtomicInteger(1)
    private var acceptJob: Job? = null

    /** Starts listening, on [ChessNet.PORT] if free, and returns the port. */
    suspend fun start(): Int = withContext(Dispatchers.IO) {
        val socket = runCatching { ServerSocket().apply { reuseAddress = true; bind(InetSocketAddress(ChessNet.PORT)) } }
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
                    connections[key] = ChessConnection(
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

    fun send(key: Int, msg: ChessMsg) {
        connections[key]?.send(msg)
    }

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

object ChessNet {
    /** The port a Chess room listens on (another is picked if it's taken); the other games use their own. */
    const val PORT = 47_351
    const val PING_MS = 3_000L
    const val QUIET_MS = 12_000L
    const val CONNECT_MS = 6_000

    suspend fun connect(host: String, port: Int, scope: CoroutineScope, onMessage: (ChessMsg) -> Unit, onClosed: () -> Unit): ChessConnection {
        val socket = openLanSocket(host, port, CONNECT_MS)
        return ChessConnection(socket, scope, onMessage, onClosed)
    }

    /** This phone's private address on the Wi-Fi or its own hotspot; null when it isn't on one. */
    fun localAddress(): String? = CarromNet.localAddress()

    /**
     * The room code friends type: the last two parts of the host's address as one 5-digit number
     * (phones on the same Wi-Fi share the first two), plus the port if it isn't the usual one.
     * 192.168.1.20 → "00276".
     */
    fun roomCode(address: String, port: Int): String? {
        val parts = address.split('.').map { it.toIntOrNull() ?: return null }
        if (parts.size != 4) return null
        val code = "%05d".format(Locale.ROOT, parts[2] * 256 + parts[3])
        return if (port == PORT) code else "$code:$port"
    }

    /**
     * The host and port for what a friend typed: a room code (completed with the first two parts of
     * [ownAddress]) or a full address like 192.168.1.20 or 192.168.1.20:47351.
     */
    fun parse(code: String, ownAddress: String?): Pair<String, Int>? {
        val text = code.trim().replace(" ", "")
        val head = text.substringBefore(':')
        val port = if (':' in text) text.substringAfter(':').toIntOrNull()?.takeIf { it in 1..65_535 } ?: return null else PORT
        if (head.matches(Regex("\\d{1,5}"))) {
            val v = head.toInt().takeIf { it in 0..65_535 } ?: return null
            val own = ownAddress?.split('.')?.takeIf { it.size == 4 } ?: return null
            return "${own[0]}.${own[1]}.${v / 256}.${v % 256}" to port
        }
        val parts = head.split('.')
        if (parts.size != 4 || parts.any { p -> p.toIntOrNull()?.let { it in 0..255 } != true }) return null
        return head to port
    }
}
