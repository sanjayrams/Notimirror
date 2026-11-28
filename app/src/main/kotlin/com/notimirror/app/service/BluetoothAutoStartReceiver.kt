package com.notimirror.app.service

import android.Manifest
import android.bluetooth.BluetoothDevice
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.util.Log
import androidx.core.content.ContextCompat
import com.notimirror.app.data.BridgeManager
import com.notimirror.app.model.ConnectionStatus
import com.notimirror.app.model.DeviceRole

class BluetoothAutoStartReceiver : BroadcastReceiver() {

    companion object {
        private const val TAG = "BtAutoStartReceiver"
    }

    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != BluetoothDevice.ACTION_ACL_CONNECTED) return

        val bridgeManager = BridgeManager.getInstance(context.applicationContext)
        if (!bridgeManager.isBridgeEnabled) return
        if (bridgeManager.connectionInfo.value.status == ConnectionStatus.CONNECTED) return

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S &&
            ContextCompat.checkSelfPermission(context, Manifest.permission.BLUETOOTH_CONNECT) != PackageManager.PERMISSION_GRANTED
        ) return

        when (bridgeManager.deviceRole.value) {
            DeviceRole.SENDER -> {
                Log.d(TAG, "Bluetooth ACL connected; ensuring Sender bridge is running")
                BluetoothBridgeService.startSender(context.applicationContext)
            }
            DeviceRole.RECEIVER -> {
                bridgeManager.targetBtAddress.value?.let { addr ->
                    Log.d(TAG, "Bluetooth ACL connected; ensuring Receiver bridge is running")
                    BluetoothBridgeService.startReceiver(context.applicationContext, addr)
                }
            }
            DeviceRole.SOLO, DeviceRole.UNSET -> Unit
        }
    }
}
