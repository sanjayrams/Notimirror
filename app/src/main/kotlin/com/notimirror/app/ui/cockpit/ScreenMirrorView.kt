package com.notimirror.app.ui.cockpit

import android.view.SurfaceHolder
import android.view.SurfaceView
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.TouchApp
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import com.notimirror.app.data.BridgeManager
import com.notimirror.app.mirror.MirrorClientState
import com.notimirror.app.mirror.ScreenMirrorClient
import com.notimirror.app.ui.theme.CockpitColors

@Composable
fun ScreenMirrorView(
    bridgeManager: BridgeManager,
    onExit: () -> Unit
) {
    val client = remember { ScreenMirrorClient() }
    val clientState by client.state.collectAsState()
    val videoAspect by client.videoAspect.collectAsState()

    var hostIp by remember {
        mutableStateOf(bridgeManager.groupRideManager.getWifiGatewayIp() ?: "192.168.43.1")
    }
    var surfaceReady by remember { mutableStateOf<android.view.Surface?>(null) }

    DisposableEffect(Unit) {
        onDispose {
            client.disconnect()
        }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(CockpitColors.PureBlack)
    ) {
        if (clientState == MirrorClientState.DISCONNECTED) {
            // Connection Setup Overlay
            Column(
                modifier = Modifier
                    .align(Alignment.Center)
                    .fillMaxWidth(0.9f)
                    .clip(RoundedCornerShape(22.dp))
                    .background(CockpitColors.DarkSurface)
                    .border(1.5.dp, CockpitColors.BorderSubtle, RoundedCornerShape(22.dp))
                    .padding(20.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "LIVE SCREEN MIRROR",
                        color = CockpitColors.NeonCyan,
                        fontSize = 15.sp,
                        fontWeight = FontWeight.Black,
                        fontFamily = FontFamily.Monospace
                    )
                    Icon(
                        imageVector = Icons.Default.Close,
                        contentDescription = "Exit",
                        tint = CockpitColors.TextBright,
                        modifier = Modifier.size(22.dp).clickable { onExit() }
                    )
                }

                Text(
                    text = "1. On your Main Phone, enable Portable Hotspot and tap 'Start Live Screen Mirror'.\n2. Connect this phone to that Hotspot and tap Connect below.",
                    color = CockpitColors.TextMuted,
                    fontSize = 13.sp,
                    lineHeight = 19.sp
                )

                OutlinedTextField(
                    value = hostIp,
                    onValueChange = { hostIp = it },
                    label = { Text("Main Phone Hotspot IP") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedTextColor = CockpitColors.TextBright,
                        unfocusedTextColor = CockpitColors.TextBright,
                        focusedBorderColor = CockpitColors.NeonCyan,
                        unfocusedBorderColor = CockpitColors.BorderSubtle
                    )
                )

                Button(
                    onClick = {
                        surfaceReady?.let { surf ->
                            client.connect(hostIp, surf)
                        }
                    },
                    enabled = surfaceReady != null && hostIp.isNotBlank(),
                    modifier = Modifier.fillMaxWidth().height(50.dp),
                    shape = RoundedCornerShape(12.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = CockpitColors.NeonCyan,
                        contentColor = CockpitColors.PureBlack
                    )
                ) {
                    Text("CONNECT & STREAM SCREEN", fontWeight = FontWeight.Black)
                }
            }
        }

        // Hardware-Accelerated H.264 Video Surface + Touch Forwarding
        Box(
            modifier = Modifier
                .align(Alignment.Center)
                .aspectRatio(videoAspect.coerceIn(0.4f, 2.2f))
                .pointerInput(clientState) {
                    if (clientState != MirrorClientState.STREAMING) return@pointerInput
                    awaitEachGesture {
                        val down = awaitFirstDown()
                        val startTime = System.currentTimeMillis()
                        val startPos = down.position
                        var lastPos = startPos
                        while (true) {
                            val event = awaitPointerEvent()
                            val change = event.changes.firstOrNull() ?: break
                            lastPos = change.position
                            if (!change.pressed) break
                        }
                        val dur = (System.currentTimeMillis() - startTime).coerceIn(45L, 1200L)
                        val w = size.width.toFloat().coerceAtLeast(1f)
                        val h = size.height.toFloat().coerceAtLeast(1f)
                        client.sendGesture(
                            normX1 = startPos.x / w,
                            normY1 = startPos.y / h,
                            normX2 = lastPos.x / w,
                            normY2 = lastPos.y / h,
                            durationMs = dur
                        )
                    }
                }
        ) {
            AndroidView(
                factory = { ctx ->
                    SurfaceView(ctx).apply {
                        holder.addCallback(object : SurfaceHolder.Callback {
                            override fun surfaceCreated(holder: SurfaceHolder) {
                                surfaceReady = holder.surface
                            }

                            override fun surfaceChanged(holder: SurfaceHolder, format: Int, width: Int, height: Int) {
                                surfaceReady = holder.surface
                            }

                            override fun surfaceDestroyed(holder: SurfaceHolder) {
                                surfaceReady = null
                                client.disconnect()
                            }
                        })
                    }
                },
                modifier = Modifier.fillMaxSize()
            )
        }

        // Compact Floating Control Pill
        if (clientState != MirrorClientState.DISCONNECTED) {
            Row(
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .padding(top = 8.dp)
                    .clip(RoundedCornerShape(20.dp))
                    .background(CockpitColors.DarkSurface.copy(alpha = 0.85f))
                    .border(1.dp, CockpitColors.BorderSubtle, RoundedCornerShape(20.dp))
                    .padding(horizontal = 12.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Icon(
                    imageVector = Icons.Default.TouchApp,
                    contentDescription = null,
                    tint = if (clientState == MirrorClientState.STREAMING) CockpitColors.SignalGreen else CockpitColors.NeonYellow,
                    modifier = Modifier.size(15.dp)
                )
                Text(
                    text = if (clientState == MirrorClientState.STREAMING) "LIVE • TOUCH ON" else "CONNECTING...",
                    color = CockpitColors.TextBright,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Black,
                    fontFamily = FontFamily.Monospace
                )
                Box(
                    modifier = Modifier
                        .size(24.dp)
                        .clip(CircleShape)
                        .background(CockpitColors.HazardRed)
                        .clickable {
                            client.disconnect()
                            onExit()
                        },
                    contentAlignment = Alignment.Center
                ) {
                    Icon(Icons.Default.Close, contentDescription = "Exit", tint = CockpitColors.PureBlack, modifier = Modifier.size(14.dp))
                }
            }
        }
    }
}
