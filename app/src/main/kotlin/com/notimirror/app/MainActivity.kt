package com.notimirror.app

import android.Manifest
import android.os.Build
import android.os.Bundle
import android.view.KeyEvent
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.core.content.ContextCompat
import android.content.pm.PackageManager
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.Surface
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import com.notimirror.app.data.BridgeManager
import com.notimirror.app.model.DeviceRole
import com.notimirror.app.service.BluetoothBridgeService
import com.notimirror.app.ui.cockpit.CockpitHUDView
import com.notimirror.app.ui.sender.SenderView
import com.notimirror.app.ui.settings.SettingsScreen
import com.notimirror.app.ui.setup.RiderNameScreen
import com.notimirror.app.ui.setup.RoleSelectionScreen
import com.notimirror.app.ui.theme.CockpitColors
import com.notimirror.app.ui.theme.NotiMirrorTheme

class MainActivity : ComponentActivity() {

    private val bridgeManager by lazy { BridgeManager.getInstance(applicationContext) }

    private val permissionLauncher = registerForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) {
        restoreSavedBridgeIfAllowed()
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        requestAppPermissions()

        setContent {
            NotiMirrorTheme {
                Surface(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(CockpitColors.PureBlack),
                    color = CockpitColors.PureBlack
                ) {
                    val hasSetRiderName by bridgeManager.hasSetRiderName.collectAsState()
                    val currentRole by bridgeManager.deviceRole.collectAsState()
                    var isShowingSettings by remember { mutableStateOf(false) }
                    var isConfiguringRole by remember {
                        mutableStateOf(
                            currentRole == DeviceRole.UNSET ||
                                    (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S &&
                                            ContextCompat.checkSelfPermission(
                                                this@MainActivity,
                                                Manifest.permission.BLUETOOTH_CONNECT
                                            ) != PackageManager.PERMISSION_GRANTED)
                        )
                    }

                    // Snappy 120fps screen transitions: Name -> Role Selection -> Active Dashboard / Settings
                    val screenTarget = when {
                        !hasSetRiderName -> "NAME_ONBOARDING"
                        isShowingSettings -> "SETTINGS"
                        isConfiguringRole -> "ROLE_SELECTION"
                        else -> currentRole.name
                    }

                    AnimatedContent(
                        targetState = screenTarget,
                        transitionSpec = {
                            fadeIn(animationSpec = tween(180)).togetherWith(fadeOut(animationSpec = tween(180)))
                        },
                        label = "MainScreenRoleSwitch"
                    ) { target ->
                        when (target) {
                            "NAME_ONBOARDING" -> {
                                RiderNameScreen(bridgeManager = bridgeManager)
                            }
                            "SETTINGS" -> {
                                SettingsScreen(
                                    bridgeManager = bridgeManager,
                                    onBack = { isShowingSettings = false },
                                    onChangeRole = {
                                        isShowingSettings = false
                                        isConfiguringRole = true
                                    }
                                )
                            }
                            DeviceRole.RECEIVER.name, DeviceRole.SOLO.name -> {
                                CockpitHUDView(
                                    bridgeManager = bridgeManager,
                                    onOpenSettings = { isShowingSettings = true }
                                )
                            }
                            DeviceRole.SENDER.name -> {
                                SenderView(
                                    bridgeManager = bridgeManager,
                                    onOpenSettings = { isShowingSettings = true },
                                    onSwitchRole = { isConfiguringRole = true }
                                )
                            }
                            else -> {
                                RoleSelectionScreen(
                                    bridgeManager = bridgeManager,
                                    onOpenSettings = { isShowingSettings = true },
                                    onRoleConfirmed = { isConfiguringRole = false }
                                )
                            }
                        }
                    }
                }
            }
        }
    }

    private fun requestAppPermissions() {
        val permissions = mutableListOf<String>()

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            permissions.add(Manifest.permission.BLUETOOTH_CONNECT)
            permissions.add(Manifest.permission.BLUETOOTH_SCAN)
            permissions.add(Manifest.permission.BLUETOOTH_ADVERTISE)
        }

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            permissions.add(Manifest.permission.POST_NOTIFICATIONS)
        }

        permissions.add(Manifest.permission.RECORD_AUDIO)

        val missingPermissions = permissions.filter {
            ContextCompat.checkSelfPermission(this, it) != PackageManager.PERMISSION_GRANTED
        }

        if (missingPermissions.isNotEmpty()) {
            permissionLauncher.launch(missingPermissions.toTypedArray())
        } else {
            restoreSavedBridgeIfAllowed()
        }
    }

    private fun restoreSavedBridgeIfAllowed() {
        if (!bridgeManager.isBridgeEnabled) return
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S &&
            ContextCompat.checkSelfPermission(this, Manifest.permission.BLUETOOTH_CONNECT) != PackageManager.PERMISSION_GRANTED
        ) return

        when (bridgeManager.deviceRole.value) {
            DeviceRole.SENDER -> BluetoothBridgeService.startSender(this)
            DeviceRole.RECEIVER -> bridgeManager.targetBtAddress.value?.let { address ->
                BluetoothBridgeService.startReceiver(this, address)
            }
            DeviceRole.SOLO, DeviceRole.UNSET -> Unit
        }
    }

    override fun onKeyDown(keyCode: Int, event: KeyEvent?): Boolean {
        val role = bridgeManager.deviceRole.value
        if ((role == DeviceRole.RECEIVER || role == DeviceRole.SOLO) &&
            (keyCode == KeyEvent.KEYCODE_VOLUME_DOWN || keyCode == KeyEvent.KEYCODE_HEADSETHOOK) &&
            event?.repeatCount == 0
        ) {
            val gStatus = bridgeManager.groupRideManager.status.value
            if (gStatus == com.notimirror.app.group.GroupStatus.HOSTING ||
                gStatus == com.notimirror.app.group.GroupStatus.CONNECTED
            ) {
                bridgeManager.togglePttRecording()
                return true
            }
        }
        return super.onKeyDown(keyCode, event)
    }
}
