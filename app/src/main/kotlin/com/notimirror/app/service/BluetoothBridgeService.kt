package com.notimirror.app.service

import android.app.Notification
import android.app.PendingIntent
import android.app.Service
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.ServiceInfo
import android.os.BatteryManager
import android.os.Build
import android.os.IBinder
import android.util.Log
import androidx.core.app.NotificationCompat
import com.notimirror.app.MainActivity
import com.notimirror.app.NotiMirrorApp
import com.notimirror.app.R
import com.notimirror.app.data.BridgeManager
import com.notimirror.app.model.ConnectionStatus
import com.notimirror.app.model.DeviceRole
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch

class BluetoothBridgeService : Service() {

    companion object {
        private const val TAG = "BluetoothBridgeService"
        private const val NOTIFICATION_ID = 1001

        const val ACTION_START_SENDER = "com.notimirror.app.START_SENDER"
        const val ACTION_START_RECEIVER = "com.notimirror.app.START_RECEIVER"
        const val ACTION_STOP = "com.notimirror.app.STOP"
        const val EXTRA_DEVICE_ADDRESS = "extra_device_address"

        fun startSender(context: Context) {
            BridgeManager.getInstance(context).setBridgeEnabled(true)
            val intent = Intent(context, BluetoothBridgeService::class.java).apply {
                action = ACTION_START_SENDER
            }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                context.startForegroundService(intent)
            } else {
                context.startService(intent)
            }
        }

        fun startReceiver(context: Context, address: String) {
            BridgeManager.getInstance(context).apply {
                setTargetBtAddress(address)
                setBridgeEnabled(true)
            }
            val intent = Intent(context, BluetoothBridgeService::class.java).apply {
                action = ACTION_START_RECEIVER
                putExtra(EXTRA_DEVICE_ADDRESS, address)
            }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                context.startForegroundService(intent)
            } else {
                context.startService(intent)
            }
        }

        fun stop(context: Context) {
            BridgeManager.getInstance(context).setBridgeEnabled(false)
            val intent = Intent(context, BluetoothBridgeService::class.java).apply {
                action = ACTION_STOP
            }
            context.startService(intent)
        }
    }

    private val bridgeManager: BridgeManager by lazy { BridgeManager.getInstance(applicationContext) }
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)

    private val batteryReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            if (intent?.action == Intent.ACTION_BATTERY_CHANGED) {
                val level = intent.getIntExtra(BatteryManager.EXTRA_LEVEL, -1)
                val scale = intent.getIntExtra(BatteryManager.EXTRA_SCALE, -1)
                val status = intent.getIntExtra(BatteryManager.EXTRA_STATUS, -1)
                val isCharging = status == BatteryManager.BATTERY_STATUS_CHARGING ||
                        status == BatteryManager.BATTERY_STATUS_FULL

                if (level >= 0 && scale > 0) {
                    val batteryPct = (level * 100) / scale
                    if (bridgeManager.deviceRole.value == DeviceRole.SENDER) {
                        bridgeManager.updateTelemetry(batteryPct, isCharging)
                    }
                }
            }
        }
    }

    override fun onCreate() {
        super.onCreate()
        registerReceiver(batteryReceiver, IntentFilter(Intent.ACTION_BATTERY_CHANGED))

        // Observe connection state to update sticky foreground notification
        scope.launch {
            bridgeManager.connectionInfo.collect { info ->
                updateNotification(info.status, info.connectedDeviceName)
            }
        }
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val action = intent?.action

        if (action == ACTION_STOP) {
            bridgeManager.bluetoothController.stopAll()
            stopForeground(STOP_FOREGROUND_REMOVE)
            stopSelf()
            return START_NOT_STICKY
        }

        val effectiveAction = action ?: when (bridgeManager.deviceRole.value) {
            DeviceRole.SENDER -> ACTION_START_SENDER
            DeviceRole.RECEIVER -> ACTION_START_RECEIVER
            DeviceRole.SOLO, DeviceRole.UNSET -> null
        }
        if (effectiveAction == null) {
            stopSelf(startId)
            return START_NOT_STICKY
        }

        val initialNotification = buildNotification("Initializing Bike Link...", null)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            startForeground(NOTIFICATION_ID, initialNotification, ServiceInfo.FOREGROUND_SERVICE_TYPE_CONNECTED_DEVICE)
        } else {
            startForeground(NOTIFICATION_ID, initialNotification)
        }

        when (effectiveAction) {
            ACTION_START_SENDER -> {
                Log.d(TAG, "Starting Bluetooth Server (Sender Mode)...")
                bridgeManager.bluetoothController.startServer()
            }
            ACTION_START_RECEIVER -> {
                val address = intent?.getStringExtra(EXTRA_DEVICE_ADDRESS)
                    ?: bridgeManager.targetBtAddress.value
                if (address != null) {
                    Log.d(TAG, "Starting Bluetooth Client (Receiver Mode) to $address...")
                    bridgeManager.bluetoothController.connectAsClient(address)
                } else {
                    Log.w(TAG, "Cannot start receiver bridge: no paired target device is configured")
                    stopForeground(STOP_FOREGROUND_REMOVE)
                    stopSelf(startId)
                    return START_NOT_STICKY
                }
            }
            else -> {
                stopForeground(STOP_FOREGROUND_REMOVE)
                stopSelf(startId)
                return START_NOT_STICKY
            }
        }

        return START_STICKY
    }

    private fun updateNotification(status: ConnectionStatus, deviceName: String?) {
        val statusText = when (status) {
            ConnectionStatus.DISCONNECTED -> "Disconnected. Waiting..."
            ConnectionStatus.LISTENING -> "Waiting for Bike Cockpit to connect..."
            ConnectionStatus.CONNECTING -> "Connecting to $deviceName..."
            ConnectionStatus.CONNECTED -> "Active Link: Connected to $deviceName"
        }
        val notification = buildNotification(statusText, deviceName)
        val manager = getSystemService(Context.NOTIFICATION_SERVICE) as android.app.NotificationManager
        manager.notify(NOTIFICATION_ID, notification)
    }

    private fun buildNotification(statusText: String, deviceName: String?): Notification {
        val openIntent = Intent(this, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
        }
        val pendingIntent = PendingIntent.getActivity(
            this, 0, openIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        return NotificationCompat.Builder(this, NotiMirrorApp.CHANNEL_ID_SERVICE)
            .setContentTitle("NotiMirror Motorcycle Link")
            .setContentText(statusText)
            .setSmallIcon(R.mipmap.ic_launcher)
            .setOngoing(true)
            .setContentIntent(pendingIntent)
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .build()
    }

    override fun onDestroy() {
        super.onDestroy()
        bridgeManager.bluetoothController.stopAll()
        try {
            unregisterReceiver(batteryReceiver)
        } catch (ignored: Exception) {}
        scope.cancel()
    }

    override fun onBind(intent: Intent?): IBinder? = null
}

