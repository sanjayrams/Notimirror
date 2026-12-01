package com.notimirror.app.ui.cockpit

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.content.res.Configuration
import android.os.SystemClock
import android.view.WindowManager
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.VolumeOff
import androidx.compose.material.icons.automirrored.filled.VolumeUp
import androidx.compose.material.icons.filled.BatteryChargingFull
import androidx.compose.material.icons.filled.BatteryFull
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.DirectionsCar
import androidx.compose.material.icons.filled.Groups
import androidx.compose.material.icons.filled.Headset
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.MusicNote
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.SkipNext
import androidx.compose.material.icons.filled.SkipPrevious
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.graphics.toColorInt
import com.notimirror.app.audio.HeadsetStatus
import com.notimirror.app.audio.TTSManager
import com.notimirror.app.data.BridgeManager
import com.notimirror.app.data.RideState
import com.notimirror.app.group.GroupStatus
import com.notimirror.app.model.BeaconType
import com.notimirror.app.model.ConnectionStatus
import com.notimirror.app.model.DeviceRole
import com.notimirror.app.model.MediaAction
import com.notimirror.app.model.MediaPlaybackPacket
import com.notimirror.app.model.NotificationPacket
import com.notimirror.app.ui.components.InfoTipButton
import com.notimirror.app.ui.components.TutorialButton
import com.notimirror.app.ui.components.TutorialDialog
import com.notimirror.app.ui.group.GroupSetupDialog
import com.notimirror.app.ui.theme.CockpitColors
import kotlinx.coroutines.delay
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Composable
fun CockpitHUDView(
    bridgeManager: BridgeManager,
    onOpenSettings: () -> Unit
) {
    val context = LocalContext.current
    val activity = context as? Activity
    val isLandscape = LocalConfiguration.current.orientation == Configuration.ORIENTATION_LANDSCAPE

    // Keep screen on while riding
    DisposableEffect(Unit) {
        activity?.window?.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        onDispose {
            activity?.window?.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        }
    }

    // Initialize TTS with IntercomAudioManager
    val ttsManager = remember { TTSManager(context, bridgeManager.intercomAudioManager) }
    DisposableEffect(Unit) {
        onDispose {
            ttsManager.shutdown()
        }
    }

    val connectionInfo by bridgeManager.connectionInfo.collectAsState()
    val activeNotification by bridgeManager.activeNotification.collectAsState()
    val activeBeacon by bridgeManager.activeBeacon.collectAsState()
    val recentNotifications by bridgeManager.recentNotifications.collectAsState()
    val telemetry by bridgeManager.telemetry.collectAsState()
    val isTtsEnabled by bridgeManager.isTtsEnabled.collectAsState()
    val audioRouteMode by bridgeManager.audioRouteMode.collectAsState()
    val headsetStatus by bridgeManager.headsetStatus.collectAsState()
    val groupStatus by bridgeManager.groupRideManager.status.collectAsState()
    val groupMembers by bridgeManager.groupRideManager.members.collectAsState()
    val mediaPlayback by bridgeManager.mediaPlayback.collectAsState()
    val rideState by bridgeManager.rideState.collectAsState()
    val rideElapsedSeconds by bridgeManager.rideElapsedSeconds.collectAsState()
    val autoDetectRide by bridgeManager.autoDetectRide.collectAsState()
    val isSoloMode = bridgeManager.deviceRole.collectAsState().value == DeviceRole.SOLO

    var showGroupDialog by remember { mutableStateOf(false) }
    var showTutorialDialog by remember { mutableStateOf(false) }
    var isAutoDashboardMode by remember { mutableStateOf(false) }
    var isLiveMirrorMode by remember { mutableStateOf(false) }

    LaunchedEffect(audioRouteMode) {
        ttsManager.routeMode = audioRouteMode
    }

    // Trigger TTS alert whenever activeNotification changes
    LaunchedEffect(activeNotification) {
        activeNotification?.let { notif ->
            if (isTtsEnabled) {
                ttsManager.speakAlert(notif.appName, notif.title, notif.text, notif.isCall)
            }
        }
    }

    // Always speak 1-tap group beacons into helmet & duck music while speaking
    LaunchedEffect(activeBeacon) {
        activeBeacon?.let { beacon ->
            bridgeManager.sendDuckMusic(true)
            ttsManager.speakGroupBeacon(beacon.senderName, beacon.message)
            delay(3000L)
            bridgeManager.sendDuckMusic(false)
        }
    }

    // Digital clock tick
    var currentTime by remember { mutableLongStateOf(System.currentTimeMillis()) }

    LaunchedEffect(Unit) {
        while (true) {
            currentTime = System.currentTimeMillis()
            delay(1000)
        }
    }

    val timeFormat = remember { SimpleDateFormat("HH:mm", Locale.getDefault()) }
    val secondsFormat = remember { SimpleDateFormat(":ss", Locale.getDefault()) }

    // Combine active notification or active group beacon into one Hero display packet
    val heroPacket: NotificationPacket? = activeNotification ?: activeBeacon?.let { beacon ->
        NotificationPacket(
            id = "beacon_${beacon.id}",
            packageName = "com.notimirror.app.group",
            appName = "${beacon.senderName} • ${beacon.intercomBrand}",
            title = beacon.beaconType.label,
            text = beacon.message,
            timestamp = beacon.timestamp,
            isCall = beacon.beaconType == BeaconType.STOP || beacon.beaconType == BeaconType.HAZARD,
            accentColorHex = beacon.beaconType.colorHex
        )
    }

    if (showGroupDialog) {
        GroupSetupDialog(
            bridgeManager = bridgeManager,
            onDismiss = { showGroupDialog = false }
        )
    }

    if (showTutorialDialog) {
        TutorialDialog(onDismiss = { showTutorialDialog = false })
    }

    if (isLiveMirrorMode) {
        ScreenMirrorView(
            bridgeManager = bridgeManager,
            onExit = { isLiveMirrorMode = false }
        )
        return
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(CockpitColors.PureBlack)
            .safeDrawingPadding()
            .padding(horizontal = 14.dp, vertical = 10.dp)
    ) {
        Column(
            modifier = Modifier.fillMaxSize(),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            // ================= TOP STATUS BAR =================
            TopCockpitBar(
                connectionStatus = connectionInfo.status,
                deviceName = connectionInfo.connectedDeviceName,
                batteryLevel = telemetry?.batteryLevel,
                isCharging = telemetry?.isCharging ?: false,
                isTtsEnabled = isTtsEnabled,
                headsetStatus = headsetStatus,
                groupStatus = groupStatus,
                groupCount = groupMembers.size,
                onToggleTts = { bridgeManager.setTtsEnabled(!isTtsEnabled) },
                onOpenGroup = { showGroupDialog = true },
                onOpenTutorial = { showTutorialDialog = true },
                onOpenSettings = onOpenSettings,
                onLaunchAndroidAuto = { isAutoDashboardMode = !isAutoDashboardMode },
                onOpenLiveMirror = { isLiveMirrorMode = true },
                isAutoDashboardMode = isAutoDashboardMode,
                isSoloMode = isSoloMode
            )

            if (isAutoDashboardMode) {
                Box(modifier = Modifier.weight(1f).fillMaxWidth()) {
                    AutoDashboardView(
                        bridgeManager = bridgeManager,
                        timeStr = timeFormat.format(Date(currentTime)),
                        onOpenGoogleMaps = {
                            launchPackageOrPlayStore(context, "com.google.android.apps.maps", "Google Maps")
                        },
                        onOpenGroup = { showGroupDialog = true },
                        onExitAutoMode = { isAutoDashboardMode = false }
                    )
                }
            } else if (isLandscape) {
                // ================= LANDSCAPE TWO-COLUMN COCKPIT =================
                Row(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    // Left: Clock + Group Beacons & PTT
                    Column(
                        modifier = Modifier
                            .weight(0.46f)
                            .fillMaxHeight(),
                        verticalArrangement = Arrangement.SpaceBetween,
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        Box(
                            modifier = Modifier.weight(1f),
                            contentAlignment = Alignment.Center
                        ) {
                            RestingCockpitDisplay(
                                timeStr = timeFormat.format(Date(currentTime)),
                                secStr = secondsFormat.format(Date(currentTime)),
                                elapsedSeconds = rideElapsedSeconds,
                                rideState = rideState,
                                autoDetectRide = autoDetectRide,
                                onStartRide = { bridgeManager.startRide() },
                                onPauseRide = { bridgeManager.pauseRide() },
                                onStopRide = { bridgeManager.stopAndResetRide() },
                                onToggleAutoDetect = { bridgeManager.setAutoDetectRide(!autoDetectRide) },
                                compact = true
                            )
                        }

                        AnimatedVisibility(visible = mediaPlayback != null) {
                            mediaPlayback?.let { media ->
                                NowPlayingBar(
                                    media = media,
                                    onCommand = { bridgeManager.sendMediaCommand(it) }
                                )
                            }
                        }

                        GroupActionStrip(
                            groupStatus = groupStatus,
                            bridgeManager = bridgeManager,
                            onOpenGroup = { showGroupDialog = true }
                        )
                    }

                    // Right: Active Notification / Group Beacon + Recent Alerts
                    Column(
                        modifier = Modifier
                            .weight(0.54f)
                            .fillMaxHeight(),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .fillMaxWidth(),
                            contentAlignment = Alignment.Center
                        ) {
                            AnimatedHeroZone(
                                heroPacket = heroPacket,
                                onDismiss = {
                                    bridgeManager.clearActiveNotification()
                                    bridgeManager.clearActiveBeacon()
                                },
                                emptyContent = {
                                    Text(
                                        text = "ALL CLEAR • ROAD WATCH",
                                        color = CockpitColors.TextDim,
                                        fontSize = 14.sp,
                                        fontWeight = FontWeight.Bold,
                                        fontFamily = FontFamily.Monospace,
                                        letterSpacing = 1.5.sp
                                    )
                                }
                            )
                        }

                        BottomCockpitTray(
                            recentNotifications = recentNotifications,
                            onSelectNotification = { notif ->
                                if (isTtsEnabled) {
                                    ttsManager.speakAlert(notif.appName, notif.title, notif.text, notif.isCall)
                                }
                            },
                            onSendTestAlert = {
                                bridgeManager.postNotificationFromSystem(createTestPacket())
                            }
                        )
                    }
                }
            } else {
                // ================= PORTRAIT COCKPIT =================
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth(),
                    contentAlignment = Alignment.Center
                ) {
                    AnimatedHeroZone(
                        heroPacket = heroPacket,
                        onDismiss = {
                            bridgeManager.clearActiveNotification()
                            bridgeManager.clearActiveBeacon()
                        },
                        emptyContent = {
                            RestingCockpitDisplay(
                                timeStr = timeFormat.format(Date(currentTime)),
                                secStr = secondsFormat.format(Date(currentTime)),
                                elapsedSeconds = rideElapsedSeconds,
                                rideState = rideState,
                                autoDetectRide = autoDetectRide,
                                onStartRide = { bridgeManager.startRide() },
                                onPauseRide = { bridgeManager.pauseRide() },
                                onStopRide = { bridgeManager.stopAndResetRide() },
                                onToggleAutoDetect = { bridgeManager.setAutoDetectRide(!autoDetectRide) },
                                compact = false
                            )
                        }
                    )
                }

                AnimatedVisibility(visible = mediaPlayback != null) {
                    mediaPlayback?.let { media ->
                        NowPlayingBar(
                            media = media,
                            onCommand = { bridgeManager.sendMediaCommand(it) }
                        )
                    }
                }

                GroupActionStrip(
                    groupStatus = groupStatus,
                    bridgeManager = bridgeManager,
                    onOpenGroup = { showGroupDialog = true }
                )

                BottomCockpitTray(
                    recentNotifications = recentNotifications,
                    onSelectNotification = { notif ->
                        if (isTtsEnabled) {
                            ttsManager.speakAlert(notif.appName, notif.title, notif.text, notif.isCall)
                        }
                    },
                    onSendTestAlert = {
                        bridgeManager.postNotificationFromSystem(createTestPacket())
                    }
                )
            }
        }
    }
}

@Composable
private fun AnimatedHeroZone(
    heroPacket: NotificationPacket?,
    onDismiss: () -> Unit,
    emptyContent: @Composable () -> Unit
) {
    AnimatedContent(
        targetState = heroPacket,
        transitionSpec = {
            (slideInVertically(
                animationSpec = spring(
                    dampingRatio = Spring.DampingRatioMediumBouncy,
                    stiffness = Spring.StiffnessMedium
                )
            ) + fadeIn()).togetherWith(
                slideOutVertically(
                    animationSpec = tween(220, easing = FastOutSlowInEasing)
                ) + fadeOut()
            )
        },
        label = "ActiveNotificationTransition"
    ) { notif ->
        if (notif != null) {
            ActiveNotificationCard(
                notification = notif,
                onDismiss = onDismiss
            )
        } else {
            emptyContent()
        }
    }
}

@Composable
private fun NowPlayingBar(
    media: MediaPlaybackPacket,
    onCommand: (MediaAction) -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .background(CockpitColors.DarkSurface)
            .border(
                1.dp,
                if (media.isPlaying) CockpitColors.WhatsAppGreen else CockpitColors.BorderSubtle,
                RoundedCornerShape(16.dp)
            )
            .padding(horizontal = 12.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Box(
            modifier = Modifier
                .size(34.dp)
                .clip(CircleShape)
                .background(CockpitColors.DarkElevated),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = Icons.Default.MusicNote,
                contentDescription = "Now Playing",
                tint = if (media.isPlaying) CockpitColors.WhatsAppGreen else CockpitColors.TextDim,
                modifier = Modifier.size(18.dp)
            )
        }

        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = media.trackTitle,
                color = CockpitColors.TextBright,
                fontSize = 14.sp,
                fontWeight = FontWeight.Bold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                text = listOfNotNull(
                    media.artist.takeIf { it.isNotBlank() },
                    media.appName
                ).joinToString(" • "),
                color = CockpitColors.TextMuted,
                fontSize = 11.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }

        Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            IconButton(
                onClick = { onCommand(MediaAction.PREVIOUS) },
                modifier = Modifier
                    .size(36.dp)
                    .clip(CircleShape)
                    .background(CockpitColors.DarkElevated)
            ) {
                Icon(Icons.Default.SkipPrevious, contentDescription = "Previous", tint = CockpitColors.TextBright, modifier = Modifier.size(18.dp))
            }
            IconButton(
                onClick = { onCommand(MediaAction.PLAY_PAUSE) },
                modifier = Modifier
                    .size(36.dp)
                    .clip(CircleShape)
                    .background(if (media.isPlaying) CockpitColors.WhatsAppGreen else CockpitColors.NeonCyan)
            ) {
                Icon(
                    imageVector = if (media.isPlaying) Icons.Default.Pause else Icons.Default.PlayArrow,
                    contentDescription = "Play/Pause",
                    tint = CockpitColors.PureBlack,
                    modifier = Modifier.size(20.dp)
                )
            }
            IconButton(
                onClick = { onCommand(MediaAction.NEXT) },
                modifier = Modifier
                    .size(36.dp)
                    .clip(CircleShape)
                    .background(CockpitColors.DarkElevated)
            ) {
                Icon(Icons.Default.SkipNext, contentDescription = "Next", tint = CockpitColors.TextBright, modifier = Modifier.size(18.dp))
            }
        }
    }
}

@Composable
private fun GroupActionStrip(
    groupStatus: GroupStatus,
    bridgeManager: BridgeManager,
    onOpenGroup: () -> Unit
) {
    val isInGroup = groupStatus == GroupStatus.HOSTING || groupStatus == GroupStatus.CONNECTED
    var isTalking by remember { mutableStateOf(false) }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .background(CockpitColors.DarkSurface)
            .border(1.dp, CockpitColors.BorderSubtle, RoundedCornerShape(16.dp))
            .padding(10.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        if (!isInGroup) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(10.dp))
                    .background(CockpitColors.DarkElevated)
                    .clickable { onOpenGroup() }
                    .padding(horizontal = 12.dp, vertical = 10.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Icon(Icons.Default.Groups, contentDescription = null, tint = CockpitColors.NeonCyan, modifier = Modifier.size(18.dp))
                    Text(
                        text = "GROUP INTERCOM (CARDO / SENA / EDYELL)",
                        color = CockpitColors.TextBright,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Bold,
                        fontFamily = FontFamily.Monospace
                    )
                }
                Text("SETUP", color = CockpitColors.NeonCyan, fontSize = 11.sp, fontWeight = FontWeight.Black)
            }
        } else {
            // 1-Tap Glove-Friendly Rider Beacons
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                BeaconType.entries.filter { it.isQuickButton }.forEach { beacon ->
                    val color = remember(beacon.colorHex) {
                        Color(beacon.colorHex.toColorInt())
                    }
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .clip(RoundedCornerShape(10.dp))
                            .background(CockpitColors.DarkElevated)
                            .border(1.5.dp, color, RoundedCornerShape(10.dp))
                            .clickable { bridgeManager.sendGroupBeacon(beacon) }
                            .padding(vertical = 10.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = beacon.label,
                            color = color,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Black,
                            fontFamily = FontFamily.Monospace
                        )
                    }
                }
            }

            // Easy Tap-to-Talk / Vol-Down + Hands-Free VOX Universal Intercom Controls
            val isTalking by bridgeManager.isPttActive.collectAsState()
            val isVoxEnabled by bridgeManager.isVoxEnabled.collectAsState()
            val isVoxSpeaking by bridgeManager.voicePTTManager.isVoxSpeaking.collectAsState()
            val pttColor by animateColorAsState(
                targetValue = when {
                    isTalking || isVoxSpeaking -> CockpitColors.HazardRed
                    isVoxEnabled -> CockpitColors.SignalGreen
                    else -> CockpitColors.NeonCyan
                },
                label = "PttColor"
            )
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .clip(RoundedCornerShape(12.dp))
                        .background(if (isTalking || isVoxSpeaking) CockpitColors.HazardRed else CockpitColors.DarkElevated)
                        .border(1.5.dp, pttColor, RoundedCornerShape(12.dp))
                        .clickable { bridgeManager.togglePttRecording() }
                        .padding(vertical = 12.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Default.Mic,
                            contentDescription = "Tap to Talk",
                            tint = when {
                                isTalking || isVoxSpeaking -> CockpitColors.PureBlack
                                isVoxEnabled -> CockpitColors.SignalGreen
                                else -> CockpitColors.NeonCyan
                            },
                            modifier = Modifier.size(18.dp)
                        )
                        Text(
                            text = when {
                                isTalking -> "RECORDING... TAP TO SEND"
                                isVoxSpeaking -> "VOX SPEAKING..."
                                isVoxEnabled -> "VOX ARMED (JUST SPEAK)"
                                else -> "TAP TO TALK (OR VOL-)"
                            },
                            color = if (isTalking || isVoxSpeaking) CockpitColors.PureBlack else CockpitColors.TextBright,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Black,
                            fontFamily = FontFamily.Monospace
                        )
                    }
                }

                // 1-Tap VOX Hands-Free Toggle Pill
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(12.dp))
                        .background(if (isVoxEnabled) CockpitColors.SignalGreen else CockpitColors.DarkElevated)
                        .border(
                            1.5.dp,
                            if (isVoxEnabled) CockpitColors.SignalGreen else CockpitColors.BorderSubtle,
                            RoundedCornerShape(12.dp)
                        )
                        .clickable { bridgeManager.setVoxEnabled(!isVoxEnabled) }
                        .padding(horizontal = 10.dp, vertical = 12.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = if (isVoxEnabled) "VOX ON" else "VOX",
                        color = if (isVoxEnabled) CockpitColors.PureBlack else CockpitColors.TextMuted,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Black,
                        fontFamily = FontFamily.Monospace
                    )
                }

                InfoTipButton(
                    title = "HANDS-FREE VOX & PUSH-TO-TALK",
                    description = "• VOX ON (Zero-Touch): Automatically listens on your helmet/earbud mic, sends your voice when you speak, and stops after 1.2s of silence.\n\n• TAP TO TALK / VOL-: Tap once (or press Volume Down) to record, tap again to send.\n\n• 1-Tap Beacons (FUEL / STOP / HAZARD / OK) also speak aloud into every rider's helmet!"
                )
            }
        }
    }
}

@Composable
private fun TopCockpitBar(
    connectionStatus: ConnectionStatus,
    deviceName: String?,
    batteryLevel: Int?,
    isCharging: Boolean,
    isTtsEnabled: Boolean,
    headsetStatus: HeadsetStatus,
    groupStatus: GroupStatus,
    groupCount: Int,
    onToggleTts: () -> Unit,
    onOpenGroup: () -> Unit,
    onOpenTutorial: () -> Unit,
    onOpenSettings: () -> Unit,
    onLaunchAndroidAuto: () -> Unit,
    onOpenLiveMirror: () -> Unit,
    isAutoDashboardMode: Boolean = false,
    isSoloMode: Boolean = false
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .background(CockpitColors.DarkSurface)
            .border(1.dp, CockpitColors.BorderSubtle, RoundedCornerShape(16.dp))
            .padding(horizontal = 12.dp, vertical = 8.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        // Link Status Pill
        val statusColor by animateColorAsState(
            targetValue = if (isSoloMode) {
                CockpitColors.SignalGreen
            } else {
                when (connectionStatus) {
                    ConnectionStatus.CONNECTED -> CockpitColors.SignalGreen
                    ConnectionStatus.CONNECTING -> CockpitColors.NeonYellow
                    ConnectionStatus.LISTENING -> CockpitColors.NeonCyan
                    ConnectionStatus.DISCONNECTED -> CockpitColors.HazardRed
                }
            },
            label = "StatusColorAnim"
        )

        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(9.dp)
                    .clip(CircleShape)
                    .background(statusColor)
            )
            Text(
                text = if (isSoloMode) {
                    "SOLO"
                } else {
                    when (connectionStatus) {
                        ConnectionStatus.CONNECTED -> (deviceName ?: "LINK").take(10)
                        ConnectionStatus.CONNECTING -> "LINKING"
                        ConnectionStatus.LISTENING -> "STANDBY"
                        ConnectionStatus.DISCONNECTED -> "OFFLINE"
                    }
                },
                color = statusColor,
                fontSize = 11.sp,
                fontWeight = FontWeight.Bold,
                fontFamily = FontFamily.Monospace
            )
        }

        // Helmet & Group Pills
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            // Helmet Headset Indicator
            Box(
                modifier = Modifier
                    .clip(RoundedCornerShape(8.dp))
                    .background(CockpitColors.DarkElevated)
                    .clickable { onOpenGroup() }
                    .padding(horizontal = 7.dp, vertical = 4.dp)
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(3.dp)
                ) {
                    Icon(
                        imageVector = Icons.Default.Headset,
                        contentDescription = "Helmet",
                        tint = if (headsetStatus.isConnected) CockpitColors.SignalGreen else CockpitColors.TextDim,
                        modifier = Modifier.size(14.dp)
                    )
                    Text(
                        text = if (headsetStatus.isConnected) (headsetStatus.deviceName ?: "BT").take(8) else "NO BT",
                        color = if (headsetStatus.isConnected) CockpitColors.SignalGreen else CockpitColors.TextDim,
                        fontSize = 10.sp,
                        fontWeight = FontWeight.Bold
                    )
                }
            }

            // Group Pill
            val groupActive = groupStatus == GroupStatus.HOSTING || groupStatus == GroupStatus.CONNECTED
            Box(
                modifier = Modifier
                    .clip(RoundedCornerShape(8.dp))
                    .background(CockpitColors.DarkElevated)
                    .clickable { onOpenGroup() }
                    .padding(horizontal = 7.dp, vertical = 4.dp)
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(3.dp)
                ) {
                    Icon(
                        imageVector = Icons.Default.Groups,
                        contentDescription = "Group",
                        tint = if (groupActive) CockpitColors.NeonYellow else CockpitColors.NeonCyan,
                        modifier = Modifier.size(14.dp)
                    )
                    Text(
                        text = if (groupActive) "PACK ($groupCount)" else "GROUP",
                        color = if (groupActive) CockpitColors.NeonYellow else CockpitColors.TextBright,
                        fontSize = 10.sp,
                        fontWeight = FontWeight.Bold
                    )
                }
            }

            // Built-in Free Auto Dashboard Toggle
            Box(
                modifier = Modifier
                    .clip(RoundedCornerShape(8.dp))
                    .background(if (isAutoDashboardMode) CockpitColors.NeonCyan else CockpitColors.DarkElevated)
                    .clickable { onLaunchAndroidAuto() }
                    .padding(horizontal = 8.dp, vertical = 4.dp)
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(3.dp)
                ) {
                    Icon(
                        imageVector = Icons.Default.DirectionsCar,
                        contentDescription = "Auto Dashboard",
                        tint = if (isAutoDashboardMode) CockpitColors.PureBlack else CockpitColors.NeonCyan,
                        modifier = Modifier.size(14.dp)
                    )
                    Text(
                        text = if (isAutoDashboardMode) "HUD" else "AUTO",
                        color = if (isAutoDashboardMode) CockpitColors.PureBlack else CockpitColors.NeonCyan,
                        fontSize = 10.sp,
                        fontWeight = FontWeight.Black
                    )
                }
            }

            if (!isSoloMode) {
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(8.dp))
                        .background(CockpitColors.DarkElevated)
                        .border(1.dp, CockpitColors.SignalGreen.copy(alpha = 0.5f), RoundedCornerShape(8.dp))
                        .clickable { onOpenLiveMirror() }
                        .padding(horizontal = 8.dp, vertical = 4.dp)
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .size(7.dp)
                                .clip(CircleShape)
                                .background(CockpitColors.SignalGreen)
                        )
                        Text(
                            text = "LIVE",
                            color = CockpitColors.SignalGreen,
                            fontSize = 10.sp,
                            fontWeight = FontWeight.Black
                        )
                    }
                }
            }
        }

        // Pocket Phone Battery & Audio
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            if (batteryLevel != null) {
                val batColor = when {
                    batteryLevel > 35 -> CockpitColors.SignalGreen
                    batteryLevel > 15 -> CockpitColors.NeonYellow
                    else -> CockpitColors.HazardRed
                }

                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(2.dp)
                ) {
                    Icon(
                        imageVector = if (isCharging) Icons.Default.BatteryChargingFull else Icons.Default.BatteryFull,
                        contentDescription = "Pocket Battery",
                        tint = batColor,
                        modifier = Modifier.size(16.dp)
                    )
                    Text(
                        text = "$batteryLevel%",
                        color = batColor,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Bold,
                        fontFamily = FontFamily.Monospace
                    )
                }
            }

            IconButton(
                onClick = onToggleTts,
                modifier = Modifier.size(28.dp)
            ) {
                Icon(
                    imageVector = if (isTtsEnabled) Icons.AutoMirrored.Filled.VolumeUp else Icons.AutoMirrored.Filled.VolumeOff,
                    contentDescription = "TTS Voice",
                    tint = if (isTtsEnabled) CockpitColors.NeonCyan else CockpitColors.TextDim,
                    modifier = Modifier.size(18.dp)
                )
            }

            TutorialButton(onClick = onOpenTutorial)

            IconButton(
                onClick = onOpenSettings,
                modifier = Modifier.size(28.dp)
            ) {
                Icon(
                    imageVector = Icons.Default.Settings,
                    contentDescription = "Settings",
                    tint = CockpitColors.TextBright,
                    modifier = Modifier.size(18.dp)
                )
            }
        }
    }
}

@Composable
private fun ActiveNotificationCard(
    notification: NotificationPacket,
    onDismiss: () -> Unit
) {
    var progress by remember { mutableFloatStateOf(1f) }
    LaunchedEffect(notification.id) {
        val durationMs = if (notification.isCall) 30000L else 10000L
        val stepMs = 50L
        val totalSteps = durationMs / stepMs
        for (i in totalSteps downTo 0) {
            progress = i.toFloat() / totalSteps
            delay(stepMs)
        }
        onDismiss()
    }

    val accentColor = remember(notification.accentColorHex) {
        try {
            Color(notification.accentColorHex.toColorInt())
        } catch (_: Exception) {
            CockpitColors.NeonCyan
        }
    }

    val infiniteTransition = rememberInfiniteTransition(label = "CallPulseTransition")
    val pulseScale by infiniteTransition.animateFloat(
        initialValue = 1f,
        targetValue = if (notification.isCall) 1.03f else 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(400, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "PulseScale"
    )

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .scale(pulseScale)
            .clip(RoundedCornerShape(24.dp))
            .background(CockpitColors.DarkSurface)
            .border(2.5.dp, accentColor, RoundedCornerShape(24.dp))
            .clickable { onDismiss() }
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
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(8.dp))
                        .background(accentColor)
                        .padding(horizontal = 10.dp, vertical = 4.dp)
                ) {
                    Text(
                        text = notification.appName.uppercase(),
                        color = CockpitColors.PureBlack,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Black
                    )
                }

                if (notification.isCall) {
                    Text(
                        text = "PRIORITY ALERT",
                        color = CockpitColors.HazardRed,
                        fontSize = 13.sp,
                        fontWeight = FontWeight.Black,
                        letterSpacing = 1.sp
                    )
                }
            }

            IconButton(
                onClick = onDismiss,
                modifier = Modifier
                    .size(34.dp)
                    .clip(CircleShape)
                    .background(CockpitColors.DarkElevated)
            ) {
                Icon(
                    imageVector = Icons.Default.Close,
                    contentDescription = "Dismiss",
                    tint = CockpitColors.TextBright,
                    modifier = Modifier.size(16.dp)
                )
            }
        }

        Text(
            text = notification.title,
            color = CockpitColors.TextBright,
            fontSize = if (notification.isCall) 30.sp else 26.sp,
            fontWeight = FontWeight.ExtraBold,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )

        if (notification.text.isNotBlank()) {
            Text(
                text = notification.text,
                color = CockpitColors.TextMuted,
                fontSize = 18.sp,
                fontWeight = FontWeight.Medium,
                maxLines = 3,
                overflow = TextOverflow.Ellipsis,
                lineHeight = 24.sp
            )
        }

        Spacer(modifier = Modifier.height(2.dp))

        LinearProgressIndicator(
            progress = { progress },
            modifier = Modifier
                .fillMaxWidth()
                .height(6.dp)
                .clip(RoundedCornerShape(3.dp)),
            color = accentColor,
            trackColor = CockpitColors.DarkElevated,
        )
    }
}

@Composable
private fun RestingCockpitDisplay(
    timeStr: String,
    secStr: String,
    elapsedSeconds: Long,
    rideState: RideState,
    autoDetectRide: Boolean,
    onStartRide: () -> Unit,
    onPauseRide: () -> Unit,
    onStopRide: () -> Unit,
    onToggleAutoDetect: () -> Unit,
    compact: Boolean
) {
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
        modifier = Modifier.fillMaxWidth()
    ) {
        Row(
            verticalAlignment = Alignment.Bottom,
            horizontalArrangement = Arrangement.Center
        ) {
            Text(
                text = timeStr,
                color = CockpitColors.TextBright,
                fontSize = if (compact) 64.sp else 86.sp,
                fontWeight = FontWeight.Black,
                fontFamily = FontFamily.Monospace,
                letterSpacing = (-2).sp
            )
            Text(
                text = secStr,
                color = CockpitColors.NeonCyan,
                fontSize = if (compact) 26.sp else 34.sp,
                fontWeight = FontWeight.Bold,
                fontFamily = FontFamily.Monospace,
                modifier = Modifier.padding(bottom = if (compact) 10.dp else 14.dp)
            )
        }

        Spacer(modifier = Modifier.height(8.dp))

        val hours = elapsedSeconds / 3600
        val mins = (elapsedSeconds % 3600) / 60
        val secs = elapsedSeconds % 60
        val durationStr = if (hours > 0) {
            String.format(Locale.getDefault(), "%02d:%02d:%02d", hours, mins, secs)
        } else {
            String.format(Locale.getDefault(), "%02d:%02d", mins, secs)
        }

        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            // Ride Timer + Start/Pause Pill
            Row(
                modifier = Modifier
                    .clip(RoundedCornerShape(20.dp))
                    .background(CockpitColors.DarkElevated)
                    .border(
                        1.dp,
                        when (rideState) {
                            RideState.RIDING -> CockpitColors.SignalGreen
                            RideState.PAUSED -> CockpitColors.NeonYellow
                            RideState.IDLE -> CockpitColors.BorderSubtle
                        },
                        RoundedCornerShape(20.dp)
                    )
                    .clickable {
                        if (rideState == RideState.RIDING) onPauseRide() else onStartRide()
                    }
                    .padding(horizontal = 14.dp, vertical = 7.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Icon(
                    imageVector = if (rideState == RideState.RIDING) Icons.Default.Pause else Icons.Default.PlayArrow,
                    contentDescription = if (rideState == RideState.RIDING) "Pause Ride" else "Start Ride",
                    tint = when (rideState) {
                        RideState.RIDING -> CockpitColors.SignalGreen
                        RideState.PAUSED -> CockpitColors.NeonYellow
                        RideState.IDLE -> CockpitColors.NeonCyan
                    },
                    modifier = Modifier.size(16.dp)
                )
                Text(
                    text = when (rideState) {
                        RideState.IDLE -> "START RIDE"
                        RideState.RIDING -> "RIDE $durationStr"
                        RideState.PAUSED -> "PAUSED $durationStr"
                    },
                    color = when (rideState) {
                        RideState.IDLE -> CockpitColors.NeonCyan
                        RideState.RIDING -> CockpitColors.SignalGreen
                        RideState.PAUSED -> CockpitColors.NeonYellow
                    },
                    fontSize = 13.sp,
                    fontWeight = FontWeight.Black,
                    fontFamily = FontFamily.Monospace
                )
            }

            // Stop / Reset button when ride is active or paused
            if (rideState != RideState.IDLE) {
                Box(
                    modifier = Modifier
                        .size(34.dp)
                        .clip(CircleShape)
                        .background(CockpitColors.DarkElevated)
                        .border(1.dp, CockpitColors.HazardRed, CircleShape)
                        .clickable { onStopRide() },
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Default.Stop,
                        contentDescription = "Stop & Reset Ride",
                        tint = CockpitColors.HazardRed,
                        modifier = Modifier.size(16.dp)
                    )
                }
            }

            // Auto-Detect Toggle Pill
            Box(
                modifier = Modifier
                    .clip(RoundedCornerShape(14.dp))
                    .background(CockpitColors.DarkElevated)
                    .border(
                        1.dp,
                        if (autoDetectRide) CockpitColors.NeonCyan else CockpitColors.BorderSubtle,
                        RoundedCornerShape(14.dp)
                    )
                    .clickable { onToggleAutoDetect() }
                    .padding(horizontal = 9.dp, vertical = 7.dp)
            ) {
                Text(
                    text = if (autoDetectRide) "AUTO ON" else "MANUAL",
                    color = if (autoDetectRide) CockpitColors.NeonCyan else CockpitColors.TextDim,
                    fontSize = 10.sp,
                    fontWeight = FontWeight.Bold,
                    fontFamily = FontFamily.Monospace
                )
            }

            InfoTipButton(
                title = "RIDE TIMER & AUTO-DETECT",
                description = "• Tap START RIDE / RIDE to start or pause your trip timer anytime, or tap the red Stop icon to reset.\n\n• When AUTO ON is enabled, your ride timer automatically starts when your Main Phone connects via Bluetooth and pauses if it disconnects."
            )
        }
    }
}

@Composable
private fun BottomCockpitTray(
    recentNotifications: List<NotificationPacket>,
    onSelectNotification: (NotificationPacket) -> Unit,
    onSendTestAlert: () -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(18.dp))
            .background(CockpitColors.DarkSurface)
            .border(1.dp, CockpitColors.BorderSubtle, RoundedCornerShape(18.dp))
            .padding(12.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = "RECENT ALERTS (${recentNotifications.size})",
                color = CockpitColors.TextDim,
                fontSize = 11.sp,
                fontWeight = FontWeight.Bold,
                fontFamily = FontFamily.Monospace,
                letterSpacing = 1.sp
            )

            Box(
                modifier = Modifier
                    .clip(RoundedCornerShape(8.dp))
                    .background(CockpitColors.DarkElevated)
                    .clickable { onSendTestAlert() }
                    .padding(horizontal = 10.dp, vertical = 4.dp)
            ) {
                Text(
                    text = "+ TEST ALERT",
                    color = CockpitColors.NeonCyan,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Bold
                )
            }
        }

        if (recentNotifications.isEmpty()) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(vertical = 8.dp),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = "No alerts on this ride yet • Safe travels",
                    color = CockpitColors.TextDim,
                    fontSize = 12.sp
                )
            }
        } else {
            Column(
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                recentNotifications.take(2).forEach { notif ->
                    RecentNotificationItem(notif = notif, onClick = { onSelectNotification(notif) })
                }
            }
        }
    }
}

@Composable
private fun RecentNotificationItem(
    notif: NotificationPacket,
    onClick: () -> Unit
) {
    val accentColor = remember(notif.accentColorHex) {
        try {
            Color(notif.accentColorHex.toColorInt())
        } catch (_: Exception) {
            CockpitColors.NeonCyan
        }
    }

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .background(CockpitColors.DarkElevated)
            .clickable { onClick() }
            .padding(horizontal = 12.dp, vertical = 7.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Box(
            modifier = Modifier
                .size(6.dp)
                .clip(CircleShape)
                .background(accentColor)
        )
        Text(
            text = notif.appName,
            color = accentColor,
            fontSize = 11.sp,
            fontWeight = FontWeight.Bold,
            maxLines = 1
        )
        Text(
            text = notif.title,
            color = CockpitColors.TextBright,
            fontSize = 13.sp,
            fontWeight = FontWeight.SemiBold,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f)
        )
        Text(
            text = SimpleDateFormat("HH:mm", Locale.getDefault()).format(Date(notif.timestamp)),
            color = CockpitColors.TextDim,
            fontSize = 11.sp,
            fontFamily = FontFamily.Monospace
        )
    }
}

@Composable
private fun RideNavDialog(
    onLaunchMaps: () -> Unit,
    onLaunchWaze: () -> Unit,
    onLaunchHUR: () -> Unit,
    onDismiss: () -> Unit
) {
    androidx.compose.ui.window.Dialog(onDismissRequest = onDismiss) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(24.dp))
                .background(CockpitColors.DarkSurface)
                .border(1.5.dp, CockpitColors.BorderSubtle, RoundedCornerShape(24.dp))
                .padding(20.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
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
                    Icon(Icons.Default.DirectionsCar, contentDescription = null, tint = CockpitColors.NeonCyan)
                    Text(
                        text = "FREE RIDE NAVIGATION",
                        color = CockpitColors.TextBright,
                        fontSize = 15.sp,
                        fontWeight = FontWeight.Black,
                        fontFamily = FontFamily.Monospace
                    )
                }
                IconButton(onClick = onDismiss, modifier = Modifier.size(28.dp)) {
                    Icon(Icons.Default.Close, contentDescription = "Close", tint = CockpitColors.TextBright)
                }
            }

            Text(
                text = "Use free Google Maps or Waze right on this mounted phone (download offline maps in Google Maps if riding without a SIM!).",
                color = CockpitColors.TextMuted,
                fontSize = 13.sp
            )

            androidx.compose.material3.Button(
                onClick = onLaunchMaps,
                modifier = Modifier.fillMaxWidth().height(48.dp),
                shape = RoundedCornerShape(12.dp),
                colors = androidx.compose.material3.ButtonDefaults.buttonColors(
                    containerColor = CockpitColors.NeonCyan,
                    contentColor = CockpitColors.PureBlack
                )
            ) {
                Text("LAUNCH GOOGLE MAPS (FREE)", fontWeight = FontWeight.Black)
            }

            androidx.compose.material3.Button(
                onClick = onLaunchWaze,
                modifier = Modifier.fillMaxWidth().height(44.dp),
                shape = RoundedCornerShape(12.dp),
                colors = androidx.compose.material3.ButtonDefaults.buttonColors(
                    containerColor = CockpitColors.DarkElevated,
                    contentColor = CockpitColors.TextBright
                )
            ) {
                Text("LAUNCH WAZE (FREE)", fontWeight = FontWeight.Bold)
            }

            androidx.compose.material3.Button(
                onClick = onLaunchHUR,
                modifier = Modifier.fillMaxWidth().height(42.dp),
                shape = RoundedCornerShape(12.dp),
                colors = androidx.compose.material3.ButtonDefaults.buttonColors(
                    containerColor = CockpitColors.PureBlack,
                    contentColor = CockpitColors.TextMuted
                )
            ) {
                Text("Android Auto / HUR (Optional)", fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
            }
        }
    }
}

private fun launchPackageOrPlayStore(context: Context, packageName: String, label: String) {
    val launchIntent = context.packageManager.getLaunchIntentForPackage(packageName)
    if (launchIntent != null) {
        launchIntent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        context.startActivity(launchIntent)
        return
    }
    try {
        val market = Intent(
            Intent.ACTION_VIEW,
            android.net.Uri.parse("market://details?id=$packageName")
        ).apply { addFlags(Intent.FLAG_ACTIVITY_NEW_TASK) }
        context.startActivity(market)
    } catch (_: Exception) {
    }
}

private fun createTestPacket(): NotificationPacket = NotificationPacket(
    id = "test_${System.currentTimeMillis()}",
    packageName = "com.whatsapp",
    appName = "WhatsApp",
    title = "Alex Rider",
    text = "Meeting at the mountain pass in 15 mins!",
    accentColorHex = "#25D366",
    isCall = false
)

private fun launchAndroidAutoOrHUR(context: Context) {
    val pm = context.packageManager
    val packages = listOf(
        "gb.xxy.hr",
        "gb.xxy.hrtrial",
        "com.google.android.projection.gearhead"
    )

    for (pkg in packages) {
        val launchIntent = pm.getLaunchIntentForPackage(pkg)
        if (launchIntent != null) {
            launchIntent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            context.startActivity(launchIntent)
            return
        }
    }

    try {
        val webIntent = Intent(
            Intent.ACTION_VIEW,
            android.net.Uri.parse("market://search?q=Headunit+Reloaded")
        ).apply { addFlags(Intent.FLAG_ACTIVITY_NEW_TASK) }
        context.startActivity(webIntent)
    } catch (_: Exception) {
    }
}
