package com.notimirror.app.ui.settings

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
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.SwapHoriz
import androidx.compose.material.icons.filled.SystemUpdate
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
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
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.notimirror.app.BuildConfig
import com.notimirror.app.data.BridgeManager
import com.notimirror.app.model.DeviceRole
import com.notimirror.app.ui.components.InfoTipButton
import com.notimirror.app.ui.theme.CockpitColors
import com.notimirror.app.update.UpdateState

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun SettingsScreen(
    bridgeManager: BridgeManager,
    onBack: () -> Unit,
    onChangeRole: () -> Unit
) {
    val currentRole by bridgeManager.deviceRole.collectAsState()
    val savedName by bridgeManager.riderName.collectAsState()
    val savedBrand by bridgeManager.intercomBrand.collectAsState()
    val isTtsEnabled by bridgeManager.isTtsEnabled.collectAsState()
    val autoDetectRide by bridgeManager.autoDetectRide.collectAsState()
    val isVoxEnabled by bridgeManager.isVoxEnabled.collectAsState()
    val useBtMic by bridgeManager.useBluetoothMic.collectAsState()
    val isMeshEnabled by bridgeManager.isMeshExtenderEnabled.collectAsState()

    val repo by bridgeManager.appUpdater.githubRepo.collectAsState()
    val updateState by bridgeManager.appUpdater.updateState.collectAsState()

    var nameInput by remember(savedName) { mutableStateOf(savedName) }
    var repoInput by remember(repo) { mutableStateOf(repo) }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(CockpitColors.PureBlack)
            .safeDrawingPadding()
            .verticalScroll(rememberScrollState())
            .padding(20.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        // Top Header
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            IconButton(
                onClick = onBack,
                modifier = Modifier
                    .size(38.dp)
                    .clip(RoundedCornerShape(10.dp))
                    .background(CockpitColors.DarkSurface)
            ) {
                Icon(
                    imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                    contentDescription = "Back",
                    tint = CockpitColors.TextBright
                )
            }
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = "SETTINGS & UPDATES",
                    color = CockpitColors.TextBright,
                    fontSize = 20.sp,
                    fontWeight = FontWeight.Black,
                    fontFamily = FontFamily.Monospace
                )
                Text(
                    text = "App updates, rider profile & preferences",
                    color = CockpitColors.TextDim,
                    fontSize = 12.sp
                )
            }
        }

        // 1. OTA App Updates Card (Right at the top!)
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(20.dp))
                .background(CockpitColors.DarkSurface)
                .border(1.5.dp, CockpitColors.NeonCyan, RoundedCornerShape(20.dp))
                .padding(18.dp),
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
                    Icon(Icons.Default.SystemUpdate, contentDescription = null, tint = CockpitColors.NeonCyan, modifier = Modifier.size(18.dp))
                    Text(
                        text = "APP UPDATES (OTA)",
                        color = CockpitColors.NeonCyan,
                        fontSize = 13.sp,
                        fontWeight = FontWeight.Black,
                        fontFamily = FontFamily.Monospace
                    )
                }
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Text(
                        text = "v${BuildConfig.VERSION_NAME} (#${BuildConfig.VERSION_CODE})",
                        color = CockpitColors.TextMuted,
                        fontSize = 11.sp,
                        fontFamily = FontFamily.Monospace
                    )
                    InfoTipButton(
                        title = "HOW TO UPDATE OVER THE AIR",
                        description = "1. Connect this phone to Wi-Fi or mobile data.\n2. Tap 'Check for Updates on GitHub'.\n3. If a newer version is found, tap 'Download & Install'.\n4. First time only: Android will ask you to allow 'Install unknown apps' for NotiMirror—toggle it ON, go back, and tap Install."
                    )
                }
            }

            OutlinedTextField(
                value = repoInput,
                onValueChange = {
                    repoInput = it
                    bridgeManager.appUpdater.setGithubRepo(it)
                },
                label = { Text("GitHub Repo (owner/repo)") },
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

            when (val state = updateState) {
                is UpdateState.Idle -> Unit
                is UpdateState.Checking -> {
                    Text("Checking GitHub releases...", color = CockpitColors.NeonCyan, fontSize = 12.sp)
                }
                is UpdateState.UpToDate -> {
                    Text("You are on the latest build.", color = CockpitColors.SignalGreen, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                }
                is UpdateState.Available -> {
                    Text(
                        text = "New build available: ${state.versionTag}",
                        color = CockpitColors.NeonYellow,
                        fontSize = 13.sp,
                        fontWeight = FontWeight.Bold
                    )
                    Button(
                        onClick = { bridgeManager.appUpdater.downloadAndInstall(state.downloadUrl) },
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(10.dp),
                        colors = ButtonDefaults.buttonColors(containerColor = CockpitColors.SignalGreen, contentColor = CockpitColors.PureBlack)
                    ) {
                        Text("Download & Install ${state.versionTag}", fontWeight = FontWeight.Black)
                    }
                }
                is UpdateState.Downloading -> {
                    Text("Downloading update: ${state.progressPercent}%", color = CockpitColors.NeonCyan, fontSize = 12.sp)
                    LinearProgressIndicator(
                        progress = { state.progressPercent / 100f },
                        modifier = Modifier.fillMaxWidth().height(6.dp).clip(RoundedCornerShape(3.dp)),
                        color = CockpitColors.NeonCyan,
                        trackColor = CockpitColors.DarkElevated
                    )
                }
                is UpdateState.ReadyToInstall -> {
                    Button(
                        onClick = { bridgeManager.appUpdater.launchInstaller(state.apkFile) },
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(10.dp),
                        colors = ButtonDefaults.buttonColors(containerColor = CockpitColors.SignalGreen, contentColor = CockpitColors.PureBlack)
                    ) {
                        Text("Install Downloaded APK", fontWeight = FontWeight.Black)
                    }
                }
                is UpdateState.Error -> {
                    Text(state.message, color = CockpitColors.HazardRed, fontSize = 12.sp)
                }
            }

            Button(
                onClick = { bridgeManager.appUpdater.checkForUpdates() },
                enabled = updateState !is UpdateState.Checking && updateState !is UpdateState.Downloading,
                modifier = Modifier.fillMaxWidth().height(46.dp),
                shape = RoundedCornerShape(12.dp),
                colors = ButtonDefaults.buttonColors(containerColor = CockpitColors.NeonCyan, contentColor = CockpitColors.PureBlack)
            ) {
                Text("Check for Updates on GitHub", fontWeight = FontWeight.Black)
            }
        }

        // 2. Phone Role Card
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
                text = "PHONE ROLE",
                color = CockpitColors.TextDim,
                fontSize = 11.sp,
                fontWeight = FontWeight.Bold,
                fontFamily = FontFamily.Monospace
            )
            Text(
                text = when (currentRole) {
                    DeviceRole.RECEIVER -> "🏍️ Bike Cockpit Display (2-Phone)"
                    DeviceRole.SENDER -> "📱 Main Pocket Phone (Sender)"
                    DeviceRole.SOLO -> "🧭 Single Phone Mode (SOLO)"
                    DeviceRole.UNSET -> "Not selected"
                },
                color = CockpitColors.TextBright,
                fontSize = 15.sp,
                fontWeight = FontWeight.Bold
            )
            Button(
                onClick = onChangeRole,
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(10.dp),
                colors = ButtonDefaults.buttonColors(containerColor = CockpitColors.DarkElevated, contentColor = CockpitColors.NeonYellow)
            ) {
                Icon(Icons.Default.SwapHoriz, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(modifier = Modifier.size(6.dp))
                Text("Switch Phone Role / Re-Pair", fontWeight = FontWeight.Bold)
            }
        }

        // 3. Rider Profile Card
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
                text = "RIDER PROFILE",
                color = CockpitColors.TextDim,
                fontSize = 11.sp,
                fontWeight = FontWeight.Bold,
                fontFamily = FontFamily.Monospace
            )
            OutlinedTextField(
                value = nameInput,
                onValueChange = {
                    nameInput = it
                    if (it.isNotBlank()) bridgeManager.setRiderIdentity(it, savedBrand)
                },
                label = { Text("Rider Name") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth(),
                colors = OutlinedTextFieldDefaults.colors(
                    focusedTextColor = CockpitColors.TextBright,
                    unfocusedTextColor = CockpitColors.TextBright,
                    focusedBorderColor = CockpitColors.NeonCyan,
                    unfocusedBorderColor = CockpitColors.BorderSubtle
                )
            )
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                listOf("Cardo", "Sena", "Edyell C6", "Earbuds / Other").forEach { brand ->
                    val selected = savedBrand == brand
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(10.dp))
                            .background(if (selected) CockpitColors.NeonCyan else CockpitColors.DarkElevated)
                            .clickable { bridgeManager.setRiderIdentity(nameInput, brand) }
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
        }

        // 4. Cockpit & Intercom Preferences
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(20.dp))
                .background(CockpitColors.DarkSurface)
                .border(1.dp, CockpitColors.BorderSubtle, RoundedCornerShape(20.dp))
                .padding(18.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Text(
                text = "COCKPIT & AUDIO PREFERENCES",
                color = CockpitColors.TextDim,
                fontSize = 11.sp,
                fontWeight = FontWeight.Bold,
                fontFamily = FontFamily.Monospace
            )

            SettingSwitchRow(
                label = "Speak Notifications (TTS)",
                checked = isTtsEnabled,
                onCheckedChange = { bridgeManager.setTtsEnabled(it) }
            )
            SettingSwitchRow(
                label = "Auto-Detect Ride Timer",
                checked = autoDetectRide,
                onCheckedChange = { bridgeManager.setAutoDetectRide(it) }
            )
            SettingSwitchRow(
                label = "Hands-Free VOX Intercom",
                checked = isVoxEnabled,
                onCheckedChange = { bridgeManager.setVoxEnabled(it) }
            )
            SettingSwitchRow(
                label = "Use Helmet BT Mic (SCO)",
                checked = useBtMic,
                onCheckedChange = { bridgeManager.setUseBluetoothMic(it) }
            )
            SettingSwitchRow(
                label = "6-Hop BLE Range Extender",
                checked = isMeshEnabled,
                onCheckedChange = { bridgeManager.setMeshExtenderEnabled(it) }
            )
        }
    }
}

@Composable
private fun SettingSwitchRow(
    label: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = label,
            color = CockpitColors.TextBright,
            fontSize = 14.sp,
            fontWeight = FontWeight.Medium
        )
        Switch(
            checked = checked,
            onCheckedChange = onCheckedChange,
            colors = SwitchDefaults.colors(
                checkedThumbColor = CockpitColors.PureBlack,
                checkedTrackColor = CockpitColors.NeonCyan,
                uncheckedThumbColor = CockpitColors.TextMuted,
                uncheckedTrackColor = CockpitColors.DarkElevated
            )
        )
    }
}
