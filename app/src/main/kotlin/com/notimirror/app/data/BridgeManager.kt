package com.notimirror.app.data

import android.content.Context
import android.content.SharedPreferences
import android.util.Log
import com.notimirror.app.audio.HeadsetStatus
import com.notimirror.app.audio.IntercomAudioManager
import com.notimirror.app.audio.VoicePTTManager
import com.notimirror.app.bluetooth.BluetoothController
import com.notimirror.app.group.BleMeshExtender
import com.notimirror.app.group.GroupRideManager
import com.notimirror.app.update.AppUpdater
import com.notimirror.app.model.AppPacket
import com.notimirror.app.model.AudioRouteMode
import com.notimirror.app.model.BeaconType
import com.notimirror.app.model.ConnectionInfo
import com.notimirror.app.model.DeviceRole
import com.notimirror.app.model.GroupBeaconPacket
import com.notimirror.app.model.MediaAction
import com.notimirror.app.model.MediaPlaybackPacket
import com.notimirror.app.model.NavTurnPacket
import com.notimirror.app.model.NotificationPacket
import com.notimirror.app.model.TelemetryPacket
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

enum class RideState {
    IDLE,
    RIDING,
    PAUSED
}

class BridgeManager private constructor(private val context: Context) {

    companion object {
        private const val TAG = "BridgeManager"
        private const val PREFS_NAME = "notimirror_prefs"
        private const val KEY_ROLE = "key_device_role"
        private const val KEY_TTS_ENABLED = "key_tts_enabled"
        private const val KEY_WHITELIST = "key_whitelist"
        private const val KEY_TARGET_BT_ADDRESS = "key_target_bt_address"
        private const val KEY_BRIDGE_ENABLED = "key_bridge_enabled"
        private const val KEY_AUDIO_ROUTE_MODE = "key_audio_route_mode"
        private const val KEY_RIDER_NAME = "key_rider_name"
        private const val KEY_RIDER_NAME_SET = "key_rider_name_set"
        private const val KEY_INTERCOM_BRAND = "key_intercom_brand"
        private const val KEY_AUTO_DETECT_RIDE = "key_auto_detect_ride"
        private const val KEY_VOX_THRESHOLD = "key_vox_threshold"
        private const val KEY_USE_BT_MIC = "key_use_bt_mic"
        private const val KEY_MESH_EXTENDER = "key_mesh_extender"

        @Volatile
        private var instance: BridgeManager? = null

        fun getInstance(context: Context): BridgeManager {
            return instance ?: synchronized(this) {
                instance ?: BridgeManager(context.applicationContext).also { instance = it }
            }
        }
    }

    private val prefs: SharedPreferences = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    val bluetoothController = BluetoothController(context)
    val intercomAudioManager = IntercomAudioManager(context)
    val voicePTTManager = VoicePTTManager(intercomAudioManager)
    val groupRideManager = GroupRideManager(context)
    val bleMeshExtender = BleMeshExtender(context)
    val appUpdater = AppUpdater(context)

    val headsetStatus: StateFlow<HeadsetStatus> = intercomAudioManager.headsetStatus

    // State flows
    private val _deviceRole = MutableStateFlow(loadRole())
    val deviceRole: StateFlow<DeviceRole> = _deviceRole.asStateFlow()

    private val _activeNotification = MutableStateFlow<NotificationPacket?>(null)
    val activeNotification: StateFlow<NotificationPacket?> = _activeNotification.asStateFlow()

    private val _activeBeacon = MutableStateFlow<GroupBeaconPacket?>(null)
    val activeBeacon: StateFlow<GroupBeaconPacket?> = _activeBeacon.asStateFlow()

    private val _recentNotifications = MutableStateFlow<List<NotificationPacket>>(emptyList())
    val recentNotifications: StateFlow<List<NotificationPacket>> = _recentNotifications.asStateFlow()

    private val _telemetry = MutableStateFlow<TelemetryPacket?>(null)
    val telemetry: StateFlow<TelemetryPacket?> = _telemetry.asStateFlow()

    // The cockpit phone is not assumed to be paired with the helmet headset.
    private val _isTtsEnabled = MutableStateFlow(prefs.getBoolean(KEY_TTS_ENABLED, false))
    val isTtsEnabled: StateFlow<Boolean> = _isTtsEnabled.asStateFlow()

    private val _audioRouteMode = MutableStateFlow(loadAudioRouteMode())
    val audioRouteMode: StateFlow<AudioRouteMode> = _audioRouteMode.asStateFlow()

    private val _riderName = MutableStateFlow(prefs.getString(KEY_RIDER_NAME, "") ?: "")
    val riderName: StateFlow<String> = _riderName.asStateFlow()

    private val _hasSetRiderName = MutableStateFlow(prefs.getBoolean(KEY_RIDER_NAME_SET, false))
    val hasSetRiderName: StateFlow<Boolean> = _hasSetRiderName.asStateFlow()

    private val _mediaPlayback = MutableStateFlow<MediaPlaybackPacket?>(null)
    val mediaPlayback: StateFlow<MediaPlaybackPacket?> = _mediaPlayback.asStateFlow()

    private val _navTurn = MutableStateFlow<NavTurnPacket?>(null)
    val navTurn: StateFlow<NavTurnPacket?> = _navTurn.asStateFlow()

    private val _isPttActive = MutableStateFlow(false)
    val isPttActive: StateFlow<Boolean> = _isPttActive.asStateFlow()

    private val _rideState = MutableStateFlow(RideState.IDLE)
    val rideState: StateFlow<RideState> = _rideState.asStateFlow()

    private val _rideElapsedSeconds = MutableStateFlow(0L)
    val rideElapsedSeconds: StateFlow<Long> = _rideElapsedSeconds.asStateFlow()

    private val _autoDetectRide = MutableStateFlow(prefs.getBoolean(KEY_AUTO_DETECT_RIDE, true))
    val autoDetectRide: StateFlow<Boolean> = _autoDetectRide.asStateFlow()

    private val _isVoxEnabled = MutableStateFlow(false)
    val isVoxEnabled: StateFlow<Boolean> = _isVoxEnabled.asStateFlow()

    private val _voxThresholdRms = MutableStateFlow(prefs.getInt(KEY_VOX_THRESHOLD, 1800))
    val voxThresholdRms: StateFlow<Int> = _voxThresholdRms.asStateFlow()

    private val _useBluetoothMic = MutableStateFlow(prefs.getBoolean(KEY_USE_BT_MIC, true))
    val useBluetoothMic: StateFlow<Boolean> = _useBluetoothMic.asStateFlow()

    private val _isMeshExtenderEnabled = MutableStateFlow(prefs.getBoolean(KEY_MESH_EXTENDER, true))
    val isMeshExtenderEnabled: StateFlow<Boolean> = _isMeshExtenderEnabled.asStateFlow()

    private var rideTimerJob: Job? = null
    private var previousBtStatus = com.notimirror.app.model.ConnectionStatus.DISCONNECTED

    var onMediaCommandListener: ((MediaAction) -> Unit)? = null

    private val _intercomBrand = MutableStateFlow(prefs.getString(KEY_INTERCOM_BRAND, "Cardo / Sena / Edyell") ?: "Cardo / Sena / Edyell")
    val intercomBrand: StateFlow<String> = _intercomBrand.asStateFlow()

    private val defaultWhitelist = setOf(
        "com.whatsapp",
        "com.google.android.dialer",
        "com.samsung.android.dialer",
        "com.android.phone",
        "com.google.android.apps.messaging",
        "org.telegram.messenger",
        "com.google.android.apps.maps"
    )

    private val _whitelistedApps = MutableStateFlow(prefs.getStringSet(KEY_WHITELIST, defaultWhitelist) ?: defaultWhitelist)
    val whitelistedApps: StateFlow<Set<String>> = _whitelistedApps.asStateFlow()

    private val _targetBtAddress = MutableStateFlow(prefs.getString(KEY_TARGET_BT_ADDRESS, null))
    val targetBtAddress: StateFlow<String?> = _targetBtAddress.asStateFlow()

    val isBridgeEnabled: Boolean
        get() = prefs.getBoolean(KEY_BRIDGE_ENABLED, false)

    val connectionInfo: StateFlow<ConnectionInfo> = bluetoothController.connectionInfo

    init {
        // Listen to incoming bluetooth packets
        scope.launch {
            bluetoothController.incomingPackets.collect { packet ->
                handleIncomingPacket(packet)
            }
        }
        // Listen to incoming group ride beacons (Wi-Fi)
        scope.launch {
            groupRideManager.incomingBeacons.collect { beacon ->
                publishGroupBeacon(beacon)
            }
        }
        // Listen to incoming multi-hop BLE Mesh beacons (zero-SIM range extender)
        scope.launch {
            bleMeshExtender.incomingMeshBeacons.collect { beacon ->
                publishGroupBeacon(beacon)
            }
        }
        // Start BLE Mesh automatically when joining/hosting a group
        scope.launch {
            groupRideManager.status.collect { gStatus ->
                if (_isMeshExtenderEnabled.value &&
                    (gStatus == com.notimirror.app.group.GroupStatus.HOSTING ||
                        gStatus == com.notimirror.app.group.GroupStatus.CONNECTED)
                ) {
                    bleMeshExtender.startMesh()
                }
            }
        }
        // Auto-play incoming Push-to-Talk voice bursts into helmet intercom & duck Main Phone music
        scope.launch {
            groupRideManager.incomingVoice.collect { voice ->
                voicePTTManager.playVoiceBurst(
                    audioBase64 = voice.audioBase64,
                    sampleRate = voice.sampleRate,
                    routeMode = _audioRouteMode.value,
                    onDuckChanged = { ducking -> sendDuckMusic(ducking) }
                )
            }
        }
        // Auto-detect ride start/pause when Pocket Phone connects/disconnects over Bluetooth
        scope.launch {
            connectionInfo.collect { info ->
                if (_autoDetectRide.value && _deviceRole.value == DeviceRole.RECEIVER) {
                    if (info.status == com.notimirror.app.model.ConnectionStatus.CONNECTED &&
                        previousBtStatus != com.notimirror.app.model.ConnectionStatus.CONNECTED &&
                        _rideState.value != RideState.RIDING
                    ) {
                        startRide()
                    } else if (info.status == com.notimirror.app.model.ConnectionStatus.DISCONNECTED &&
                        previousBtStatus == com.notimirror.app.model.ConnectionStatus.CONNECTED &&
                        _rideState.value == RideState.RIDING
                    ) {
                        pauseRide()
                    }
                }
                previousBtStatus = info.status
            }
        }
    }

    private fun handleIncomingPacket(packet: AppPacket) {
        when (packet) {
            is AppPacket.NotificationEvent -> {
                Log.d(TAG, "Received notification: ${packet.notification.title}")
                _activeNotification.value = packet.notification
                val updated = listOf(packet.notification) + _recentNotifications.value.take(29)
                _recentNotifications.value = updated
            }
            is AppPacket.TelemetryEvent -> {
                _telemetry.value = packet.telemetry
            }
            is AppPacket.DismissEvent -> {
                if (_activeNotification.value?.id == packet.id) {
                    _activeNotification.value = null
                }
            }
            is AppPacket.PingEvent -> {
                scope.launch {
                    bluetoothController.sendPacket(AppPacket.PongEvent())
                }
            }
            is AppPacket.PongEvent -> {
                // Heartbeat alive
            }
            is AppPacket.MediaPlaybackEvent -> {
                _mediaPlayback.value = packet.media
            }
            is AppPacket.MediaCommandEvent -> {
                onMediaCommandListener?.invoke(packet.action)
            }
            is AppPacket.DuckMusicEvent -> {
                intercomAudioManager.setExternalDucking(packet.isDucking)
            }
            is AppPacket.NavTurnEvent -> {
                _navTurn.value = if (packet.nav.isActive) packet.nav else null
            }
        }
    }

    fun setRole(role: DeviceRole) {
        _deviceRole.value = role
        prefs.edit().putString(KEY_ROLE, role.name).apply()
    }

    private fun loadRole(): DeviceRole {
        val name = prefs.getString(KEY_ROLE, DeviceRole.UNSET.name) ?: DeviceRole.UNSET.name
        return try {
            DeviceRole.valueOf(name)
        } catch (e: Exception) {
            DeviceRole.UNSET
        }
    }

    fun setTargetBtAddress(address: String?) {
        _targetBtAddress.value = address
        prefs.edit().putString(KEY_TARGET_BT_ADDRESS, address).apply()
    }

    fun setBridgeEnabled(enabled: Boolean) {
        prefs.edit().putBoolean(KEY_BRIDGE_ENABLED, enabled).apply()
    }

    fun setTtsEnabled(enabled: Boolean) {
        _isTtsEnabled.value = enabled
        prefs.edit().putBoolean(KEY_TTS_ENABLED, enabled).apply()
    }

    fun toggleAppWhitelist(packageName: String) {
        val current = _whitelistedApps.value.toMutableSet()
        if (current.contains(packageName)) {
            current.remove(packageName)
        } else {
            current.add(packageName)
        }
        _whitelistedApps.value = current
        prefs.edit().putStringSet(KEY_WHITELIST, current).apply()
    }

    fun isAppWhitelisted(packageName: String): Boolean {
        return packageName in _whitelistedApps.value
    }

    fun postNotificationFromSystem(notification: NotificationPacket) {
        if (!notification.isCall && !isAppWhitelisted(notification.packageName)) {
            Log.d(TAG, "Ignoring non-whitelisted app: ${notification.packageName}")
            return
        }

        // If in SOLO single-phone mode, update local cockpit HUD directly
        if (_deviceRole.value == DeviceRole.SOLO) {
            _activeNotification.value = notification
            _recentNotifications.value = listOf(notification) + _recentNotifications.value.take(29)
            return
        }

        // Send over Bluetooth if in SENDER mode
        scope.launch {
            val sent = bluetoothController.sendPacket(AppPacket.NotificationEvent(notification))
            Log.d(TAG, "Forwarded notification to BT (sent=$sent): ${notification.title}")
        }
    }

    fun dismissNotification(id: String) {
        if (_activeNotification.value?.id == id) {
            _activeNotification.value = null
        }
        scope.launch {
            bluetoothController.sendPacket(AppPacket.DismissEvent(id))
        }
    }

    fun clearActiveNotification() {
        _activeNotification.value = null
    }

    fun clearActiveBeacon() {
        _activeBeacon.value = null
    }

    fun setAudioRouteMode(mode: AudioRouteMode) {
        _audioRouteMode.value = mode
        prefs.edit().putString(KEY_AUDIO_ROUTE_MODE, mode.name).apply()
    }

    private fun loadAudioRouteMode(): AudioRouteMode {
        val raw = prefs.getString(KEY_AUDIO_ROUTE_MODE, AudioRouteMode.AUTO_A2DP.name)
        return try {
            AudioRouteMode.valueOf(raw ?: AudioRouteMode.AUTO_A2DP.name)
        } catch (_: Exception) {
            AudioRouteMode.AUTO_A2DP
        }
    }

    fun setRiderIdentity(name: String, brand: String) {
        val cleanName = name.trim().ifBlank { "Rider" }
        _riderName.value = cleanName
        _intercomBrand.value = brand
        _hasSetRiderName.value = true
        prefs.edit()
            .putString(KEY_RIDER_NAME, cleanName)
            .putBoolean(KEY_RIDER_NAME_SET, true)
            .putString(KEY_INTERCOM_BRAND, brand)
            .apply()
    }

    fun sendMediaPlayback(media: MediaPlaybackPacket) {
        _mediaPlayback.value = media
        scope.launch {
            bluetoothController.sendPacket(AppPacket.MediaPlaybackEvent(media))
        }
    }

    fun sendMediaCommand(action: MediaAction) {
        if (_deviceRole.value == DeviceRole.SOLO) {
            onMediaCommandListener?.invoke(action)
            return
        }
        scope.launch {
            bluetoothController.sendPacket(AppPacket.MediaCommandEvent(action))
        }
    }

    fun sendDuckMusic(isDucking: Boolean) {
        if (_deviceRole.value == DeviceRole.SOLO) {
            intercomAudioManager.setExternalDucking(isDucking)
            return
        }
        scope.launch {
            bluetoothController.sendPacket(AppPacket.DuckMusicEvent(isDucking))
        }
    }

    fun sendNavTurn(nav: NavTurnPacket) {
        _navTurn.value = if (nav.isActive) nav else null
        scope.launch {
            bluetoothController.sendPacket(AppPacket.NavTurnEvent(nav))
        }
    }

    fun clearNavTurn() {
        _navTurn.value = null
        scope.launch {
            bluetoothController.sendPacket(
                AppPacket.NavTurnEvent(NavTurnPacket(distance = "", instruction = "", isActive = false))
            )
        }
    }

    fun startRide() {
        if (_rideState.value == RideState.RIDING) return
        _rideState.value = RideState.RIDING
        rideTimerJob?.cancel()
        rideTimerJob = scope.launch {
            while (isActive && _rideState.value == RideState.RIDING) {
                delay(1000L)
                _rideElapsedSeconds.value += 1L
            }
        }
    }

    fun pauseRide() {
        if (_rideState.value != RideState.RIDING) return
        _rideState.value = RideState.PAUSED
        rideTimerJob?.cancel()
        rideTimerJob = null
    }

    fun stopAndResetRide() {
        rideTimerJob?.cancel()
        rideTimerJob = null
        _rideState.value = RideState.IDLE
        _rideElapsedSeconds.value = 0L
    }

    fun setAutoDetectRide(enabled: Boolean) {
        _autoDetectRide.value = enabled
        prefs.edit().putBoolean(KEY_AUTO_DETECT_RIDE, enabled).apply()
    }

    fun setVoxEnabled(enabled: Boolean) {
        _isVoxEnabled.value = enabled
        if (enabled) {
            val status = groupRideManager.status.value
            if (status == com.notimirror.app.group.GroupStatus.HOSTING ||
                status == com.notimirror.app.group.GroupStatus.CONNECTED
            ) {
                voicePTTManager.startVoxListening(
                    useBluetoothMic = _useBluetoothMic.value,
                    thresholdRms = _voxThresholdRms.value
                ) { encoded ->
                    groupRideManager.sendVoice(encoded)
                }
            }
        } else {
            voicePTTManager.stopVoxListening()
        }
    }

    fun setVoxThreshold(rms: Int) {
        _voxThresholdRms.value = rms
        prefs.edit().putInt(KEY_VOX_THRESHOLD, rms).apply()
        if (_isVoxEnabled.value) {
            setVoxEnabled(true)
        }
    }

    fun setUseBluetoothMic(enabled: Boolean) {
        _useBluetoothMic.value = enabled
        prefs.edit().putBoolean(KEY_USE_BT_MIC, enabled).apply()
        if (_isVoxEnabled.value) {
            setVoxEnabled(true)
        }
    }

    fun togglePttRecording() {
        val status = groupRideManager.status.value
        if (status != com.notimirror.app.group.GroupStatus.HOSTING &&
            status != com.notimirror.app.group.GroupStatus.CONNECTED
        ) return

        if (_isPttActive.value) {
            _isPttActive.value = false
            val encoded = voicePTTManager.stopRecording()
            sendDuckMusic(false)
            if (encoded != null) {
                groupRideManager.sendVoice(encoded)
            }
            if (_isVoxEnabled.value) {
                setVoxEnabled(true)
            }
        } else {
            _isPttActive.value = true
            sendDuckMusic(true)
            voicePTTManager.startRecording(useBluetoothMic = _useBluetoothMic.value) { autoAudio ->
                _isPttActive.value = false
                sendDuckMusic(false)
                groupRideManager.sendVoice(autoAudio)
                if (_isVoxEnabled.value) {
                    setVoxEnabled(true)
                }
            }
        }
    }

    private fun publishGroupBeacon(beacon: GroupBeaconPacket) {
        _activeBeacon.value = beacon
        val asNotif = NotificationPacket(
            id = "beacon_${beacon.id}",
            packageName = "com.notimirror.app.group",
            appName = "${beacon.senderName} (${beacon.intercomBrand})",
            title = beacon.beaconType.label,
            text = beacon.message,
            timestamp = beacon.timestamp,
            isCall = beacon.beaconType == BeaconType.STOP ||
                beacon.beaconType == BeaconType.HAZARD ||
                beacon.beaconType == BeaconType.DROPPED,
            accentColorHex = beacon.beaconType.colorHex
        )
        _recentNotifications.value = listOf(asNotif) + _recentNotifications.value.take(29)
    }

    fun sendGroupBeacon(type: BeaconType) {
        groupRideManager.sendBeacon(type)
        if (_isMeshExtenderEnabled.value) {
            bleMeshExtender.broadcastBeacon(type, _riderName.value.ifBlank { "Rider" })
        }
    }

    fun setMeshExtenderEnabled(enabled: Boolean) {
        _isMeshExtenderEnabled.value = enabled
        prefs.edit().putBoolean(KEY_MESH_EXTENDER, enabled).apply()
        if (enabled) {
            bleMeshExtender.startMesh()
        } else {
            bleMeshExtender.stopMesh()
        }
    }

    fun updateTelemetry(level: Int, isCharging: Boolean) {
        val telemetry = TelemetryPacket(batteryLevel = level, isCharging = isCharging)
        _telemetry.value = telemetry
        scope.launch {
            bluetoothController.sendPacket(AppPacket.TelemetryEvent(telemetry))
        }
    }
}

