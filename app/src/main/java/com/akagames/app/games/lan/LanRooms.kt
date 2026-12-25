package com.akagames.app.games.lan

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
import java.net.Inet4Address
import java.net.InetSocketAddress
import java.net.NetworkInterface
import java.net.ServerSocket
import java.net.Socket
import java.net.SocketTimeoutException
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger

/** How a game writes its messages, one per line of text. */
interface LanCodec<M : Any> {
    /** Sent now and then to show that this side is still there; never passed on to the game. */
    val ping: M

    /** The longest line taken from the other side. */
    val maxLine: Int
    fun encode(msg: M): String

    /** Null for anything that isn't a well-formed message. */
    fun decode(line: String): M?
}

/**
 * One phone-to-phone connection on the local network: a game's messages both ways, sent from a queue
 * so the game never waits on the network. Each side pings every few seconds; a connection that has
 * been silent for [Lan.QUIET_MS] is taken as lost. Callbacks run on the parent scope's dispatcher (the
 * main thread in the app).
 *
 * The same design as the older games' own copies; new games use this one.
 */
class LanConnection<M : Any>(
    private val socket: Socket,
    private val codec: LanCodec<M>,
    private val parent: CoroutineScope,
    private val onMessage: (M) -> Unit,
    private val onClosed: () -> Unit,
) {
    private val scope = CoroutineScope(SupervisorJob(parent.coroutineContext[Job]) + Dispatchers.IO)
    private val deliver = parent.coroutineContext.minusKey(Job)
    private val outbox = Channel<String>(Channel.UNLIMITED)
    private val closed = AtomicBoolean(false)
    private val quiet = AtomicBoolean(false)

    init {
        socket.tcpNoDelay = true
        socket.soTimeout = Lan.QUIET_MS.toInt()
        scope.launch { readLoop() }
        scope.launch { writeLoop() }
        scope.launch {
            while (isActive) {
                delay(Lan.PING_MS)
                send(codec.ping)
            }
        }
    }

    fun send(msg: M) {
        if (!closed.get()) outbox.trySend(codec.encode(msg))
    }

    /** Sends whatever is queued, and [last] if given, then closes without reporting a loss. */
    fun close(last: M? = null) {
        quiet.set(true)
        if (closed.get()) return
        if (last != null) outbox.trySend(codec.encode(last))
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
                val msg = codec.decode(line) ?: continue
                if (msg == codec.ping) continue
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
            if (buf.size() >= codec.maxLine) throw IOException("line too long")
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

/** The host's side: listens on the local network, on [port] if it is free, and gives each phone that connects a key. */
class LanServer<M : Any>(
    private val port: Int,
    private val codec: LanCodec<M>,
    private val scope: CoroutineScope,
    private val onMessage: (key: Int, M) -> Unit,
    private val onGone: (key: Int) -> Unit,
) {
    @Volatile private var server: ServerSocket? = null
    @Volatile private var stopped = false
    private val connections = mutableMapOf<Int, LanConnection<M>>()
    private val nextKey = AtomicInteger(1)
    private var acceptJob: Job? = null

    /** Starts listening and returns the port. */
    suspend fun start(): Int = withContext(Dispatchers.IO) {
        val socket = runCatching { ServerSocket().apply { reuseAddress = true; bind(InetSocketAddress(port)) } }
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
                    connections[key] = LanConnection(
                        client,
                        codec,
                        scope,
                        onMessage = { onMessage(key, it) },
                        onClosed = { if (connections.remove(key) != null) onGone(key) },
                    )
                }
            }
        }
        socket.localPort
    }

    fun send(key: Int, msg: M) {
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

/** The rooms of one game: the [port] it listens on (another is picked if that is taken) and how they are written down. */
class LanRooms<M : Any>(val port: Int, private val codec: LanCodec<M>) {
    fun server(scope: CoroutineScope, onMessage: (key: Int, M) -> Unit, onGone: (key: Int) -> Unit) = LanServer(port, codec, scope, onMessage, onGone)

    suspend fun connect(host: String, port: Int, scope: CoroutineScope, onMessage: (M) -> Unit, onClosed: () -> Unit): LanConnection<M> =
        LanConnection(openLanSocket(host, port, Lan.CONNECT_MS), codec, scope, onMessage, onClosed)

    /**
     * The room code friends type: the last two parts of the host's address as one 5-digit number
     * (phones on the same Wi-Fi share the first two), plus the port if it isn't the usual one.
     * 192.168.1.20 → "00276".
     */
    fun roomCode(address: String, port: Int = this.port): String? {
        val parts = address.split('.').map { it.toIntOrNull() ?: return null }
        if (parts.size != 4) return null
        val code = "%05d".format(Locale.ROOT, parts[2] * 256 + parts[3])
        return if (port == this.port) code else "$code:$port"
    }

    /**
     * The host and port for what a friend typed: a room code (completed with the first two parts of
     * [ownAddress]) or a full address like 192.168.1.20 or 192.168.1.20:47361.
     */
    fun parse(code: String, ownAddress: String?): Pair<String, Int>? {
        val text = code.trim().replace(" ", "")
        val head = text.substringBefore(':')
        val port = if (':' in text) text.substringAfter(':').toIntOrNull()?.takeIf { it in 1..65_535 } ?: return null else this.port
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

object Lan {
    const val PING_MS = 3_000L
    const val QUIET_MS = 12_000L
    const val CONNECT_MS = 6_000

    private val MOBILE = listOf("rmnet", "ccmni", "pdp", "v4-", "tun", "ppp", "dummy", "clat")

    /** This phone's private address on the Wi-Fi or its own hotspot; null when it isn't on one. */
    fun localAddress(): String? = runCatching {
        NetworkInterface.getNetworkInterfaces().toList()
            .filter { it.isUp && !it.isLoopback && MOBILE.none { prefix -> it.name.startsWith(prefix) } }
            .sortedBy { if (it.name.startsWith("wlan") || it.name.startsWith("ap") || it.name.startsWith("swlan")) 0 else 1 }
            .flatMap { it.inetAddresses.toList() }
            .filterIsInstance<Inet4Address>()
            .firstOrNull { it.isSiteLocalAddress }
            ?.hostAddress
    }.getOrNull()
}
