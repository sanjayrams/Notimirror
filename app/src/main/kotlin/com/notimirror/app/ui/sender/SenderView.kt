package com.notimirror.app.ui.sender

import android.content.ComponentName
import android.app.Activity
import android.content.Context
import android.content.Intent
import android.media.projection.MediaProjectionManager
import android.os.Build
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.BatteryChargingFull
import androidx.compose.material.icons.filled.BatteryFull
import androidx.compose.material.icons.filled.Bluetooth
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.DirectionsCar
import androidx.compose.material.icons.filled.Headset
import androidx.compose.material.icons.filled.NotificationsActive
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Security
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material.icons.filled.SwapHoriz
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.app.NotificationManagerCompat
import com.notimirror.app.data.BridgeManager
import com.notimirror.app.model.ConnectionStatus
import com.notimirror.app.model.NotificationPacket
import com.notimirror.app.mirror.ScreenMirrorService
import com.notimirror.app.mirror.TouchForwardingService
import com.notimirror.app.service.BluetoothBridgeService
import com.notimirror.app.service.NotiMirrorListenerService
import com.notimirror.app.ui.components.InfoTipButton
import com.notimirror.app.ui.components.TutorialButton
import com.notimirror.app.ui.components.TutorialDialog
import com.notimirror.app.ui.theme.CockpitColors
import kotlinx.coroutines.delay

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun SenderView(
    bridgeManager: BridgeManager,
    onOpenSettings: () -> Unit,
    onSwitchRole: () -> Unit
) {
    val context = LocalContext.current
    val connectionInfo by bridgeManager.connectionInfo.collectAsState()
    val telemetry by bridgeManager.telemetry.collectAsState()
    val whitelistedApps by bridgeManager.whitelistedApps.collectAsState()
    val headsetStatus by bridgeManager.headsetStatus.collectAsState()

    var isNotificationAccessGranted by remember {
        mutableStateOf(isNotificationServiceEnabled(context))
    }

    val isMirrorRunning by ScreenMirrorService.isRunning.collectAsState()
    val hasMirrorViewer by ScreenMirrorService.hasViewer.collectAsState()
    var isAccessibilityEnabled by remember { mutableStateOf(TouchForwardingService.isEnabled) }

    val mediaProjectionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) { result ->
        if (result.resultCode == Activity.RESULT_OK && result.data != null) {
            ScreenMirrorService.start(context, result.resultCode, result.data!!)
        }
    }

    // Refresh permission status when coming back to screen
    LaunchedEffect(Unit) {
        while (true) {
            isNotificationAccessGranted = isNotificationServiceEnabled(context)
            isAccessibilityEnabled = TouchForwardingService.isEnabled
            delay(1500)
        }
    }

    val statusColor by animateColorAsState(
        targetValue = when (connectionInfo.status) {
            ConnectionStatus.CONNECTED -> CockpitColors.SignalGreen
            ConnectionStatus.LISTENING -> CockpitColors.NeonCyan
            ConnectionStatus.CONNECTING -> CockpitColors.NeonYellow
            ConnectionStatus.DISCONNECTED -> CockpitColors.HazardRed
        },
        label = "SenderStatusAnim"
    )

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(CockpitColors.PureBlack)
            .verticalScroll(rememberScrollState())
            .padding(20.dp),
        verticalArrangement = Arrangement.spacedBy(18.dp)
    ) {
        var showTutorial by remember { mutableStateOf(false) }
        if (showTutorial) {
            TutorialDialog(onDismiss = { showTutorial = false })
        }

        // Header
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = "POCKET SENDER",
                    color = CockpitColors.TextBright,
                    fontSize = 24.sp,
                    fontWeight = FontWeight.Black,
                    fontFamily = FontFamily.Monospace,
                    letterSpacing = 1.sp
                )
                Text(
                    text = "Mirrors alerts to your mounted bike phone",
                    color = CockpitColors.TextDim,
                    fontSize = 13.sp
                )
            }

            Row(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                TutorialButton(onClick = { showTutorial = true })
                androidx.compose.material3.IconButton(
                    onClick = onOpenSettings,
                    modifier = Modifier.size(32.dp)
                ) {
                    Icon(Icons.Default.Settings, contentDescription = "Settings & Updates", tint = CockpitColors.TextBright, modifier = Modifier.size(20.dp))
                }
                OutlinedButton(
                onClick = onSwitchRole,
                shape = RoundedCornerShape(12.dp),
                colors = ButtonDefaults.outlinedButtonColors(contentColor = CockpitColors.NeonCyan)
            ) {
                Icon(Icons.Default.SwapHoriz, contentDescription = null, modifier = Modifier.size(16.dp))
                Spacer(modifier = Modifier.size(6.dp))
                Text("Role", fontSize = 12.sp, fontWeight = FontWeight.Bold)
            }
            }
        }

        // Connection Card
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(20.dp))
                .background(CockpitColors.DarkSurface)
                .border(1.dp, CockpitColors.BorderSubtle, RoundedCornerShape(20.dp))
                .padding(18.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .size(12.dp)
                            .clip(CircleShape)
                            .background(statusColor)
                    )
                    Text(
                        text = when (connectionInfo.status) {
                            ConnectionStatus.CONNECTED -> "CONNECTED TO BIKE"
                            ConnectionStatus.LISTENING -> "LISTENING FOR BIKE..."
                            ConnectionStatus.CONNECTING -> "LINKING..."
                            ConnectionStatus.DISCONNECTED -> "SERVICE STOPPED"
                        },
                        color = statusColor,
                        fontSize = 14.sp,
                        fontWeight = FontWeight.Bold,
                        fontFamily = FontFamily.Monospace
                    )
                }

                if (connectionInfo.status == ConnectionStatus.CONNECTED && telemetry != null) {
                    Text(
                        text = "BATTERY ${telemetry?.batteryLevel}%",
                        color = CockpitColors.SignalGreen,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Bold,
                        fontFamily = FontFamily.Monospace
                    )
                }
            }

            if (connectionInfo.status == ConnectionStatus.CONNECTED) {
                Text(
                    text = "Bike Device: ${connectionInfo.connectedDeviceName ?: connectionInfo.connectedDeviceAddress}",
                    color = CockpitColors.TextBright,
                    fontSize = 14.sp
                )
            }

            // Controls
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                if (connectionInfo.status == ConnectionStatus.DISCONNECTED) {
                    Button(
                        onClick = { BluetoothBridgeService.startSender(context) },
                        modifier = Modifier.weight(1f),
                        shape = RoundedCornerShape(12.dp),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = CockpitColors.NeonCyan,
                            contentColor = CockpitColors.PureBlack
                        )
                    ) {
                        Icon(Icons.Default.PlayArrow, contentDescription = null)
                        Spacer(modifier = Modifier.size(6.dp))
                        Text("Start Mirroring", fontWeight = FontWeight.Bold)
                    }
                } else {
                    Button(
                        onClick = { BluetoothBridgeService.stop(context) },
                        modifier = Modifier.weight(1f),
                        shape = RoundedCornerShape(12.dp),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = CockpitColors.HazardRed,
                            contentColor = CockpitColors.PureBlack
                        )
                    ) {
                        Icon(Icons.Default.Stop, contentDescription = null)
                        Spacer(modifier = Modifier.size(6.dp))
                        Text("Stop Link", fontWeight = FontWeight.Bold)
                    }
                }
            }
        }

        // Notification Permission Card
        AnimatedVisibility(visible = !isNotificationAccessGranted) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(18.dp))
                    .background(CockpitColors.DarkSurface)
                    .border(1.5.dp, CockpitColors.NeonYellow, RoundedCornerShape(18.dp))
                    .padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Icon(Icons.Default.Security, contentDescription = null, tint = CockpitColors.NeonYellow)
                    Text(
                        text = "Notification Access Required",
                        color = CockpitColors.NeonYellow,
                        fontSize = 15.sp,
                        fontWeight = FontWeight.Bold
                    )
                }
                Text(
                    text = "Android requires explicit permission for NotiMirror to read notifications and forward them to your bike cockpit.",
                    color = CockpitColors.TextMuted,
                    fontSize = 13.sp
                )
                Button(
                    onClick = { openNotificationListenerSettings(context) },
                    shape = RoundedCornerShape(10.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = CockpitColors.NeonYellow, contentColor = CockpitColors.PureBlack)
                ) {
                    Text("Grant Notification Access", fontWeight = FontWeight.Bold)
                }
            }
        }

        // Whitelisted Apps Section
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(20.dp))
                .background(CockpitColors.DarkSurface)
                .border(1.dp, CockpitColors.BorderSubtle, RoundedCornerShape(20.dp))
                .padding(18.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "APPS TO MIRROR ON BIKE",
                    color = CockpitColors.TextBright,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.Bold,
                    fontFamily = FontFamily.Monospace,
                    letterSpacing = 1.sp
                )
                InfoTipButton(
                    title = "APP FILTERING",
                    description = "Only notifications from the selected apps (plus all incoming phone calls and live music playback) will appear on your bike display, keeping spam off your handlebars."
                )
            }
            Text(
                text = "Only important alerts from these apps will be beamed to your handlebars:",
                color = CockpitColors.TextDim,
                fontSize = 12.sp
            )

            val presetApps = listOf(
                Pair("Phone Calls", "com.google.android.dialer"),
                Pair("Samsung Phone", "com.samsung.android.dialer"),
                Pair("WhatsApp", "com.whatsapp"),
                Pair("SMS Messages", "com.google.android.apps.messaging"),
                Pair("Telegram", "org.telegram.messenger"),
                Pair("Google Maps", "com.google.android.apps.maps"),
                Pair("Spotify", "com.spotify.music")
            )

            FlowRow(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                presetApps.forEach { (name, pkg) ->
                    val isSelected = whitelistedApps.contains(pkg)
                    val chipBg = if (isSelected) CockpitColors.NeonCyan else CockpitColors.DarkElevated
                    val chipText = if (isSelected) CockpitColors.PureBlack else CockpitColors.TextMuted

                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(12.dp))
                            .background(chipBg)
                            .clickable { bridgeManager.toggleAppWhitelist(pkg) }
                            .padding(horizontal = 12.dp, vertical = 8.dp)
                    ) {
                        Text(
                            text = if (isSelected) "✓ $name" else "+ $name",
                            color = chipText,
                            fontSize = 13.sp,
                            fontWeight = FontWeight.Bold
                        )
                    }
                }
            }
        }

        // Android Auto + Helmet Music Card
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(20.dp))
                .background(CockpitColors.DarkSurface)
                .border(1.dp, CockpitColors.BorderSubtle, RoundedCornerShape(20.dp))
                .padding(18.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Icon(Icons.Default.DirectionsCar, contentDescription = null, tint = CockpitColors.NeonCyan, modifier = Modifier.size(18.dp))
                    Text(
                        text = "HELMET MUSIC & GROUP LINK",
                        color = CockpitColors.TextBright,
                        fontSize = 13.sp,
                        fontWeight = FontWeight.Bold,
                        fontFamily = FontFamily.Monospace,
                        letterSpacing = 1.sp
                    )
                }
                InfoTipButton(
                    title = "HELMET MUSIC & DUCKING",
                    description = "Keep your Bluetooth Helmet paired to this Main Phone for Spotify/music & calls. Your bike display mirrors the song title and lets you skip/pause tracks.\n\nWhen anyone speaks on Group Intercom, your music volume automatically reduces and restores afterward."
                )
            }

            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Icon(
                    imageVector = Icons.Default.Headset,
                    contentDescription = null,
                    tint = if (headsetStatus.isConnected) CockpitColors.SignalGreen else CockpitColors.NeonYellow,
                    modifier = Modifier.size(16.dp)
                )
                Text(
                    text = if (headsetStatus.isConnected) {
                        "Helmet BT Connected: ${headsetStatus.deviceName ?: "Bluetooth Audio"}"
                    } else {
                        "Connect your Bluetooth Helmet to this Main Phone for music & calls"
                    },
                    color = if (headsetStatus.isConnected) CockpitColors.SignalGreen else CockpitColors.NeonYellow,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.SemiBold
                )
            }

            Text(
                text = "When using Wireless Android Auto on your mounted bike phone, music and calls stay routed directly from this phone to your helmet.",
                color = CockpitColors.TextDim,
                fontSize = 12.sp
            )

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Button(
                    onClick = {
                        val aaIntent = context.packageManager.getLaunchIntentForPackage("com.google.android.projection.gearhead")
                            ?: Intent(Settings.ACTION_SETTINGS)
                        aaIntent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                        context.startActivity(aaIntent)
                    },
                    modifier = Modifier.weight(1f),
                    shape = RoundedCornerShape(10.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = CockpitColors.DarkElevated, contentColor = CockpitColors.NeonCyan)
                ) {
                    Text("AA Server", fontSize = 12.sp, fontWeight = FontWeight.Bold)
                }

                Button(
                    onClick = {
                        context.startActivity(
                            Intent(Settings.ACTION_WIRELESS_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                        )
                    },
                    modifier = Modifier.weight(1f),
                    shape = RoundedCornerShape(10.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = CockpitColors.DarkElevated, contentColor = CockpitColors.TextBright)
                ) {
                    Text("Hotspot", fontSize = 12.sp, fontWeight = FontWeight.Bold)
                }
            }
        }

        // Live Screen Mirror + Accessibility Touch Card
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(20.dp))
                .background(CockpitColors.DarkSurface)
                .border(
                    1.dp,
                    if (isMirrorRunning) CockpitColors.SignalGreen else CockpitColors.BorderSubtle,
                    RoundedCornerShape(20.dp)
                )
                .padding(18.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "LIVE SCREEN MIRROR + TOUCH",
                    color = CockpitColors.TextBright,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.Bold,
                    fontFamily = FontFamily.Monospace,
                    letterSpacing = 1.sp
                )
                InfoTipButton(
                    title = "FREE LIVE SCREEN MIRROR",
                    description = "Streams your Main Phone's live Google Maps / Waze / Spotify screen over Wi-Fi Hotspot to your mounted bike phone at 30fps!\n\nEnable 'NotiMirror Touch Control' in Accessibility Settings so taps & map swipes on the bike phone control this phone."
                )
            }

            val hostIp = remember(isMirrorRunning) {
                bridgeManager.groupRideManager.getLocalIpv4Address() ?: "Turn on Hotspot"
            }
            Text(
                text = when {
                    hasMirrorViewer -> "Streaming Live to Bike ($hostIp)"
                    isMirrorRunning -> "Mirror Server Ready • IP: $hostIp"
                    else -> "Mirror this screen to your mounted bike phone"
                },
                color = if (isMirrorRunning) CockpitColors.SignalGreen else CockpitColors.TextMuted,
                fontSize = 12.sp,
                fontWeight = FontWeight.SemiBold
            )

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Button(
                    onClick = {
                        if (isMirrorRunning) {
                            ScreenMirrorService.stop(context)
                        } else {
                            val mpm = context.getSystemService(Context.MEDIA_PROJECTION_SERVICE) as MediaProjectionManager
                            mediaProjectionLauncher.launch(mpm.createScreenCaptureIntent())
                        }
                    },
                    modifier = Modifier.weight(1f),
                    shape = RoundedCornerShape(10.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = if (isMirrorRunning) CockpitColors.HazardRed else CockpitColors.NeonCyan,
                        contentColor = CockpitColors.PureBlack
                    )
                ) {
                    Text(if (isMirrorRunning) "Stop Mirror" else "Start Mirror", fontWeight = FontWeight.Black, fontSize = 12.sp)
                }

                Button(
                    onClick = {
                        context.startActivity(
                            Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                        )
                    },
                    modifier = Modifier.weight(1f),
                    shape = RoundedCornerShape(10.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = if (isAccessibilityEnabled) CockpitColors.SignalGreen else CockpitColors.DarkElevated,
                        contentColor = if (isAccessibilityEnabled) CockpitColors.PureBlack else CockpitColors.NeonYellow
                    )
                ) {
                    Text(if (isAccessibilityEnabled) "Touch: ON" else "Enable Touch", fontWeight = FontWeight.Bold, fontSize = 12.sp)
                }
            }
        }

        // Test Packet Sender
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(20.dp))
                .background(CockpitColors.DarkSurface)
                .border(1.dp, CockpitColors.BorderSubtle, RoundedCornerShape(20.dp))
                .padding(18.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Text(
                text = "TEST TRANSMISSION",
                color = CockpitColors.TextBright,
                fontSize = 13.sp,
                fontWeight = FontWeight.Bold,
                fontFamily = FontFamily.Monospace,
                letterSpacing = 1.sp
            )

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Button(
                    onClick = {
                        val callPacket = NotificationPacket(
                            id = "call_${System.currentTimeMillis()}",
                            packageName = "com.google.android.dialer",
                            appName = "Phone",
                            title = "Home / Mom",
                            text = "Incoming Call...",
                            isCall = true,
                            accentColorHex = "#FF334B"
                        )
                        bridgeManager.postNotificationFromSystem(callPacket)
                    },
                    modifier = Modifier.weight(1f),
                    shape = RoundedCornerShape(12.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = CockpitColors.HazardRed, contentColor = CockpitColors.PureBlack)
                ) {
                    Text("Test Call", fontWeight = FontWeight.Bold)
                }

                Button(
                    onClick = {
                        val msgPacket = NotificationPacket(
                            id = "msg_${System.currentTimeMillis()}",
                            packageName = "com.whatsapp",
                            appName = "WhatsApp",
                            title = "David Riding Buddy",
                            text = "Taking exit 4B right now. Catch up!",
                            isCall = false,
                            accentColorHex = "#25D366"
                        )
                        bridgeManager.postNotificationFromSystem(msgPacket)
                    },
                    modifier = Modifier.weight(1f),
                    shape = RoundedCornerShape(12.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = CockpitColors.SignalGreen, contentColor = CockpitColors.PureBlack)
                ) {
                    Text("Test WhatsApp", fontWeight = FontWeight.Bold)
                }
            }
        }
    }
}

private fun isNotificationServiceEnabled(context: Context): Boolean {
    val pkgName = context.packageName
    val flat = Settings.Secure.getString(context.contentResolver, "enabled_notification_listeners")
    return flat != null && flat.contains(pkgName)
}

private fun openNotificationListenerSettings(context: Context) {
    val intent = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.LOLLIPOP_MR1) {
        Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS)
    } else {
        Intent("android.settings.ACTION_NOTIFICATION_LISTENER_SETTINGS")
    }
    intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    context.startActivity(intent)
}

