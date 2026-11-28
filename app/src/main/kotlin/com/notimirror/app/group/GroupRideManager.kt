package com.notimirror.app.group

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
import java.net.DatagramPacket
import java.net.DatagramSocket
import java.net.Inet4Address
import java.net.InetAddress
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

data class DiscoveredHost(
    val riderName: String,
    val ipAddress: String
)

class GroupRideManager {

    companion object {
        private const val TAG = "GroupRideManager"
        const val TCP_PORT = 45454
        const val UDP_DISCOVERY_PORT = 45455
        private const val DISCOVERY_QUERY = "NOTIMIRROR_DISCOVER"
        private const val DISCOVERY_REPLY_PREFIX = "NOTIMIRROR_HOST:"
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

    private val _discoveredHosts = MutableStateFlow<List<DiscoveredHost>>(emptyList())
    val discoveredHosts: StateFlow<List<DiscoveredHost>> = _discoveredHosts.asStateFlow()

    private val _incomingBeacons = MutableSharedFlow<GroupBeaconPacket>(extraBufferCapacity = 32)
    val incomingBeacons: SharedFlow<GroupBeaconPacket> = _incomingBeacons.asSharedFlow()

    private val _incomingVoice = MutableSharedFlow<GroupVoicePacket>(extraBufferCapacity = 16)
    val incomingVoice: SharedFlow<GroupVoicePacket> = _incomingVoice.asSharedFlow()

    private var serverSocket: ServerSocket? = null
    private var discoverySocket: DatagramSocket? = null
    private var clientSocket: Socket? = null
    private var clientWriter: BufferedWriter? = null

    private var mainJob: Job? = null
    private var discoveryJob: Job? = null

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

    private data class ClientSession(
        val id: String,
        val socket: Socket,
        val writer: BufferedWriter,
        var member: GroupMember? = null
    )

    var riderName: String = "Rider"
    var intercomBrand: String = "Cardo / Sena"

    fun startHosting(name: String, brand: String) {
        stopGroup()
        riderName = name.ifBlank { "Lead Rider" }
        intercomBrand = brand.ifBlank { "Intercom" }

        val ip = getLocalIpv4Address()
        _localIp.value = ip
        _status.value = GroupStatus.HOSTING

        val hostMember = GroupMember(myId, "$riderName (Host)", intercomBrand)
        _members.value = listOf(hostMember)
        webIntercomServer.start()

        // Start UDP Discovery Responder
        discoveryJob = scope.launch {
            try {
                val udp = DatagramSocket(UDP_DISCOVERY_PORT)
                udp.broadcast = true
                discoverySocket = udp
                val buf = ByteArray(256)
                while (isActive) {
                    val packet = DatagramPacket(buf, buf.size)
                    udp.receive(packet)
                    val msg = String(packet.data, 0, packet.length, Charsets.UTF_8).trim()
                    if (msg == DISCOVERY_QUERY) {
                        val currentIp = getLocalIpv4Address() ?: continue
                        val reply = "$DISCOVERY_REPLY_PREFIX$riderName|$currentIp"
                        val replyBytes = reply.toByteArray(Charsets.UTF_8)
                        val replyPacket = DatagramPacket(
                            replyBytes,
                            replyBytes.size,
                            packet.address,
                            packet.port
                        )
                        udp.send(replyPacket)
                    }
                }
            } catch (e: CancellationException) {
                // Normal stop
            } catch (e: Exception) {
                Log.w(TAG, "UDP discovery responder stopped: ${e.message}")
            }
        }

        // Start TCP Server
        mainJob = scope.launch {
            try {
                val sSocket = ServerSocket(TCP_PORT)
                serverSocket = sSocket
                while (isActive) {
                    val socket = sSocket.accept()
                    val sessionId = UUID.randomUUID().toString().take(8)
                    val writer = BufferedWriter(OutputStreamWriter(socket.getOutputStream(), Charsets.UTF_8))
                    val session = ClientSession(sessionId, socket, writer)
                    connectedClients[sessionId] = session
                    launchClientReader(session)
                }
            } catch (e: CancellationException) {
                // Normal stop
            } catch (e: Exception) {
                Log.e(TAG, "Group host server error: ${e.message}")
                _status.value = GroupStatus.IDLE
            }
        }
    }

    private fun launchClientReader(session: ClientSession) {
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
                Log.d(TAG, "Group client disconnected: ${session.id}")
            } finally {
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
            is GroupPacket.RosterEvent -> Unit
        }
    }

    private fun rebuildAndBroadcastRoster() {
        val hostMember = GroupMember(myId, "$riderName (Host)", intercomBrand)
        val roster = listOf(hostMember) +
            connectedClients.values.mapNotNull { it.member } +
            webIntercomServer.getWebMembers()
        _members.value = roster
        scope.launch {
            broadcastFromHost(GroupPacket.RosterEvent(roster), excludeSessionId = null)
        }
    }

    private fun broadcastFromHost(packet: GroupPacket, excludeSessionId: String?) {
        val encoded = json.encodeToString(packet) + "\n"
        connectedClients.values.forEach { session ->
            if (session.id != excludeSessionId) {
                try {
                    synchronized(session.writer) {
                        session.writer.write(encoded)
                        session.writer.flush()
                    }
                } catch (e: Exception) {
                    Log.w(TAG, "Failed relaying to client ${session.id}: ${e.message}")
                }
            }
        }
    }

    fun scanForHosts() {
        scope.launch {
            val found = mutableMapOf<String, DiscoveredHost>()
            _discoveredHosts.value = emptyList()
            try {
                DatagramSocket().use { socket ->
                    socket.broadcast = true
                    socket.soTimeout = 1500
                    val queryBytes = DISCOVERY_QUERY.toByteArray(Charsets.UTF_8)
                    val targets = listOf("255.255.255.255", getSubnetBroadcastAddress())
                        .distinct()
                        .mapNotNull { ip -> ip?.let { InetAddress.getByName(it) } }

                    for (target in targets) {
                        try {
                            socket.send(DatagramPacket(queryBytes, queryBytes.size, target, UDP_DISCOVERY_PORT))
                        } catch (_: Exception) {
                        }
                    }

                    val buf = ByteArray(256)
                    val endAt = System.currentTimeMillis() + 1800L
                    while (System.currentTimeMillis() < endAt) {
                        try {
                            val reply = DatagramPacket(buf, buf.size)
                            socket.receive(reply)
                            val msg = String(reply.data, 0, reply.length, Charsets.UTF_8).trim()
                            if (msg.startsWith(DISCOVERY_REPLY_PREFIX)) {
                                val payload = msg.removePrefix(DISCOVERY_REPLY_PREFIX)
                                val parts = payload.split("|")
                                if (parts.size == 2) {
                                    found[parts[1]] = DiscoveredHost(parts[0], parts[1])
                                    _discoveredHosts.value = found.values.toList()
                                }
                            }
                        } catch (_: Exception) {
                            break
                        }
                    }
                }
            } catch (e: Exception) {
                Log.w(TAG, "Host scan failed: ${e.message}")
            }
        }
    }

    fun joinGroup(hostIpAddress: String, name: String, brand: String) {
        stopGroup()
        riderName = name.ifBlank { "Rider" }
        intercomBrand = brand.ifBlank { "Intercom" }

        mainJob = scope.launch {
            var wasConnected = false
            while (isActive) {
                try {
                    _status.value = GroupStatus.CONNECTING
                    val socket = Socket(hostIpAddress.trim(), TCP_PORT)
                    clientSocket = socket
                    val writer = BufferedWriter(OutputStreamWriter(socket.getOutputStream(), Charsets.UTF_8))
                    clientWriter = writer
                    val reader = BufferedReader(InputStreamReader(socket.getInputStream(), Charsets.UTF_8))

                    _status.value = GroupStatus.CONNECTED
                    wasConnected = true
                    val joinPacket = GroupPacket.JoinEvent(GroupMember(myId, riderName, intercomBrand))
                    writer.write(json.encodeToString<GroupPacket>(joinPacket) + "\n")
                    writer.flush()

                    while (isActive) {
                        val line = reader.readLine() ?: break
                        if (line.isBlank()) continue
                        when (val packet = json.decodeFromString<GroupPacket>(line)) {
                            is GroupPacket.RosterEvent -> _members.value = packet.members
                            is GroupPacket.BeaconEvent -> _incomingBeacons.emit(packet.beacon)
                            is GroupPacket.VoiceEvent -> _incomingVoice.emit(packet.voice)
                            is GroupPacket.JoinEvent -> Unit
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
                    Log.w(TAG, "Group client connection error: ${e.message}. Retrying in 3s...")
                    _status.value = GroupStatus.CONNECTING
                    delay(3000)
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
                    try {
                        val writer = clientWriter ?: return@launch
                        val encoded = json.encodeToString(packet) + "\n"
                        synchronized(writer) {
                            writer.write(encoded)
                            writer.flush()
                        }
                    } catch (e: Exception) {
                        Log.w(TAG, "Failed sending group packet: ${e.message}")
                    }
                }
                else -> Unit
            }
        }
    }

    fun stopGroup() {
        webIntercomServer.stop()
        mainJob?.cancel()
        discoveryJob?.cancel()
        try {
            serverSocket?.close()
        } catch (_: Exception) {
        }
        serverSocket = null
        try {
            discoverySocket?.close()
        } catch (_: Exception) {
        }
        discoverySocket = null
        connectedClients.values.forEach {
            try {
                it.socket.close()
            } catch (_: Exception) {
            }
        }
        connectedClients.clear()
        try {
            clientWriter?.close()
            clientSocket?.close()
        } catch (_: Exception) {
        }
        clientWriter = null
        clientSocket = null
        _members.value = emptyList()
        _status.value = GroupStatus.IDLE
    }

    fun getLocalIpv4Address(): String? {
        return try {
            NetworkInterface.getNetworkInterfaces().toList()
                .flatMap { it.inetAddresses.toList() }
                .firstOrNull { !it.isLoopbackAddress && it is Inet4Address }
                ?.hostAddress
        } catch (_: Exception) {
            null
        }
    }

    private fun getSubnetBroadcastAddress(): String? {
        val ip = getLocalIpv4Address() ?: return null
        val parts = ip.split(".")
        return if (parts.size == 4) "${parts[0]}.${parts[1]}.${parts[2]}.255" else null
    }
}
