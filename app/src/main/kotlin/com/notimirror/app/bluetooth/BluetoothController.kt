package com.notimirror.app.bluetooth

import android.annotation.SuppressLint
import android.bluetooth.BluetoothAdapter
import android.bluetooth.BluetoothClass
import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothManager
import android.bluetooth.BluetoothServerSocket
import android.bluetooth.BluetoothSocket
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.Build
import android.os.ParcelUuid
import android.util.Log
import com.notimirror.app.model.AppPacket
import com.notimirror.app.model.ConnectionInfo
import com.notimirror.app.model.ConnectionStatus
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
import kotlinx.coroutines.withContext
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.io.BufferedReader
import java.io.BufferedWriter
import java.io.InputStreamReader
import java.io.OutputStreamWriter

class BluetoothController(private val context: Context) {

    companion object {
        private const val TAG = "BluetoothController"
    }

    private val bluetoothAdapter: BluetoothAdapter? =
        (context.getSystemService(Context.BLUETOOTH_SERVICE) as? BluetoothManager)?.adapter
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    private val json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
        isLenient = true
    }

    private val _connectionInfo = MutableStateFlow(ConnectionInfo())
    val connectionInfo: StateFlow<ConnectionInfo> = _connectionInfo.asStateFlow()

    private val _incomingPackets = MutableSharedFlow<AppPacket>(extraBufferCapacity = 64)
    val incomingPackets: SharedFlow<AppPacket> = _incomingPackets.asSharedFlow()

    data class PairedDeviceItem(
        val name: String,
        val address: String,
        val isPhone: Boolean,
        val isNotiMirrorActive: Boolean
    )

    private val _pairedDeviceItems = MutableStateFlow<List<PairedDeviceItem>>(emptyList())
    val pairedDeviceItems: StateFlow<List<PairedDeviceItem>> = _pairedDeviceItems.asStateFlow()

    private val _isScanning = MutableStateFlow(false)
    val isScanning: StateFlow<Boolean> = _isScanning.asStateFlow()

    @Volatile private var activeSocket: BluetoothSocket? = null
    @Volatile private var pendingSocket: BluetoothSocket? = null
    @Volatile private var serverSocket: BluetoothServerSocket? = null
    @Volatile private var writer: BufferedWriter? = null
    @Volatile private var writerSocket: BluetoothSocket? = null
    private val writerMutex = Mutex()

    @Volatile private var connectionJob: Job? = null
    @Volatile private var reconnectEnabled = false

    val isBluetoothSupported: Boolean
        get() = bluetoothAdapter != null

    val isBluetoothEnabled: Boolean
        get() = bluetoothAdapter?.isEnabled == true

    @SuppressLint("MissingPermission")
    fun getPairedDevices(): List<BluetoothDevice> {
        return try {
            bluetoothAdapter?.bondedDevices?.toList() ?: emptyList()
        } catch (e: Exception) {
            Log.e(TAG, "Error fetching paired devices", e)
            emptyList()
        }
    }

    @SuppressLint("MissingPermission")
    fun scanActiveSenders() {
        val bonded = getPairedDevices()
        val initial = bonded.map { device ->
            val isPhone = device.bluetoothClass?.majorDeviceClass == BluetoothClass.Device.Major.PHONE
            val hasCachedUuid = device.uuids?.any { it.uuid == BluetoothConstants.NOTIMIRROR_UUID } == true
            PairedDeviceItem(
                name = device.name ?: "Unknown Device",
                address = device.address,
                isPhone = isPhone,
                isNotiMirrorActive = hasCachedUuid
            )
        }.sortedWith(compareByDescending<PairedDeviceItem> { it.isNotiMirrorActive }.thenByDescending { it.isPhone }.thenBy { it.name })

        _pairedDeviceItems.value = initial

        // Actively query SDP on paired phones to see which ones currently have NotiMirror Server running
        val phonesToProbe = bonded.filter {
            val major = it.bluetoothClass?.majorDeviceClass
            major == BluetoothClass.Device.Major.PHONE || major == BluetoothClass.Device.Major.UNCATEGORIZED
        }
        if (phonesToProbe.isEmpty()) return

        _isScanning.value = true
        val activeAddresses = mutableSetOf<String>()

        scope.launch {
            val receiver = object : BroadcastReceiver() {
                override fun onReceive(ctx: Context?, intent: Intent?) {
                    if (intent?.action != BluetoothDevice.ACTION_UUID) return
                    val dev: BluetoothDevice? = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                        intent.getParcelableExtra(BluetoothDevice.EXTRA_DEVICE, BluetoothDevice::class.java)
                    } else {
                        @Suppress("DEPRECATION")
                        intent.getParcelableExtra(BluetoothDevice.EXTRA_DEVICE)
                    }
                    val uuids = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                        intent.getParcelableArrayExtra(BluetoothDevice.EXTRA_UUID, ParcelUuid::class.java)
                    } else {
                        @Suppress("DEPRECATION")
                        intent.getParcelableArrayExtra(BluetoothDevice.EXTRA_UUID)
                    }
                    if (dev != null && uuids != null) {
                        val hasService = uuids.any { (it as? ParcelUuid)?.uuid == BluetoothConstants.NOTIMIRROR_UUID }
                        if (hasService) {
                            activeAddresses.add(dev.address)
                            _pairedDeviceItems.value = _pairedDeviceItems.value.map { item ->
                                if (item.address == dev.address) item.copy(isNotiMirrorActive = true) else item
                            }.sortedWith(
                                compareByDescending<PairedDeviceItem> { it.isNotiMirrorActive }
                                    .thenByDescending { it.isPhone }
                                    .thenBy { it.name }
                            )
                        }
                    }
                }
            }

            try {
                context.registerReceiver(receiver, IntentFilter(BluetoothDevice.ACTION_UUID))
                phonesToProbe.forEach { it.fetchUuidsWithSdp() }
                delay(4000L)
            } catch (e: Exception) {
                Log.w(TAG, "SDP probe error: ${e.message}")
            } finally {
                try {
                    context.unregisterReceiver(receiver)
                } catch (_: Exception) {
                }
                _isScanning.value = false
            }
        }
    }

    @SuppressLint("MissingPermission")
    fun startServer() {
        stopAll()
        connectionJob = scope.launch {
            while (isActive) {
                try {
                    _connectionInfo.value = ConnectionInfo(status = ConnectionStatus.LISTENING)
                    Log.d(TAG, "Starting RFCOMM server socket...")
                    val adapter = bluetoothAdapter ?: error("Bluetooth is not supported on this device")
                    val sSocket = adapter.listenUsingRfcommWithServiceRecord(
                        BluetoothConstants.SERVICE_NAME,
                        BluetoothConstants.NOTIMIRROR_UUID
                    )
                    serverSocket = sSocket

                    val clientSocket = sSocket.accept()
                    sSocket.close()
                    serverSocket = null

                    if (clientSocket != null) {
                        Log.d(TAG, "Client connected: ${clientSocket.remoteDevice.name}")
                        manageConnectedSocket(clientSocket)
                    }
                } catch (e: CancellationException) {
                    break
                } catch (e: Exception) {
                    if (!isActive) break
                    Log.e(TAG, "Server socket error", e)
                    _connectionInfo.value = ConnectionInfo(
                        status = ConnectionStatus.DISCONNECTED,
                        errorMessage = e.localizedMessage
                    )
                    delay(3000)
                }
            }
        }
    }

    @SuppressLint("MissingPermission")
    fun connectAsClient(deviceAddress: String) {
        stopAll()
        reconnectEnabled = true
        connectionJob = scope.launch {
            while (isActive && reconnectEnabled) {
                try {
                    _connectionInfo.value = ConnectionInfo(
                        status = ConnectionStatus.CONNECTING,
                        connectedDeviceAddress = deviceAddress
                    )

                    val device = bluetoothAdapter?.getRemoteDevice(deviceAddress)
                    if (device == null) {
                        _connectionInfo.value = ConnectionInfo(
                            status = ConnectionStatus.DISCONNECTED,
                            errorMessage = "Device not found"
                        )
                        break
                    }

                    Log.d(TAG, "Attempting connection to ${device.name ?: deviceAddress}...")
                    val socket = device.createRfcommSocketToServiceRecord(BluetoothConstants.NOTIMIRROR_UUID)
                    pendingSocket = socket
                    socket.connect()
                    pendingSocket = null

                    Log.d(TAG, "Connected to ${device.name}!")
                    manageConnectedSocket(socket)
                } catch (e: CancellationException) {
                    break
                } catch (e: Exception) {
                    pendingSocket?.let(::closeSocket)
                    pendingSocket = null
                    if (!isActive || !reconnectEnabled) break
                    Log.w(TAG, "Connection failed: ${e.message}. Retrying in 3 seconds...")
                    _connectionInfo.value = ConnectionInfo(
                        status = ConnectionStatus.DISCONNECTED,
                        errorMessage = "Reconnecting in 3s: ${e.localizedMessage}"
                    )
                    delay(3000)
                }
            }
        }
    }

    @SuppressLint("MissingPermission")
    private suspend fun manageConnectedSocket(socket: BluetoothSocket) {
        activeSocket = socket
        val deviceName = try { socket.remoteDevice.name ?: socket.remoteDevice.address } catch (e: Exception) { "Bike Link" }
        _connectionInfo.value = ConnectionInfo(
            status = ConnectionStatus.CONNECTED,
            connectedDeviceName = deviceName,
            connectedDeviceAddress = socket.remoteDevice.address
        )

        val heartbeatJob = scope.launch {
            while (isActive) {
                delay(15_000L)
                if (!sendPacket(AppPacket.PingEvent())) {
                    Log.w(TAG, "Heartbeat failed; closing stale socket")
                    closeSocket(socket)
                    break
                }
            }
        }

        try {
            val outputStream = socket.outputStream
            val inputStream = socket.inputStream
            val socketWriter = BufferedWriter(OutputStreamWriter(outputStream, Charsets.UTF_8))
            writer = socketWriter
            writerSocket = socket
            val reader = BufferedReader(InputStreamReader(inputStream, Charsets.UTF_8))

            while (currentCoroutineContext().isActive) {
                val line = reader.readLine() ?: break
                if (line.isNotBlank()) {
                    try {
                        val packet = json.decodeFromString<AppPacket>(line)
                        _incomingPackets.emit(packet)
                    } catch (e: Exception) {
                        Log.e(TAG, "Failed to decode packet: $line", e)
                    }
                }
            }
        } catch (e: Exception) {
            Log.w(TAG, "Socket read/write interrupted: ${e.message}")
        } finally {
            heartbeatJob.cancel()
            closeSocket(socket)
            if (activeSocket == null) {
                _connectionInfo.value = ConnectionInfo(status = ConnectionStatus.DISCONNECTED)
            }
        }
    }

    suspend fun sendPacket(packet: AppPacket): Boolean = withContext(Dispatchers.IO) {
        writerMutex.withLock {
            try {
                val currentWriter = writer
                if (currentWriter != null && _connectionInfo.value.status == ConnectionStatus.CONNECTED) {
                    val serialized = json.encodeToString(packet) + BluetoothConstants.DELIMITER
                    currentWriter.write(serialized)
                    currentWriter.flush()
                    true
                } else {
                    false
                }
            } catch (e: Exception) {
                Log.e(TAG, "Error sending packet", e)
                false
            }
        }
    }

    private fun closeSocket(socket: BluetoothSocket?) {
        if (socket == null) return
        if (writerSocket == socket) {
            try {
                writer?.close()
            } catch (ignored: Exception) {}
            writer = null
            writerSocket = null
        }
        try {
            socket.close()
        } catch (ignored: Exception) {}
        if (activeSocket == socket) {
            activeSocket = null
        }
    }

    fun stopAll() {
        reconnectEnabled = false
        connectionJob?.cancel()
        try {
            serverSocket?.close()
        } catch (ignored: Exception) {}
        serverSocket = null
        closeSocket(pendingSocket)
        pendingSocket = null
        closeSocket(activeSocket)
        _connectionInfo.value = ConnectionInfo(status = ConnectionStatus.DISCONNECTED)
    }
}

