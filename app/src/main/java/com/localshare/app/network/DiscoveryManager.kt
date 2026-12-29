package com.localshare.app.network

import android.content.Context
import android.net.nsd.NsdManager
import android.net.nsd.NsdServiceInfo
import android.net.wifi.WifiManager
import android.util.Log
import com.localshare.app.data.DeviceMode
import com.localshare.app.data.PeerDevice
import com.localshare.app.data.PresenceBeacon
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.serialization.encodeToString
import java.net.DatagramPacket
import java.net.DatagramSocket
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.MulticastSocket
import java.util.concurrent.ConcurrentHashMap

/**
 * Discovers open Local Share instances on the same Wi-Fi network in real time using:
 * 1. UDP subnet broadcast + multicast beacons (instant live status updates every 1.5s)
 * 2. Android NSD (mDNS) registration + discovery with TCP status fallback for routers
 *    that filter UDP broadcast packets.
 */
class DiscoveryManager(
    private val context: Context,
    private val localDeviceId: String,
    private val transferClient: TransferClient,
    private val beaconProvider: () -> PresenceBeacon
) {
    private val peersMap = ConcurrentHashMap<String, PeerDevice>()
    private val nsdEndpoints = ConcurrentHashMap<String, Pair<String, Int>>()
    private val _peers = MutableStateFlow<List<PeerDevice>>(emptyList())
    val peers: StateFlow<List<PeerDevice>> = _peers.asStateFlow()

    private var scope: CoroutineScope? = null
    private var listenJob: Job? = null
    private var broadcastJob: Job? = null
    private var pruneJob: Job? = null
    private var multicastSocket: MulticastSocket? = null
    private var multicastLock: WifiManager.MulticastLock? = null

    private val nsdManager: NsdManager? =
        context.getSystemService(Context.NSD_SERVICE) as? NsdManager
    private var registrationListener: NsdManager.RegistrationListener? = null
    private var discoveryListener: NsdManager.DiscoveryListener? = null

    fun start(coroutineScope: CoroutineScope) {
        if (listenJob?.isActive == true) return
        scope = coroutineScope
        acquireMulticastLock()
        startUdpListener(coroutineScope)
        startUdpBroadcaster(coroutineScope)
        startPrunerAndNsdRefresher(coroutineScope)
        startNsd()
    }

    fun sendImmediateBeacon() {
        val currentScope = scope ?: return
        currentScope.launch(Dispatchers.IO) {
            broadcastPacket(beaconProvider())
        }
    }

    fun upsertManualPeer(peer: PeerDevice) {
        if (peer.id == localDeviceId) return
        peersMap[peer.id] = peer.copy(lastSeenMs = System.currentTimeMillis())
        nsdEndpoints[peer.id] = peer.ipAddress to peer.transferPort
        publishSortedPeers()
    }

    fun stop() {
        val byeBeacon = beaconProvider().copy(bye = true)
        scope?.launch(Dispatchers.IO) {
            broadcastPacket(byeBeacon)
        }
        stopNsd()
        listenJob?.cancel()
        broadcastJob?.cancel()
        pruneJob?.cancel()
        listenJob = null
        broadcastJob = null
        pruneJob = null
        runCatching { multicastSocket?.close() }
        multicastSocket = null
        releaseMulticastLock()
    }

    private fun acquireMulticastLock() {
        try {
            val wifiManager = context.applicationContext.getSystemService(Context.WIFI_SERVICE) as? WifiManager
            val lock = wifiManager?.createMulticastLock("LocalShareDiscoveryLock")?.apply {
                setReferenceCounted(false)
                acquire()
            }
            multicastLock = lock
        } catch (e: Exception) {
            Log.w(TAG, "Unable to acquire Wi-Fi multicast lock: ${e.message}")
        }
    }

    private fun releaseMulticastLock() {
        runCatching {
            if (multicastLock?.isHeld == true) {
                multicastLock?.release()
            }
        }
        multicastLock = null
    }

    private fun startUdpListener(coroutineScope: CoroutineScope) {
        listenJob = coroutineScope.launch(Dispatchers.IO) {
            var socket: MulticastSocket? = null
            try {
                socket = MulticastSocket(null).apply {
                    reuseAddress = true
                    broadcast = true
                    bind(InetSocketAddress(NetworkUtils.DISCOVERY_PORT))
                }
                multicastSocket = socket

                val group = InetAddress.getByName(NetworkUtils.MULTICAST_GROUP)
                val ifaces = NetworkUtils.getActiveMulticastInterfaces()
                if (ifaces.isEmpty()) {
                    runCatching {
                        @Suppress("DEPRECATION")
                        socket.joinGroup(group)
                    }
                } else {
                    for (iface in ifaces) {
                        runCatching {
                            socket.joinGroup(InetSocketAddress(group, NetworkUtils.DISCOVERY_PORT), iface)
                        }
                    }
                }

                val buffer = ByteArray(8192)
                while (isActive && !socket.isClosed) {
                    val packet = DatagramPacket(buffer, buffer.size)
                    socket.receive(packet)
                    val senderIp = packet.address?.hostAddress ?: continue
                    val payload = String(packet.data, packet.offset, packet.length, Charsets.UTF_8)
                    val beacon = runCatching {
                        TransferProtocol.json.decodeFromString<PresenceBeacon>(payload)
                    }.getOrNull() ?: continue

                    if (beacon.id == localDeviceId) continue

                    if (beacon.bye) {
                        peersMap.remove(beacon.id)
                    } else {
                        peersMap[beacon.id] = PeerDevice(
                            id = beacon.id,
                            name = beacon.name,
                            ipAddress = senderIp,
                            transferPort = beacon.transferPort,
                            deviceType = beacon.deviceType,
                            mode = beacon.mode,
                            pendingItemName = beacon.pendingItemName,
                            pendingItemType = beacon.pendingItemType,
                            pendingFileCount = beacon.pendingFileCount,
                            pendingTotalBytes = beacon.pendingTotalBytes,
                            appVersion = beacon.appVersion,
                            lastSeenMs = System.currentTimeMillis()
                        )
                    }
                    publishSortedPeers()
                }
            } catch (e: Exception) {
                if (isActive) {
                    Log.w(TAG, "UDP discovery listener stopped: ${e.message}")
                }
            } finally {
                runCatching { socket?.close() }
            }
        }
    }

    private fun startUdpBroadcaster(coroutineScope: CoroutineScope) {
        broadcastJob = coroutineScope.launch(Dispatchers.IO) {
            while (isActive) {
                broadcastPacket(beaconProvider())
                delay(BEACON_INTERVAL_MS)
            }
        }
    }

    private fun broadcastPacket(beacon: PresenceBeacon) {
        val bytes = TransferProtocol.json.encodeToString(beacon).toByteArray(Charsets.UTF_8)
        val targets = NetworkUtils.getBroadcastAddresses()
        DatagramSocket().use { socket ->
            socket.broadcast = true
            for (target in targets) {
                runCatching {
                    val dp = DatagramPacket(bytes, bytes.size, target, NetworkUtils.DISCOVERY_PORT)
                    socket.send(dp)
                }
            }
        }
    }

    private fun startPrunerAndNsdRefresher(coroutineScope: CoroutineScope) {
        pruneJob = coroutineScope.launch(Dispatchers.IO) {
            while (isActive) {
                delay(2_500L)
                val now = System.currentTimeMillis()

                // Poll any NSD / manually added endpoints that haven't sent a recent UDP packet
                for ((key, endpoint) in nsdEndpoints.entries.toList()) {
                    val existing = peersMap[key]
                    if (existing == null || now - existing.lastSeenMs > 3_500L) {
                        val refreshed = transferClient.queryPeerStatus(endpoint.first, endpoint.second)
                        if (refreshed != null && refreshed.id != localDeviceId) {
                            peersMap[refreshed.id] = refreshed
                        } else if (existing != null && now - existing.lastSeenMs > PEER_TIMEOUT_MS) {
                            nsdEndpoints.remove(key)
                        }
                    }
                }

                var changed = false
                for ((id, peer) in peersMap.entries.toList()) {
                    if (now - peer.lastSeenMs > PEER_TIMEOUT_MS) {
                        peersMap.remove(id)
                        changed = true
                    }
                }
                if (changed || nsdEndpoints.isNotEmpty()) {
                    publishSortedPeers()
                }
            }
        }
    }

    private fun startNsd() {
        val mgr = nsdManager ?: return
        val beacon = beaconProvider()
        val serviceInfo = NsdServiceInfo().apply {
            serviceName = "LocalShare-${localDeviceId.take(6)}"
            serviceType = NetworkUtils.NSD_SERVICE_TYPE
            port = beacon.transferPort
        }

        val regListener = object : NsdManager.RegistrationListener {
            override fun onServiceRegistered(info: NsdServiceInfo) = Unit
            override fun onRegistrationFailed(info: NsdServiceInfo, errorCode: Int) {
                Log.w(TAG, "NSD registration failed: $errorCode")
            }
            override fun onServiceUnregistered(info: NsdServiceInfo) = Unit
            override fun onUnregistrationFailed(info: NsdServiceInfo, errorCode: Int) = Unit
        }
        registrationListener = regListener
        runCatching {
            mgr.registerService(serviceInfo, NsdManager.PROTOCOL_DNS_SD, regListener)
        }

        val discListener = object : NsdManager.DiscoveryListener {
            override fun onStartDiscoveryFailed(serviceType: String, errorCode: Int) = Unit
            override fun onStopDiscoveryFailed(serviceType: String, errorCode: Int) = Unit
            override fun onDiscoveryStarted(serviceType: String) = Unit
            override fun onDiscoveryStopped(serviceType: String) = Unit

            override fun onServiceFound(serviceInfo: NsdServiceInfo) {
                if (serviceInfo.serviceName.contains(localDeviceId.take(6))) return
                runCatching {
                    @Suppress("DEPRECATION")
                    mgr.resolveService(
                        serviceInfo,
                        object : NsdManager.ResolveListener {
                            override fun onResolveFailed(info: NsdServiceInfo, errorCode: Int) = Unit
                            override fun onServiceResolved(info: NsdServiceInfo) {
                                @Suppress("DEPRECATION")
                                val host = info.host?.hostAddress ?: return
                                val port = info.port
                                scope?.launch(Dispatchers.IO) {
                                    val peer = transferClient.queryPeerStatus(host, port)
                                    if (peer != null && peer.id != localDeviceId) {
                                        peersMap[peer.id] = peer
                                        nsdEndpoints[peer.id] = host to port
                                        publishSortedPeers()
                                    }
                                }
                            }
                        }
                    )
                }
            }

            override fun onServiceLost(serviceInfo: NsdServiceInfo) = Unit
        }
        discoveryListener = discListener
        runCatching {
            mgr.discoverServices(NetworkUtils.NSD_SERVICE_TYPE, NsdManager.PROTOCOL_DNS_SD, discListener)
        }
    }

    private fun stopNsd() {
        val mgr = nsdManager ?: return
        registrationListener?.let { listener ->
            runCatching { mgr.unregisterService(listener) }
        }
        discoveryListener?.let { listener ->
            runCatching { mgr.stopServiceDiscovery(listener) }
        }
        registrationListener = null
        discoveryListener = null
    }

    private fun publishSortedPeers() {
        val sorted = peersMap.values.sortedWith(
            compareBy<PeerDevice>(
                { modePriority(it.mode) },
                { it.name.lowercase() }
            )
        )
        _peers.value = sorted
    }

    private fun modePriority(mode: DeviceMode): Int = when (mode) {
        DeviceMode.WAITING_TO_RECEIVE -> 0
        DeviceMode.WAITING_TO_SEND -> 1
        DeviceMode.TRANSFERRING -> 2
        DeviceMode.IDLE -> 3
    }

    companion object {
        private const val TAG = "DiscoveryManager"
        private const val BEACON_INTERVAL_MS = 1_500L
        private const val PEER_TIMEOUT_MS = 7_500L
    }
}
