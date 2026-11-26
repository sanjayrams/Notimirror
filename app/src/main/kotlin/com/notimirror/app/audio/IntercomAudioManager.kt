package com.notimirror.app.audio

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioDeviceCallback
import android.media.AudioDeviceInfo
import android.media.AudioFocusRequest
import android.media.AudioManager
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.util.Log
import com.notimirror.app.model.AudioRouteMode
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

data class HeadsetStatus(
    val isConnected: Boolean = false,
    val deviceName: String? = null,
    val supportsSco: Boolean = false
)

class IntercomAudioManager(context: Context) {

    companion object {
        private const val TAG = "IntercomAudioManager"
    }

    private val audioManager = context.getSystemService(Context.AUDIO_SERVICE) as AudioManager
    private var currentFocusRequest: AudioFocusRequest? = null
    private var isScoActive = false

    private val _headsetStatus = MutableStateFlow(HeadsetStatus())
    val headsetStatus: StateFlow<HeadsetStatus> = _headsetStatus.asStateFlow()

    private val deviceCallback = object : AudioDeviceCallback() {
        override fun onAudioDevicesAdded(addedDevices: Array<out AudioDeviceInfo>?) {
            refreshHeadsetStatus()
        }

        override fun onAudioDevicesRemoved(removedDevices: Array<out AudioDeviceInfo>?) {
            refreshHeadsetStatus()
        }
    }

    init {
        refreshHeadsetStatus()
        audioManager.registerAudioDeviceCallback(deviceCallback, Handler(Looper.getMainLooper()))
    }

    fun refreshHeadsetStatus() {
        val outputs = audioManager.getDevices(AudioManager.GET_DEVICES_OUTPUTS)
        val btDevices = outputs.filter {
            it.type == AudioDeviceInfo.TYPE_BLUETOOTH_A2DP ||
                it.type == AudioDeviceInfo.TYPE_BLUETOOTH_SCO ||
                (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S && it.type == AudioDeviceInfo.TYPE_BLE_HEADSET)
        }
        val primary = btDevices.firstOrNull()
        val hasSco = btDevices.any { it.type == AudioDeviceInfo.TYPE_BLUETOOTH_SCO }
        _headsetStatus.value = HeadsetStatus(
            isConnected = primary != null,
            deviceName = primary?.productName?.toString()?.takeIf { it.isNotBlank() },
            supportsSco = hasSco
        )
    }

    fun acquireRoute(routeMode: AudioRouteMode) {
        val useSco = routeMode == AudioRouteMode.FORCE_HFP_SCO

        val attrs = AudioAttributes.Builder()
            .setUsage(if (useSco) AudioAttributes.USAGE_VOICE_COMMUNICATION else AudioAttributes.USAGE_ASSISTANCE_NAVIGATION_GUIDANCE)
            .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
            .build()

        val focusReq = AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN_TRANSIENT_MAY_DUCK)
            .setAudioAttributes(attrs)
            .setAcceptsDelayedFocusGain(false)
            .setOnAudioFocusChangeListener { }
            .build()

        currentFocusRequest = focusReq
        audioManager.requestAudioFocus(focusReq)

        if (useSco) {
            enableBluetoothSco()
        }
    }

    fun releaseRoute() {
        if (isScoActive) {
            disableBluetoothSco()
        }
        currentFocusRequest?.let {
            audioManager.abandonAudioFocusRequest(it)
            currentFocusRequest = null
        }
    }

    @Suppress("DEPRECATION")
    private fun enableBluetoothSco() {
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                val scoDevice = audioManager.availableCommunicationDevices.firstOrNull {
                    it.type == AudioDeviceInfo.TYPE_BLUETOOTH_SCO || it.type == AudioDeviceInfo.TYPE_BLE_HEADSET
                }
                if (scoDevice != null) {
                    audioManager.mode = AudioManager.MODE_IN_COMMUNICATION
                    audioManager.setCommunicationDevice(scoDevice)
                    isScoActive = true
                    Log.d(TAG, "Set communication device to ${scoDevice.productName}")
                }
            } else {
                audioManager.mode = AudioManager.MODE_IN_COMMUNICATION
                audioManager.startBluetoothSco()
                audioManager.isBluetoothScoOn = true
                isScoActive = true
            }
        } catch (e: Exception) {
            Log.w(TAG, "Failed to start Bluetooth SCO: ${e.message}")
        }
    }

    @Suppress("DEPRECATION")
    private fun disableBluetoothSco() {
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                audioManager.clearCommunicationDevice()
            } else {
                audioManager.isBluetoothScoOn = false
                audioManager.stopBluetoothSco()
            }
            audioManager.mode = AudioManager.MODE_NORMAL
        } catch (e: Exception) {
            Log.w(TAG, "Failed to stop Bluetooth SCO: ${e.message}")
        } finally {
            isScoActive = false
        }
    }

    fun destroy() {
        releaseRoute()
        try {
            audioManager.unregisterAudioDeviceCallback(deviceCallback)
        } catch (_: Exception) {
        }
    }
}
