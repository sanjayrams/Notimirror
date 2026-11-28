package com.notimirror.app.ui.cockpit

import android.content.res.Configuration
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material.icons.filled.ArrowUpward
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Flag
import androidx.compose.material.icons.filled.Groups
import androidx.compose.material.icons.filled.Map
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.MusicNote
import androidx.compose.material.icons.filled.Navigation
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.SkipNext
import androidx.compose.material.icons.filled.SkipPrevious
import androidx.compose.material.icons.filled.TurnLeft
import androidx.compose.material.icons.filled.TurnRight
import androidx.compose.material.icons.filled.TurnSlightLeft
import androidx.compose.material.icons.filled.TurnSlightRight
import androidx.compose.material.icons.filled.UTurnLeft
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.graphics.toColorInt
import com.notimirror.app.data.BridgeManager
import com.notimirror.app.group.GroupStatus
import com.notimirror.app.model.BeaconType
import com.notimirror.app.model.MediaAction
import com.notimirror.app.model.MediaPlaybackPacket
import com.notimirror.app.model.NavDirection
import com.notimirror.app.model.NavTurnPacket
import com.notimirror.app.model.NotificationPacket
import com.notimirror.app.ui.theme.CockpitColors

@Composable
fun AutoDashboardView(
    bridgeManager: BridgeManager,
    timeStr: String,
    onOpenGoogleMaps: () -> Unit,
    onOpenGroup: () -> Unit,
    onExitAutoMode: () -> Unit
) {
    val isLandscape = LocalConfiguration.current.orientation == Configuration.ORIENTATION_LANDSCAPE
    val navTurn by bridgeManager.navTurn.collectAsState()
    val mediaPlayback by bridgeManager.mediaPlayback.collectAsState()
    val activeNotification by bridgeManager.activeNotification.collectAsState()
    val groupStatus by bridgeManager.groupRideManager.status.collectAsState()
    val isTalking by bridgeManager.isPttActive.collectAsState()

    val isInGroup = groupStatus == GroupStatus.HOSTING || groupStatus == GroupStatus.CONNECTED

    if (isLandscape) {
        // Android Auto Landscape Split Layout: Dock + Large Nav Tile + Stacked Media & Comms Tiles
        Row(
            modifier = Modifier.fillMaxSize(),
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            // Left Dock Rail
            Column(
                modifier = Modifier
                    .width(64.dp)
                    .fillMaxHeight()
                    .clip(RoundedCornerShape(18.dp))
                    .background(CockpitColors.DarkSurface)
                    .border(1.dp, CockpitColors.BorderSubtle, RoundedCornerShape(18.dp))
                    .padding(vertical = 12.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.SpaceBetween
            ) {
                Text(
                    text = timeStr,
                    color = CockpitColors.TextBright,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.Black,
                    fontFamily = FontFamily.Monospace
                )

                Column(
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    DockButton(Icons.Default.Map, CockpitColors.NeonCyan, onOpenGoogleMaps)
                    DockButton(Icons.Default.Groups, CockpitColors.NeonYellow, onOpenGroup)
                    if (isInGroup) {
                        DockButton(
                            Icons.Default.Mic,
                            if (isTalking) CockpitColors.HazardRed else CockpitColors.SignalGreen
                        ) { bridgeManager.togglePttRecording() }
                    }
                }

                DockButton(Icons.Default.Close, CockpitColors.TextMuted, onExitAutoMode)
            }

            // Primary Navigation Tile
            Box(
                modifier = Modifier
                    .weight(0.55f)
                    .fillMaxHeight()
            ) {
                NavigationTile(
                    navTurn = navTurn,
                    onOpenGoogleMaps = onOpenGoogleMaps
                )
            }

            // Right Stacked Tiles (Media + Alerts/Beacons)
            Column(
                modifier = Modifier
                    .weight(0.45f)
                    .fillMaxHeight(),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                MediaTile(
                    media = mediaPlayback,
                    onCommand = { bridgeManager.sendMediaCommand(it) },
                    modifier = Modifier.weight(0.48f)
                )
                CommsTile(
                    notification = activeNotification,
                    isInGroup = isInGroup,
                    isTalking = isTalking,
                    onDismissNotif = { bridgeManager.clearActiveNotification() },
                    onBeacon = { bridgeManager.sendGroupBeacon(it) },
                    onTogglePtt = { bridgeManager.togglePttRecording() },
                    modifier = Modifier.weight(0.52f)
                )
            }
        }
    } else {
        // Portrait Android Auto 3-Tile Stack
        Column(
            modifier = Modifier.fillMaxSize(),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            NavigationTile(
                navTurn = navTurn,
                onOpenGoogleMaps = onOpenGoogleMaps,
                modifier = Modifier.weight(0.42f)
            )
            MediaTile(
                media = mediaPlayback,
                onCommand = { bridgeManager.sendMediaCommand(it) },
                modifier = Modifier.weight(0.28f)
            )
            CommsTile(
                notification = activeNotification,
                isInGroup = isInGroup,
                isTalking = isTalking,
                onDismissNotif = { bridgeManager.clearActiveNotification() },
                onBeacon = { bridgeManager.sendGroupBeacon(it) },
                onTogglePtt = { bridgeManager.togglePttRecording() },
                modifier = Modifier.weight(0.30f)
            )
        }
    }
}

@Composable
private fun DockButton(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    tint: Color,
    onClick: () -> Unit
) {
    Box(
        modifier = Modifier
            .size(44.dp)
            .clip(CircleShape)
            .background(CockpitColors.DarkElevated)
            .clickable { onClick() },
        contentAlignment = Alignment.Center
    ) {
        Icon(icon, contentDescription = null, tint = tint, modifier = Modifier.size(22.dp))
    }
}

@Composable
private fun NavigationTile(
    navTurn: NavTurnPacket?,
    onOpenGoogleMaps: () -> Unit,
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier
            .fillMaxSize()
            .clip(RoundedCornerShape(22.dp))
            .background(CockpitColors.DarkSurface)
            .border(
                1.5.dp,
                if (navTurn != null) CockpitColors.SignalGreen else CockpitColors.BorderSubtle,
                RoundedCornerShape(22.dp)
            )
            .padding(16.dp),
        verticalArrangement = Arrangement.SpaceBetween
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Icon(Icons.Default.Navigation, contentDescription = null, tint = CockpitColors.SignalGreen, modifier = Modifier.size(16.dp))
                Text(
                    text = if (navTurn != null) "LIVE TURN-BY-TURN" else "NAVIGATION",
                    color = CockpitColors.SignalGreen,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Black,
                    fontFamily = FontFamily.Monospace
                )
            }
            Box(
                modifier = Modifier
                    .clip(RoundedCornerShape(8.dp))
                    .background(CockpitColors.DarkElevated)
                    .clickable { onOpenGoogleMaps() }
                    .padding(horizontal = 10.dp, vertical = 5.dp)
            ) {
                Text("OPEN MAPS", color = CockpitColors.NeonCyan, fontSize = 11.sp, fontWeight = FontWeight.Bold)
            }
        }

        if (navTurn != null) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(14.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                val turnIcon = when (navTurn.direction) {
                    NavDirection.LEFT -> Icons.Default.TurnLeft
                    NavDirection.RIGHT -> Icons.Default.TurnRight
                    NavDirection.SLIGHT_LEFT -> Icons.Default.TurnSlightLeft
                    NavDirection.SLIGHT_RIGHT -> Icons.Default.TurnSlightRight
                    NavDirection.UTURN -> Icons.Default.UTurnLeft
                    NavDirection.ROUNDABOUT -> Icons.Default.Refresh
                    NavDirection.DESTINATION -> Icons.Default.Flag
                    NavDirection.STRAIGHT -> Icons.Default.ArrowUpward
                }
                Box(
                    modifier = Modifier
                        .size(68.dp)
                        .clip(RoundedCornerShape(16.dp))
                        .background(CockpitColors.SignalGreen),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(turnIcon, contentDescription = null, tint = CockpitColors.PureBlack, modifier = Modifier.size(44.dp))
                }

                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = navTurn.distance,
                        color = CockpitColors.TextBright,
                        fontSize = 30.sp,
                        fontWeight = FontWeight.Black,
                        fontFamily = FontFamily.Monospace,
                        maxLines = 1
                    )
                    Text(
                        text = navTurn.instruction,
                        color = CockpitColors.TextMuted,
                        fontSize = 16.sp,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
            if (navTurn.eta.isNotBlank()) {
                Text(
                    text = navTurn.eta,
                    color = CockpitColors.NeonYellow,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.Bold,
                    fontFamily = FontFamily.Monospace
                )
            }
        } else {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(
                    text = "Start Google Maps on your Main Phone to mirror turn arrows here, or tap OPEN MAPS to view full map.",
                    color = CockpitColors.TextMuted,
                    fontSize = 14.sp,
                    lineHeight = 20.sp
                )
            }
            Spacer(modifier = Modifier.height(4.dp))
        }
    }
}

@Composable
private fun MediaTile(
    media: MediaPlaybackPacket?,
    onCommand: (MediaAction) -> Unit,
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier
            .fillMaxSize()
            .clip(RoundedCornerShape(22.dp))
            .background(CockpitColors.DarkSurface)
            .border(1.dp, CockpitColors.BorderSubtle, RoundedCornerShape(22.dp))
            .padding(16.dp),
        verticalArrangement = Arrangement.SpaceBetween
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Icon(Icons.Default.MusicNote, contentDescription = null, tint = CockpitColors.WhatsAppGreen, modifier = Modifier.size(16.dp))
            Text(
                text = (media?.appName ?: "MEDIA PLAYER").uppercase(),
                color = CockpitColors.WhatsAppGreen,
                fontSize = 11.sp,
                fontWeight = FontWeight.Black,
                fontFamily = FontFamily.Monospace
            )
        }

        Column {
            Text(
                text = media?.trackTitle ?: "No music playing",
                color = CockpitColors.TextBright,
                fontSize = 18.sp,
                fontWeight = FontWeight.ExtraBold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            if (!media?.artist.isNullOrBlank()) {
                Text(
                    text = media?.artist.orEmpty(),
                    color = CockpitColors.TextMuted,
                    fontSize = 13.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceEvenly,
            verticalAlignment = Alignment.CenterVertically
        ) {
            IconButton(
                onClick = { onCommand(MediaAction.PREVIOUS) },
                modifier = Modifier.size(44.dp).clip(CircleShape).background(CockpitColors.DarkElevated)
            ) {
                Icon(Icons.Default.SkipPrevious, contentDescription = "Previous", tint = CockpitColors.TextBright)
            }
            IconButton(
                onClick = { onCommand(MediaAction.PLAY_PAUSE) },
                modifier = Modifier
                    .size(50.dp)
                    .clip(CircleShape)
                    .background(if (media?.isPlaying == true) CockpitColors.WhatsAppGreen else CockpitColors.NeonCyan)
            ) {
                Icon(
                    imageVector = if (media?.isPlaying == true) Icons.Default.Pause else Icons.Default.PlayArrow,
                    contentDescription = "Play/Pause",
                    tint = CockpitColors.PureBlack,
                    modifier = Modifier.size(26.dp)
                )
            }
            IconButton(
                onClick = { onCommand(MediaAction.NEXT) },
                modifier = Modifier.size(44.dp).clip(CircleShape).background(CockpitColors.DarkElevated)
            ) {
                Icon(Icons.Default.SkipNext, contentDescription = "Next", tint = CockpitColors.TextBright)
            }
        }
    }
}

@Composable
private fun CommsTile(
    notification: NotificationPacket?,
    isInGroup: Boolean,
    isTalking: Boolean,
    onDismissNotif: () -> Unit,
    onBeacon: (BeaconType) -> Unit,
    onTogglePtt: () -> Unit,
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier
            .fillMaxSize()
            .clip(RoundedCornerShape(22.dp))
            .background(CockpitColors.DarkSurface)
            .border(1.dp, CockpitColors.BorderSubtle, RoundedCornerShape(22.dp))
            .padding(14.dp),
        verticalArrangement = Arrangement.SpaceBetween
    ) {
        if (notification != null) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable { onDismissNotif() },
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = notification.appName.uppercase(),
                        color = CockpitColors.NeonCyan,
                        fontSize = 10.sp,
                        fontWeight = FontWeight.Black
                    )
                    Text(
                        text = notification.title,
                        color = CockpitColors.TextBright,
                        fontSize = 16.sp,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    if (notification.text.isNotBlank()) {
                        Text(
                            text = notification.text,
                            color = CockpitColors.TextMuted,
                            fontSize = 13.sp,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
                IconButton(onClick = onDismissNotif, modifier = Modifier.size(28.dp)) {
                    Icon(Icons.Default.Close, contentDescription = "Dismiss", tint = CockpitColors.TextDim, modifier = Modifier.size(16.dp))
                }
            }
        } else {
            Text(
                text = "ALERTS & GROUP INTERCOM",
                color = CockpitColors.TextDim,
                fontSize = 11.sp,
                fontWeight = FontWeight.Bold,
                fontFamily = FontFamily.Monospace
            )
        }

        if (isInGroup) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                BeaconType.entries.filter { it.isQuickButton }.forEach { beacon ->
                    val col = Color(beacon.colorHex.toColorInt())
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .clip(RoundedCornerShape(8.dp))
                            .background(CockpitColors.DarkElevated)
                            .border(1.dp, col, RoundedCornerShape(8.dp))
                            .clickable { onBeacon(beacon) }
                            .padding(vertical = 8.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(beacon.label, color = col, fontSize = 10.sp, fontWeight = FontWeight.Black)
                    }
                }
            }

            Button(
                onClick = onTogglePtt,
                modifier = Modifier.fillMaxWidth().height(40.dp),
                shape = RoundedCornerShape(10.dp),
                colors = ButtonDefaults.buttonColors(
                    containerColor = if (isTalking) CockpitColors.HazardRed else CockpitColors.NeonCyan,
                    contentColor = CockpitColors.PureBlack
                )
            ) {
                Text(
                    text = if (isTalking) "RECORDING... TAP TO SEND" else "TAP TO TALK (GROUP)",
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Black
                )
            }
        } else {
            Text(
                text = "All clear • Ready for calls & messages",
                color = CockpitColors.TextMuted,
                fontSize = 13.sp
            )
        }
    }
}
