package com.akagames.app.games.carrom

import android.content.Context
import android.net.nsd.NsdManager
import android.net.nsd.NsdServiceInfo
import android.os.Handler
import android.os.Looper
import com.akagames.app.games.spades.FoundTable

/**
 * Finds Carrom rooms on the same Wi-Fi (or hotspot) with Android's built-in network service discovery,
 * and announces the host's table the same way. Nothing leaves the local network, and it needs no
 * extra permission. Callbacks arrive on the main thread. Rooms use their own service type, so
 * the card games' rooms never show up in Carrom's list, nor Carrom's in theirs.
 */
class CarromDiscovery(context: Context) {
    /** Null where the phone has no discovery service: friends can still type the address. */
    private val nsd = context.applicationContext.getSystemService(Context.NSD_SERVICE) as? NsdManager
    private val main = Handler(Looper.getMainLooper())

    private var registration: NsdManager.RegistrationListener? = null
    private var discovery: NsdManager.DiscoveryListener? = null
    private val found = linkedMapOf<String, FoundTable>()
    private val toResolve = ArrayDeque<NsdServiceInfo>()
    private var resolving = false
    private var onFound: ((List<FoundTable>) -> Unit)? = null

    /** Announces a table called [name] on [port]. */
    fun advertise(name: String, port: Int) {
        stopAdvertising()
        val info = NsdServiceInfo().apply {
            serviceName = name.take(60)
            serviceType = SERVICE_TYPE
            setPort(port)
        }
        val listener = object : NsdManager.RegistrationListener {
            override fun onServiceRegistered(info: NsdServiceInfo) = Unit
            override fun onRegistrationFailed(info: NsdServiceInfo, error: Int) = Unit
            override fun onServiceUnregistered(info: NsdServiceInfo) = Unit
            override fun onUnregistrationFailed(info: NsdServiceInfo, error: Int) = Unit
        }
        registration = listener
        runCatching { nsd?.registerService(info, NsdManager.PROTOCOL_DNS_SD, listener) }
    }

    fun stopAdvertising() {
        registration?.let { runCatching { nsd?.unregisterService(it) } }
        registration = null
    }

    /** Looks for tables; [onChange] gets the whole list each time it changes. */
    fun browse(onChange: (List<FoundTable>) -> Unit) {
        stopBrowsing()
        onFound = onChange
        found.clear()
        onChange(emptyList())
        val listener = object : NsdManager.DiscoveryListener {
            override fun onDiscoveryStarted(type: String) = Unit
            override fun onDiscoveryStopped(type: String) = Unit
            override fun onStartDiscoveryFailed(type: String, error: Int) = Unit
            override fun onStopDiscoveryFailed(type: String, error: Int) = Unit
            override fun onServiceFound(info: NsdServiceInfo) {
                main.post {
                    if (discovery !== this) return@post
                    toResolve.addLast(info)
                    resolveNext()
                }
            }
            override fun onServiceLost(info: NsdServiceInfo) {
                main.post {
                    if (discovery !== this) return@post
                    if (found.remove(info.serviceName) != null) publish()
                }
            }
        }
        discovery = listener
        runCatching { nsd?.discoverServices(SERVICE_TYPE, NsdManager.PROTOCOL_DNS_SD, listener) }
    }

    fun stopBrowsing() {
        discovery?.let { runCatching { nsd?.stopServiceDiscovery(it) } }
        discovery = null
        onFound = null
        toResolve.clear()
    }

    fun stop() {
        stopBrowsing()
        stopAdvertising()
    }

    private fun publish() {
        onFound?.invoke(found.values.toList())
    }

    /** Older Androids resolve one service at a time, so they queue. */
    @Suppress("DEPRECATION")
    private fun resolveNext() {
        if (resolving) return
        val info = toResolve.removeFirstOrNull() ?: return
        val manager = nsd ?: return
        resolving = true
        val current = discovery
        runCatching {
            manager.resolveService(info, object : NsdManager.ResolveListener {
                override fun onResolveFailed(info: NsdServiceInfo, error: Int) {
                    main.post { resolving = false; resolveNext() }
                }
                override fun onServiceResolved(info: NsdServiceInfo) {
                    main.post {
                        resolving = false
                        val host = info.host?.hostAddress
                        if (discovery === current && current != null && host != null && ':' !in host) {
                            found[info.serviceName] = FoundTable(info.serviceName, host, info.port)
                            publish()
                        }
                        resolveNext()
                    }
                }
            })
        }.onFailure { resolving = false }
    }

    companion object {
        const val SERVICE_TYPE = "_akacarrom._tcp."
    }
}
