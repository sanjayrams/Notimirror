package com.notimirror.app.group

import android.annotation.SuppressLint
import android.bluetooth.BluetoothAdapter
import android.bluetooth.BluetoothManager
import android.bluetooth.le.AdvertiseCallback
import android.bluetooth.le.AdvertiseData
import android.bluetooth.le.AdvertiseSettings
import android.bluetooth.le.BluetoothLeAdvertiser
import android.bluetooth.le.BluetoothLeScanner
import android.bluetooth.le.ScanCallback
import android.bluetooth.le.ScanFilter
import android.bluetooth.le.ScanResult
import android.bluetooth.le.ScanSettings
import android.content.Context
import android.util.Log
import com.notimirror.app.model.BeaconType
import com.notimirror.app.model.GroupBeaconPacket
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
import kotlinx.coroutines.launch
import java.nio.ByteBuffer
import java.util.Collections
import java.util.UUID
import kotlin.random.Random

/**
 * Zero-SIM, zero-pairing BLE Multi-Hop Flood Mesh for riding convoys.
 * Every phone running NotiMirror automatically acts as a range extender,
 * relaying compact 22-byte group beacons (FUEL, STOP, HAZARD, OK, DROPPED)
 * up to 6 hops across 15+ bikes with zero cellular coverage.
 */
class BleMeshExtender(private val context: Context) {

    companion object {
        private const val TAG = "BleMeshExtender"
        const val MANUFACTURER_ID = 0x4E4D // "NM"
        const val DEFAULT_TTL = 6
        private const val MAX_NAME_BYTES = 16
        private const val RELAY_DURATION_MS = 3200L

        fun encodePacket(msgId: Int, ttl: Int, type: BeaconType, senderName: String): ByteArray {
            val nameBytes = senderName.trim().toByteArray(Charsets.UTF_8).take(MAX_NAME_BYTES).toByteArray()
            val buf = ByteBuffer.allocate(6 + nameBytes.size)
            buf.putInt(msgId)
            buf.put(ttl.coerceIn(1, 15).toByte())
            buf.put(type.ordinal.toByte())
            buf.put(nameBytes)
            return buf.array()
        }

        fun decodePacket(bytes: ByteArray): DecodedMeshBeacon? {
            if (bytes.size < 7) return null
            val buf = ByteBuffer.wrap(bytes)
            val msgId = buf.int
            val ttl = buf.get().toInt() and 0xFF
            val typeOrd = buf.get().toInt() and 0xFF
            val type = BeaconType.entries.getOrNull(typeOrd) ?: return null
            val nameBytes = ByteArray(bytes.size - 6)
            buf.get(nameBytes)
            val name = String(nameBytes, Charsets.UTF_8).ifBlank { "Rider" }
            return DecodedMeshBeacon(msgId, ttl, type, name)
        }
    }

    data class DecodedMeshBeacon(
        val msgId: Int,
        val ttl: Int,
        val type: BeaconType,
        val senderName: String
    )

    private val bluetoothAdapter: BluetoothAdapter? =
        (context.getSystemService(Context.BLUETOOTH_SERVICE) as? BluetoothManager)?.adapter

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    private val _isMeshActive = MutableStateFlow(false)
    val isMeshActive: StateFlow<Boolean> = _isMeshActive.asStateFlow()

    private val _relayedCount = MutableStateFlow(0)
    val relayedCount: StateFlow<Int> = _relayedCount.asStateFlow()

    private val _incomingMeshBeacons = MutableSharedFlow<GroupBeaconPacket>(extraBufferCapacity = 32)
    val incomingMeshBeacons: SharedFlow<GroupBeaconPacket> = _incomingMeshBeacons.asSharedFlow()

    private val seenIds: MutableSet<Int> = Collections.synchronizedSet(LinkedHashSet())

    private var scanner: BluetoothLeScanner? = null
    private var advertiser: BluetoothLeAdvertiser? = null
    private var advertiseStopJob: Job? = null

    private val advertiseCallback = object : AdvertiseCallback() {
        override fun onStartSuccess(settingsInEffect: AdvertiseSettings?) {
            Log.d(TAG, "BLE Mesh relay advertising active")
        }

        override fun onStartFailure(errorCode: Int) {
            Log.w(TAG, "BLE Mesh advertise failed: $errorCode")
        }
    }

    private val scanCallback = object : ScanCallback() {
        override fun onScanResult(callbackType: Int, result: ScanResult?) {
            val mfgData = result?.scanRecord?.getManufacturerSpecificData(MANUFACTURER_ID) ?: return
            val decoded = decodePacket(mfgData) ?: return

            if (!markSeen(decoded.msgId)) return // Already seen/relayed

            val packet = GroupBeaconPacket(
                id = "mesh_${decoded.msgId}",
                senderName = decoded.senderName,
                intercomBrand = "Mesh Hop",
                beaconType = decoded.type
            )
            _incomingMeshBeacons.tryEmit(packet)

            // Relay to next bikes in convoy if TTL > 1
            if (decoded.ttl > 1) {
                _relayedCount.value += 1
                relayPacket(decoded.msgId, decoded.ttl - 1, decoded.type, decoded.senderName)
            }
        }
    }

    @Synchronized
    private fun markSeen(msgId: Int): Boolean {
        if (seenIds.contains(msgId)) return false
        if (seenIds.size > 200) {
            val first = seenIds.firstOrNull()
            if (first != null) seenIds.remove(first)
        }
        seenIds.add(msgId)
        return true
    }

    @SuppressLint("MissingPermission")
    fun startMesh() {
        if (_isMeshActive.value) return
        val adapter = bluetoothAdapter ?: return
        if (!adapter.isEnabled) return

        try {
            scanner = adapter.bluetoothLeScanner
            advertiser = adapter.bluetoothLeAdvertiser

            val filter = ScanFilter.Builder()
                .setManufacturerData(MANUFACTURER_ID, byteArrayOf())
                .build()
            val settings = ScanSettings.Builder()
                .setScanMode(ScanSettings.SCAN_MODE_LOW_LATENCY)
                .build()

            scanner?.startScan(listOf(filter), settings, scanCallback)
            _isMeshActive.value = true
            Log.d(TAG, "BLE Mesh Extender started")
        } catch (e: Exception) {
            Log.w(TAG, "Unable to start BLE Mesh: ${e.message}")
            _isMeshActive.value = false
        }
    }

    fun broadcastBeacon(type: BeaconType, senderName: String) {
        val msgId = Random.nextInt()
        markSeen(msgId)
        relayPacket(msgId, DEFAULT_TTL, type, senderName)
    }

    @SuppressLint("MissingPermission")
    private fun relayPacket(msgId: Int, ttl: Int, type: BeaconType, senderName: String) {
        val adv = advertiser ?: bluetoothAdapter?.bluetoothLeAdvertiser ?: return
        val payload = encodePacket(msgId, ttl, type, senderName)

        advertiseStopJob?.cancel()
        advertiseStopJob = scope.launch {
            try {
                try {
                    adv.stopAdvertising(advertiseCallback)
                } catch (_: Exception) {
                }

                val settings = AdvertiseSettings.Builder()
                    .setAdvertiseMode(AdvertiseSettings.ADVERTISE_MODE_LOW_LATENCY)
                    .setTxPowerLevel(AdvertiseSettings.ADVERTISE_TX_POWER_HIGH)
                    .setConnectable(false)
                    .build()

                val data = AdvertiseData.Builder()
                    .setIncludeDeviceName(false)
                    .addManufacturerData(MANUFACTURER_ID, payload)
                    .build()

                adv.startAdvertising(settings, data, advertiseCallback)
                delay(RELAY_DURATION_MS)
                adv.stopAdvertising(advertiseCallback)
            } catch (e: Exception) {
                Log.w(TAG, "BLE Mesh relay error: ${e.message}")
            }
        }
    }

    @SuppressLint("MissingPermission")
    fun stopMesh() {
        _isMeshActive.value = false
        advertiseStopJob?.cancel()
        try {
            scanner?.stopScan(scanCallback)
        } catch (_: Exception) {
        }
        try {
            advertiser?.stopAdvertising(advertiseCallback)
        } catch (_: Exception) {
        }
    }
}
