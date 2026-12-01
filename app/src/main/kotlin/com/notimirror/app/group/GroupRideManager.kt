package com.notimirror.app.group

import android.content.Context
import android.net.ConnectivityManager
import android.net.wifi.WifiManager
import android.util.Log
import com.notimirror.app.model.BeaconType
import com.notimirror.app.model.GroupBeaconPacket
import com.notimirror.app.model.GroupMember
import com.notimirror.app.model.GroupPacket
import com.notimirror.app.model.GroupVoicePacket
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.channels.BufferOverflow
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.io.BufferedReader
import java.io.BufferedWriter
import java.io.InputStreamReader
import java.io.OutputStreamWriter
import java.net.Inet4Address
import java.net.InetSocketAddress
import java.net.NetworkInterface
import java.net.ServerSocket
import java.net.Socket
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap

enum class GroupStatus {
    IDLE,
    HOSTING,
    CONNECTING,
    CONNECTED
}

class GroupRideManager(private val context: Context? = null) {

    companion object {
        private const val TAG = "GroupRideManager"
        const val TCP_PORT = 45454
        private const val SOCKET_TIMEOUT_MS = 12_000
        private const val HEARTBEAT_INTERVAL_MS = 4_000L

        fun extractHostIpFromQr(raw: String): String {
            val trimmed = raw.trim()
            return trimmed
                .removePrefix("http://")
                .removePrefix("https://")
                .substringBefore("/")
                .substringBefore(":")
                .trim()
        }
    }

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
        isLenient = true
    }

    private val myId = UUID.randomUUID().toString().take(8)

    private val _status = MutableStateFlow(GroupStatus.IDLE)
    val status: StateFlow<GroupStatus> = _status.asStateFlow()

    private val _localIp = MutableStateFlow<String?>(null)
    val localIp: StateFlow<String?> = _localIp.asStateFlow()

    private val _members = MutableStateFlow<List<GroupMember>>(emptyList())
    val members: StateFlow<List<GroupMember>> = _members.asStateFlow()

    private val _incomingBeacons = MutableSharedFlow<GroupBeaconPacket>(extraBufferCapacity = 32)
    val incomingBeacons: SharedFlow<GroupBeaconPacket> = _incomingBeacons.asSharedFlow()

    private val _incomingVoice = MutableSharedFlow<GroupVoicePacket>(extraBufferCapacity = 16)
    val incomingVoice: SharedFlow<GroupVoicePacket> = _incomingVoice.asSharedFlow()

    private var serverSocket: ServerSocket? = null
    private var clientSocket: Socket? = null
    private var clientSendChannel: Channel<String>? = null
    private var wifiLock: WifiManager.WifiLock? = null

    private var mainJob: Job? = null

    private val connectedClients = ConcurrentHashMap<String, ClientSession>()

    private val webIntercomServer = WebIntercomServer(
        onBeaconFromWeb = { beacon ->
            _incomingBeacons.tryEmit(beacon)
            if (_status.value == GroupStatus.HOSTING) {
                broadcastFromHost(GroupPacket.BeaconEvent(beacon), excludeSessionId = null)
            }
        },
        onVoiceFromWeb = { voice ->
            _incomingVoice.tryEmit(voice)
            if (_status.value == GroupStatus.HOSTING) {
                broadcastFromHost(GroupPacket.VoiceEvent(voice), excludeSessionId = null)
            }
        },
        onMembersChanged = { rebuildAndBroadcastRoster() },
        getAllMembers = { _members.value },
        onWebRiderDropped = { lostMember ->
            val dropBeacon = GroupBeaconPacket(
                id = UUID.randomUUID().toString().take(8),
                senderName = lostMember.riderName,
                intercomBrand = lostMember.intercomBrand,
                beaconType = BeaconType.DROPPED
            )
            _incomingBeacons.tryEmit(dropBeacon)
            if (_status.value == GroupStatus.HOSTING) {
                broadcastFromHost(GroupPacket.BeaconEvent(dropBeacon), excludeSessionId = null)
            }
        }
    )

    private class ClientSession(
        val id: String,
        val socket: Socket,
        val sendChannel: Channel<String>,
        var member: GroupMember? = null
    )

    var riderName: String = "Rider"
    var intercomBrand: String = "Cardo / Sena"

    private fun acquireWifiLock() {
        try {
            if (wifiLock == null) {
                val wm = context?.applicationContext?.getSystemService(Context.WIFI_SERVICE) as? WifiManager
                @Suppress("DEPRECATION")
                wifiLock = wm?.createWifiLock(WifiManager.WIFI_MODE_FULL_HIGH_PERF, "NotiMirror:GroupLock")?.apply {
                    setReferenceCounted(false)
                }
            }
            wifiLock?.acquire()
        } catch (e: Exception) {
            Log.w(TAG, "WifiLock unavailable: ${e.message}")
        }
    }

    private fun releaseWifiLock() {
        try {
            if (wifiLock?.isHeld == true) wifiLock?.release()
        } catch (_: Exception) {
        }
    }

    fun startHosting(name: String, brand: String) {
        stopGroup()
        acquireWifiLock()
        riderName = name.ifBlank { "Lead Rider" }
        intercomBrand = brand.ifBlank { "Intercom" }

        val ip = getLocalIpv4Address()
        _localIp.value = ip
        _status.value = GroupStatus.HOSTING

        val hostMember = GroupMember(myId, "$riderName (Host)", intercomBrand)
        _members.value = listOf(hostMember)
        webIntercomServer.start()

        // Start TCP Server
        mainJob = scope.launch {
            try {
                val sSocket = ServerSocket(TCP_PORT)
                serverSocket = sSocket
                while (isActive) {
                    val socket = sSocket.accept()
                    socket.tcpNoDelay = true
                    socket.soTimeout = SOCKET_TIMEOUT_MS
                    val sessionId = UUID.randomUUID().toString().take(8)
                    val channel = Channel<String>(capacity = 32, onBufferOverflow = BufferOverflow.DROP_OLDEST)
                    val session = ClientSession(sessionId, socket, channel)
                    connectedClients[sessionId] = session
                    launchClientSession(session)
                }
            } catch (_: CancellationException) {
            } catch (e: Exception) {
                Log.e(TAG, "Group host server error: ${e.message}")
                _status.value = GroupStatus.IDLE
            }
        }
    }

    private fun launchClientSession(session: ClientSession) {
        // Dedicated non-blocking writer + heartbeat per client so 1 lagging rider never blocks 14 others
        val writerJob = scope.launch {
            try {
                val writer = BufferedWriter(OutputStreamWriter(session.socket.getOutputStream(), Charsets.UTF_8))
                for (msg in session.sendChannel) {
                    writer.write(msg)
                    writer.flush()
                }
            } catch (_: Exception) {
                try {
                    session.socket.close()
                } catch (_: Exception) {
                }
            }
        }

        val heartbeatJob = scope.launch {
            val pingPayload = json.encodeToString<GroupPacket>(GroupPacket.PingEvent()) + "\n"
            while (isActive) {
                delay(HEARTBEAT_INTERVAL_MS)
                session.sendChannel.trySend(pingPayload)
            }
        }

        scope.launch {
            try {
                val reader = BufferedReader(InputStreamReader(session.socket.getInputStream(), Charsets.UTF_8))
                while (isActive) {
                    val line = reader.readLine() ?: break
                    if (line.isBlank()) continue
                    val packet = json.decodeFromString<GroupPacket>(line)
                    handleHostIncoming(session, packet)
                }
            } catch (e: Exception) {
                Log.d(TAG, "Group client disconnected: ${session.id} (${e.message})")
            } finally {
                heartbeatJob.cancel()
                writerJob.cancel()
                session.sendChannel.close()
                val lostMember = session.member
                connectedClients.remove(session.id)
                try {
                    session.socket.close()
                } catch (_: Exception) {
                }
                rebuildAndBroadcastRoster()
                if (lostMember != null && _status.value == GroupStatus.HOSTING) {
                    val dropBeacon = GroupBeaconPacket(
                        id = UUID.randomUUID().toString().take(8),
                        senderName = lostMember.riderName,
                        intercomBrand = lostMember.intercomBrand,
                        beaconType = BeaconType.DROPPED
                    )
                    _incomingBeacons.tryEmit(dropBeacon)
                    webIntercomServer.pushBeaconToWeb(dropBeacon)
                    broadcastFromHost(GroupPacket.BeaconEvent(dropBeacon), excludeSessionId = null)
                }
            }
        }
    }

    private suspend fun handleHostIncoming(sender: ClientSession, packet: GroupPacket) {
        when (packet) {
            is GroupPacket.JoinEvent -> {
                sender.member = packet.member
                rebuildAndBroadcastRoster()
                val joinBeacon = GroupBeaconPacket(
                    id = UUID.randomUUID().toString().take(8),
                    senderName = packet.member.riderName,
                    intercomBrand = packet.member.intercomBrand,
                    beaconType = BeaconType.REJOINED
                )
                _incomingBeacons.emit(joinBeacon)
                webIntercomServer.pushBeaconToWeb(joinBeacon)
                broadcastFromHost(GroupPacket.BeaconEvent(joinBeacon), excludeSessionId = sender.id)
            }
            is GroupPacket.BeaconEvent -> {
                _incomingBeacons.emit(packet.beacon)
                webIntercomServer.pushBeaconToWeb(packet.beacon)
                broadcastFromHost(packet, excludeSessionId = sender.id)
            }
            is GroupPacket.VoiceEvent -> {
                _incomingVoice.emit(packet.voice)
                webIntercomServer.pushVoiceToWeb(packet.voice)
                broadcastFromHost(packet, excludeSessionId = sender.id)
            }
            is GroupPacket.PingEvent -> {
                // Keepalive ack
            }
            is GroupPacket.RosterEvent -> Unit
        }
    }

    private fun rebuildAndBroadcastRoster() {
        val hostMember = GroupMember(myId, "$riderName (Host)", intercomBrand)
        val roster = listOf(hostMember) +
            connectedClients.values.mapNotNull { it.member } +
            webIntercomServer.getWebMembers()
        _members.value = roster
        broadcastFromHost(GroupPacket.RosterEvent(roster), excludeSessionId = null)
    }

    private fun broadcastFromHost(packet: GroupPacket, excludeSessionId: String?) {
        val encoded = json.encodeToString(packet) + "\n"
        connectedClients.values.forEach { session ->
            if (session.id != excludeSessionId) {
                session.sendChannel.trySend(encoded)
            }
        }
    }

    fun joinGroup(hostIpOrUrl: String, name: String, brand: String) {
        stopGroup()
        acquireWifiLock()
        val cleanIp = extractHostIpFromQr(hostIpOrUrl)
        if (cleanIp.isBlank()) return

        riderName = name.ifBlank { "Rider" }
        intercomBrand = brand.ifBlank { "Intercom" }

        mainJob = scope.launch {
            var wasConnected = false
            while (isActive) {
                var writerJob: Job? = null
                var heartbeatJob: Job? = null
                try {
                    _status.value = GroupStatus.CONNECTING
                    val socket = Socket()
                    socket.tcpNoDelay = true
                    socket.soTimeout = SOCKET_TIMEOUT_MS
                    socket.connect(InetSocketAddress(cleanIp, TCP_PORT), 5000)
                    clientSocket = socket

                    val sendChan = Channel<String>(capacity = 32, onBufferOverflow = BufferOverflow.DROP_OLDEST)
                    clientSendChannel = sendChan

                    writerJob = launch {
                        try {
                            val writer = BufferedWriter(OutputStreamWriter(socket.getOutputStream(), Charsets.UTF_8))
                            for (msg in sendChan) {
                                writer.write(msg)
                                writer.flush()
                            }
                        } catch (_: Exception) {
                            try {
                                socket.close()
                            } catch (_: Exception) {
                            }
                        }
                    }

                    heartbeatJob = launch {
                        val pingPayload = json.encodeToString<GroupPacket>(GroupPacket.PingEvent()) + "\n"
                        while (isActive) {
                            delay(HEARTBEAT_INTERVAL_MS)
                            sendChan.trySend(pingPayload)
                        }
                    }

                    val reader = BufferedReader(InputStreamReader(socket.getInputStream(), Charsets.UTF_8))
                    _status.value = GroupStatus.CONNECTED
                    wasConnected = true

                    val joinPacket = GroupPacket.JoinEvent(GroupMember(myId, riderName, intercomBrand))
                    sendChan.trySend(json.encodeToString<GroupPacket>(joinPacket) + "\n")

                    while (isActive) {
                        val line = reader.readLine() ?: break
                        if (line.isBlank()) continue
                        when (val packet = json.decodeFromString<GroupPacket>(line)) {
                            is GroupPacket.RosterEvent -> _members.value = packet.members
                            is GroupPacket.BeaconEvent -> _incomingBeacons.emit(packet.beacon)
                            is GroupPacket.VoiceEvent -> _incomingVoice.emit(packet.voice)
                            is GroupPacket.JoinEvent, is GroupPacket.PingEvent -> Unit
                        }
                    }
                } catch (e: CancellationException) {
                    break
                } catch (e: Exception) {
                    if (wasConnected) {
                        wasConnected = false
                        _incomingBeacons.tryEmit(
                            GroupBeaconPacket(
                                id = UUID.randomUUID().toString().take(8),
                                senderName = "You",
                                intercomBrand = intercomBrand,
                                beaconType = BeaconType.DROPPED,
                                message = "dropped out of the group"
                            )
                        )
                    }
                    Log.w(TAG, "Group client connection error: ${e.message}. Retrying in 2.5s...")
                    _status.value = GroupStatus.CONNECTING
                    delay(2500)
                } finally {
                    heartbeatJob?.cancel()
                    writerJob?.cancel()
                    clientSendChannel?.close()
                    clientSendChannel = null
                    try {
                        clientSocket?.close()
                    } catch (_: Exception) {
                    }
                    clientSocket = null
                }
            }
        }
    }

    fun sendBeacon(type: BeaconType) {
        val beacon = GroupBeaconPacket(
            id = UUID.randomUUID().toString().take(8),
            senderName = riderName,
            intercomBrand = intercomBrand,
            beaconType = type
        )
        sendGroupPacket(GroupPacket.BeaconEvent(beacon))
    }

    fun sendVoice(audioBase64: String, sampleRate: Int = 16000) {
        val voice = GroupVoicePacket(
            id = UUID.randomUUID().toString().take(8),
            senderName = riderName,
            intercomBrand = intercomBrand,
            audioBase64 = audioBase64,
            sampleRate = sampleRate
        )
        sendGroupPacket(GroupPacket.VoiceEvent(voice))
    }

    private fun sendGroupPacket(packet: GroupPacket) {
        scope.launch {
            when (_status.value) {
                GroupStatus.HOSTING -> {
                    if (packet is GroupPacket.BeaconEvent) webIntercomServer.pushBeaconToWeb(packet.beacon)
                    if (packet is GroupPacket.VoiceEvent) webIntercomServer.pushVoiceToWeb(packet.voice)
                    broadcastFromHost(packet, excludeSessionId = null)
                }
                GroupStatus.CONNECTED -> {
                    val encoded = json.encodeToString(packet) + "\n"
                    clientSendChannel?.trySend(encoded)
                }
                else -> Unit
            }
        }
    }

    fun stopGroup() {
        webIntercomServer.stop()
        releaseWifiLock()
        mainJob?.cancel()
        try {
            serverSocket?.close()
        } catch (_: Exception) {
        }
        serverSocket = null
        connectedClients.values.forEach {
            it.sendChannel.close()
            try {
                it.socket.close()
            } catch (_: Exception) {
            }
        }
        connectedClients.clear()
        clientSendChannel?.close()
        clientSendChannel = null
        try {
            clientSocket?.close()
        } catch (_: Exception) {
        }
        clientSocket = null
        _members.value = emptyList()
        _status.value = GroupStatus.IDLE
    }

    /**
     * Strictly prefers Wi-Fi / Hotspot interfaces (wlan, ap, swlan, softap) over cellular (rmnet, ccmni)
     * so the Host QR code and URL always advertise the real Hotspot IP (e.g. 192.168.43.1).
     */
    fun getLocalIpv4Address(): String? {
        return try {
            val interfaces = NetworkInterface.getNetworkInterfaces().toList()
            val wifiCandidates = interfaces.filter { iface ->
                val n = iface.name.lowercase()
                !iface.isLoopback && iface.isUp &&
                    (n.startsWith("wlan") || n.startsWith("ap") || n.startsWith("swlan") || n.startsWith("softap"))
            }
            val prioritized = wifiCandidates.ifEmpty {
                interfaces.filter { !it.isLoopback && it.isUp && !it.name.lowercase().startsWith("rmnet") && !it.name.lowercase().startsWith("ccmni") }
            }
            prioritized
                .flatMap { it.inetAddresses.toList() }
                .filterIsInstance<Inet4Address>()
                .firstOrNull { !it.isLoopbackAddress && it.isSiteLocalAddress }
                ?.hostAddress
        } catch (_: Exception) {
            null
        }
    }

    /**
     * Returns the Wi-Fi Gateway IP (usually the Host's Hotspot IP, e.g. 192.168.43.1)
     * so Android riders connected to the Host's Wi-Fi can join in 1 tap without typing any IP.
     */
    fun getWifiGatewayIp(): String? {
        return try {
            val cm = context?.applicationContext?.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager
            val network = cm?.activeNetwork ?: return null
            val linkProps = cm.getLinkProperties(network) ?: return null
            linkProps.routes
                .firstOrNull { it.isDefaultRoute && it.gateway is Inet4Address }
                ?.gateway
                ?.hostAddress
        } catch (_: Exception) {
            null
        }
    }
}
