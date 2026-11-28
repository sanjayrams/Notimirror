package com.notimirror.app.ui.group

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
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Groups
import androidx.compose.material.icons.filled.HeadsetMic
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Wifi
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.notimirror.app.data.BridgeManager
import com.notimirror.app.group.GroupStatus
import com.notimirror.app.group.WebIntercomServer
import com.notimirror.app.model.AudioRouteMode
import com.notimirror.app.ui.components.InfoTipButton
import com.notimirror.app.ui.components.QrCodeImage
import com.notimirror.app.ui.theme.CockpitColors

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun GroupSetupDialog(
    bridgeManager: BridgeManager,
    onDismiss: () -> Unit
) {
    val groupStatus by bridgeManager.groupRideManager.status.collectAsState()
    val localIp by bridgeManager.groupRideManager.localIp.collectAsState()
    val members by bridgeManager.groupRideManager.members.collectAsState()
    val discoveredHosts by bridgeManager.groupRideManager.discoveredHosts.collectAsState()
    val savedName by bridgeManager.riderName.collectAsState()
    val savedBrand by bridgeManager.intercomBrand.collectAsState()
    val audioRouteMode by bridgeManager.audioRouteMode.collectAsState()

    var riderName by remember(savedName) { mutableStateOf(savedName) }
    var intercomBrand by remember(savedBrand) { mutableStateOf(savedBrand) }
    var hostIpInput by remember { mutableStateOf("") }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth(0.92f)
                .clip(RoundedCornerShape(24.dp))
                .background(CockpitColors.DarkSurface)
                .border(1.5.dp, CockpitColors.BorderSubtle, RoundedCornerShape(24.dp))
                .verticalScroll(rememberScrollState())
                .padding(20.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            // Header
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Icon(Icons.Default.Groups, contentDescription = null, tint = CockpitColors.NeonCyan)
                    Text(
                        text = "GROUP RIDE & INTERCOM",
                        color = CockpitColors.TextBright,
                        fontSize = 16.sp,
                        fontWeight = FontWeight.Black,
                        fontFamily = FontFamily.Monospace
                    )
                }
                IconButton(onClick = onDismiss, modifier = Modifier.size(32.dp)) {
                    Icon(Icons.Default.Close, contentDescription = "Close", tint = CockpitColors.TextBright)
                }
            }

            // Rider Identity
            OutlinedTextField(
                value = riderName,
                onValueChange = { riderName = it },
                label = { Text("Your Rider Name") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth(),
                colors = OutlinedTextFieldDefaults.colors(
                    focusedTextColor = CockpitColors.TextBright,
                    unfocusedTextColor = CockpitColors.TextBright,
                    focusedBorderColor = CockpitColors.NeonCyan,
                    unfocusedBorderColor = CockpitColors.BorderSubtle,
                    focusedLabelColor = CockpitColors.NeonCyan,
                    unfocusedLabelColor = CockpitColors.TextDim
                )
            )

            // Intercom Brand Picker
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "INTERCOM BRAND",
                    color = CockpitColors.TextDim,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Bold,
                    fontFamily = FontFamily.Monospace
                )
                InfoTipButton(
                    title = "INTERCOM BRAND",
                    description = "Select your helmet intercom so NotiMirror picks the best audio channel automatically:\n\n• Sena & Cardo: Uses A2DP Media (mixes cleanly with music & mesh).\n• Edyell C6: Uses HFP/SCO Call channel so voice alerts always break through."
                )
            }
            val brands = listOf("Cardo", "Sena", "Edyell C6", "Earbuds / Other")
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                brands.forEach { brand ->
                    val selected = intercomBrand == brand
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(10.dp))
                            .background(if (selected) CockpitColors.NeonCyan else CockpitColors.DarkElevated)
                            .clickable {
                                intercomBrand = brand
                                when (brand) {
                                    "Cardo", "Sena" -> bridgeManager.setAudioRouteMode(AudioRouteMode.AUTO_A2DP)
                                    "Edyell C6" -> bridgeManager.setAudioRouteMode(AudioRouteMode.FORCE_HFP_SCO)
                                }
                            }
                            .padding(horizontal = 12.dp, vertical = 7.dp)
                    ) {
                        Text(
                            text = brand,
                            color = if (selected) CockpitColors.PureBlack else CockpitColors.TextMuted,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Bold
                        )
                    }
                }
            }

            // Audio Route Mode (A2DP vs HFP/SCO)
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Icon(Icons.Default.HeadsetMic, contentDescription = null, tint = CockpitColors.NeonYellow, modifier = Modifier.size(16.dp))
                    Text(
                        text = "HEADSET AUDIO ROUTE",
                        color = CockpitColors.TextDim,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Bold,
                        fontFamily = FontFamily.Monospace
                    )
                }
                InfoTipButton(
                    title = "WHICH AUDIO ROUTE TO PICK?",
                    description = "• A2DP Media (Best for Sena & Cardo): Plays crystal-clear voice alerts and lowers your music volume smoothly while someone speaks.\n\n• HFP / SCO Call (Best for Edyell C6): Forces voice through the phone-call Bluetooth channel so single-channel headsets don't mute incoming alerts."
                )
            }
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                val isA2dp = audioRouteMode == AudioRouteMode.AUTO_A2DP
                val recommendA2dp = intercomBrand == "Cardo" || intercomBrand == "Sena"
                val recommendSco = intercomBrand == "Edyell C6"
                RouteModeChip(
                    title = if (recommendA2dp) "A2DP Media ★" else "A2DP Media",
                    subtitle = "Sena / Cardo (Recommended)",
                    selected = isA2dp,
                    modifier = Modifier.weight(1f),
                    onClick = { bridgeManager.setAudioRouteMode(AudioRouteMode.AUTO_A2DP) }
                )
                RouteModeChip(
                    title = if (recommendSco) "HFP / SCO Call ★" else "HFP / SCO Call",
                    subtitle = "Edyell C6 / Single-Ch",
                    selected = !isA2dp,
                    modifier = Modifier.weight(1f),
                    onClick = { bridgeManager.setAudioRouteMode(AudioRouteMode.FORCE_HFP_SCO) }
                )
            }

            // Hands-Free VOX & Bluetooth Helmet Mic Settings
            val isVoxEnabled by bridgeManager.isVoxEnabled.collectAsState()
            val voxThreshold by bridgeManager.voxThresholdRms.collectAsState()
            val useBtMic by bridgeManager.useBluetoothMic.collectAsState()

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "HANDS-FREE VOX & HELMET MIC",
                    color = CockpitColors.TextDim,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Bold,
                    fontFamily = FontFamily.Monospace
                )
                InfoTipButton(
                    title = "HANDS-FREE VOX & WIND FILTER",
                    description = "• VOX Hands-Free lets you talk without touching the phone at all—just speak and it auto-sends after 1.2s of silence.\n\n• Highway Wind Filter (LOW sensitivity) ignores wind roar and only triggers when you speak clearly.\n\n• BT Helmet Mic (SCO) records from inside your helmet/earbuds instead of the windy handlebar phone."
                )
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .clip(RoundedCornerShape(10.dp))
                        .background(if (isVoxEnabled) CockpitColors.SignalGreen else CockpitColors.DarkElevated)
                        .clickable { bridgeManager.setVoxEnabled(!isVoxEnabled) }
                        .padding(vertical = 9.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = if (isVoxEnabled) "VOX: ON" else "VOX: OFF",
                        color = if (isVoxEnabled) CockpitColors.PureBlack else CockpitColors.TextBright,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Black
                    )
                }

                Box(
                    modifier = Modifier
                        .weight(1f)
                        .clip(RoundedCornerShape(10.dp))
                        .background(if (useBtMic) CockpitColors.NeonCyan else CockpitColors.DarkElevated)
                        .clickable { bridgeManager.setUseBluetoothMic(!useBtMic) }
                        .padding(vertical = 9.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = if (useBtMic) "BT MIC: ON" else "PHONE MIC",
                        color = if (useBtMic) CockpitColors.PureBlack else CockpitColors.TextMuted,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Black
                    )
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                listOf(
                    "HIGH (Quiet)" to 1000,
                    "MED (City)" to 1800,
                    "LOW (Highway)" to 2800
                ).forEach { (label, rms) ->
                    val selected = voxThreshold == rms
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .clip(RoundedCornerShape(8.dp))
                            .background(if (selected) CockpitColors.NeonYellow else CockpitColors.DarkElevated)
                            .clickable { bridgeManager.setVoxThreshold(rms) }
                            .padding(vertical = 7.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = label,
                            color = if (selected) CockpitColors.PureBlack else CockpitColors.TextMuted,
                            fontSize = 10.sp,
                            fontWeight = FontWeight.Bold
                        )
                    }
                }
            }

            // BLE Multi-Hop Range Extender Card
            val isMeshEnabled by bridgeManager.isMeshExtenderEnabled.collectAsState()
            val isMeshActive by bridgeManager.bleMeshExtender.isMeshActive.collectAsState()
            val relayedCount by bridgeManager.bleMeshExtender.relayedCount.collectAsState()

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(12.dp))
                    .background(CockpitColors.DarkElevated)
                    .border(
                        1.dp,
                        if (isMeshActive) CockpitColors.SignalGreen else CockpitColors.BorderSubtle,
                        RoundedCornerShape(12.dp)
                    )
                    .clickable { bridgeManager.setMeshExtenderEnabled(!isMeshEnabled) }
                    .padding(horizontal = 12.dp, vertical = 10.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = if (isMeshEnabled) "RANGE EXTENDER MESH: ON" else "RANGE EXTENDER MESH: OFF",
                        color = if (isMeshActive) CockpitColors.SignalGreen else CockpitColors.TextBright,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Black,
                        fontFamily = FontFamily.Monospace
                    )
                    Text(
                        text = "Multi-hop BLE relay (6 hops • Relayed: $relayedCount)",
                        color = CockpitColors.TextDim,
                        fontSize = 10.sp
                    )
                }
                InfoTipButton(
                    title = "OFFLINE RANGE EXTENDER MESH",
                    description = "Zero-SIM Multi-Hop Relay for long convoys:\n\nEvery phone running NotiMirror automatically acts as a Bluetooth Low Energy repeater—hopping FUEL, STOP, HAZARD, and ALL OK alerts up to 6 bikes down the road even with zero cell signal and outside Wi-Fi range!"
                )
            }

            // Active Group Status or Host/Join Controls
            if (groupStatus != GroupStatus.IDLE) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(16.dp))
                        .background(CockpitColors.DarkElevated)
                        .border(1.dp, CockpitColors.SignalGreen, RoundedCornerShape(16.dp))
                        .padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Text(
                        text = when (groupStatus) {
                            GroupStatus.HOSTING -> "HOSTING GROUP • IP: ${localIp ?: "Hotspot"}"
                            GroupStatus.CONNECTED -> "CONNECTED TO GROUP"
                            GroupStatus.CONNECTING -> "CONNECTING TO GROUP..."
                            GroupStatus.IDLE -> ""
                        },
                        color = CockpitColors.SignalGreen,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Black,
                        fontFamily = FontFamily.Monospace
                    )
                    Text(
                        text = "Riders in Pack (${members.size}):",
                        color = CockpitColors.TextMuted,
                        fontSize = 12.sp
                    )
                    members.forEach { member ->
                        Text(
                            text = "• ${member.riderName} [${member.intercomBrand}]",
                            color = CockpitColors.TextBright,
                            fontSize = 13.sp,
                            fontWeight = FontWeight.SemiBold
                        )
                    }

                    if (groupStatus == GroupStatus.HOSTING && localIp != null) {
                        val webUrl = "http://$localIp:${WebIntercomServer.HTTP_PORT}"
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(12.dp))
                                .background(CockpitColors.DarkSurface)
                                .border(1.dp, CockpitColors.NeonCyan, RoundedCornerShape(12.dp))
                                .padding(12.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Text(
                                text = "IPHONE / SAFARI JOIN (NO INSTALL)",
                                color = CockpitColors.NeonCyan,
                                fontSize = 11.sp,
                                fontWeight = FontWeight.Black,
                                fontFamily = FontFamily.Monospace
                            )
                            QrCodeImage(content = webUrl, size = 140.dp)
                            Text(
                                text = webUrl,
                                color = CockpitColors.NeonYellow,
                                fontSize = 12.sp,
                                fontWeight = FontWeight.Bold,
                                fontFamily = FontFamily.Monospace
                            )
                            Text(
                                text = "iPhone riders: connect to this Hotspot & scan with Camera",
                                color = CockpitColors.TextDim,
                                fontSize = 11.sp
                            )
                        }
                    }
                    Button(
                        onClick = {
                            bridgeManager.setVoxEnabled(false)
                            bridgeManager.groupRideManager.stopGroup()
                        },
                        colors = ButtonDefaults.buttonColors(containerColor = CockpitColors.HazardRed, contentColor = CockpitColors.PureBlack),
                        shape = RoundedCornerShape(10.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text("Leave Group", fontWeight = FontWeight.Bold)
                    }
                }
            } else {
                // Host Group Button
                Button(
                    onClick = {
                        bridgeManager.setRiderIdentity(riderName, intercomBrand)
                        bridgeManager.groupRideManager.startHosting(riderName, intercomBrand)
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = CockpitColors.NeonCyan, contentColor = CockpitColors.PureBlack),
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Icon(Icons.Default.Wifi, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(modifier = Modifier.size(8.dp))
                    Text("Host Group (Turn On Hotspot)", fontWeight = FontWeight.Bold)
                }

                // Join Group Section
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "OR JOIN A RIDER'S HOTSPOT",
                        color = CockpitColors.TextDim,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Bold,
                        fontFamily = FontFamily.Monospace
                    )
                    Row(
                        modifier = Modifier
                            .clip(RoundedCornerShape(8.dp))
                            .background(CockpitColors.DarkElevated)
                            .clickable { bridgeManager.groupRideManager.scanForHosts() }
                            .padding(horizontal = 8.dp, vertical = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Icon(Icons.Default.Refresh, contentDescription = null, tint = CockpitColors.NeonCyan, modifier = Modifier.size(14.dp))
                        Text("Scan", color = CockpitColors.NeonCyan, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                    }
                }

                discoveredHosts.forEach { host ->
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(12.dp))
                            .background(CockpitColors.DarkElevated)
                            .clickable {
                                bridgeManager.setRiderIdentity(riderName, intercomBrand)
                                bridgeManager.groupRideManager.joinGroup(host.ipAddress, riderName, intercomBrand)
                            }
                            .padding(12.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(host.riderName, color = CockpitColors.TextBright, fontWeight = FontWeight.Bold, fontSize = 14.sp)
                        Text("Tap to Join (${host.ipAddress})", color = CockpitColors.NeonCyan, fontSize = 12.sp)
                    }
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    OutlinedTextField(
                        value = hostIpInput,
                        onValueChange = { hostIpInput = it },
                        placeholder = { Text("Host IP (e.g. 192.168.43.1)", fontSize = 12.sp) },
                        singleLine = true,
                        modifier = Modifier.weight(1f),
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedTextColor = CockpitColors.TextBright,
                            unfocusedTextColor = CockpitColors.TextBright,
                            focusedBorderColor = CockpitColors.NeonCyan,
                            unfocusedBorderColor = CockpitColors.BorderSubtle
                        )
                    )
                    Button(
                        onClick = {
                            if (hostIpInput.isNotBlank()) {
                                bridgeManager.setRiderIdentity(riderName, intercomBrand)
                                bridgeManager.groupRideManager.joinGroup(hostIpInput, riderName, intercomBrand)
                            }
                        },
                        enabled = hostIpInput.isNotBlank(),
                        colors = ButtonDefaults.buttonColors(containerColor = CockpitColors.SignalGreen, contentColor = CockpitColors.PureBlack),
                        shape = RoundedCornerShape(10.dp),
                        modifier = Modifier.height(52.dp)
                    ) {
                        Text("Join", fontWeight = FontWeight.Bold)
                    }
                }
            }
        }
    }
}

@Composable
private fun RouteModeChip(
    title: String,
    subtitle: String,
    selected: Boolean,
    modifier: Modifier = Modifier,
    onClick: () -> Unit
) {
    Column(
        modifier = modifier
            .clip(RoundedCornerShape(12.dp))
            .background(if (selected) CockpitColors.DarkElevated else CockpitColors.PureBlack)
            .border(1.5.dp, if (selected) CockpitColors.NeonYellow else CockpitColors.BorderSubtle, RoundedCornerShape(12.dp))
            .clickable { onClick() }
            .padding(10.dp)
    ) {
        Text(
            text = title,
            color = if (selected) CockpitColors.NeonYellow else CockpitColors.TextBright,
            fontSize = 12.sp,
            fontWeight = FontWeight.Bold
        )
        Text(
            text = subtitle,
            color = CockpitColors.TextDim,
            fontSize = 10.sp
        )
    }
}
