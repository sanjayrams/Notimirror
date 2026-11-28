package com.notimirror.app.ui.setup

import android.annotation.SuppressLint
import android.Manifest
import android.bluetooth.BluetoothAdapter
import android.bluetooth.BluetoothDevice
import android.content.Intent
import android.content.pm.PackageManager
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
import androidx.compose.material.icons.filled.Bluetooth
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.DirectionsBike
import androidx.compose.material.icons.filled.DirectionsCar
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.PhoneAndroid
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.RadioButton
import androidx.compose.material3.RadioButtonDefaults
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
import androidx.core.content.ContextCompat
import com.notimirror.app.BuildConfig
import com.notimirror.app.data.BridgeManager
import com.notimirror.app.model.DeviceRole
import com.notimirror.app.service.BluetoothBridgeService
import com.notimirror.app.ui.components.InfoTipButton
import com.notimirror.app.ui.components.TutorialButton
import com.notimirror.app.ui.components.TutorialDialog
import com.notimirror.app.ui.theme.CockpitColors
import com.notimirror.app.update.UpdateState

@SuppressLint("MissingPermission")
@Composable
fun RoleSelectionScreen(
    bridgeManager: BridgeManager,
    onRoleConfirmed: () -> Unit
) {
    val context = LocalContext.current
    val currentRole by bridgeManager.deviceRole.collectAsState()
    val targetBtAddress by bridgeManager.targetBtAddress.collectAsState()
    var hasBluetoothPermission by remember {
        mutableStateOf(hasBluetoothConnectPermission(context))
    }
    var isBluetoothEnabled by remember {
        mutableStateOf(hasBluetoothPermission && bridgeManager.bluetoothController.isBluetoothEnabled)
    }
    var setupMessage by remember { mutableStateOf<String?>(null) }

    var selectedRole by remember { mutableStateOf(currentRole) }
    val pairedDeviceItems by bridgeManager.bluetoothController.pairedDeviceItems.collectAsState()
    val isScanning by bridgeManager.bluetoothController.isScanning.collectAsState()
    var showOtherDevices by remember { mutableStateOf(false) }

    val bluetoothPermissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        hasBluetoothPermission = granted || hasBluetoothConnectPermission(context)
        if (hasBluetoothPermission) {
            bridgeManager.bluetoothController.scanActiveSenders()
            setupMessage = null
        } else {
            setupMessage = "Bluetooth permission is needed to connect the two phones."
        }
    }
    val enableBluetoothLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) {
        isBluetoothEnabled = bridgeManager.bluetoothController.isBluetoothEnabled
        setupMessage = if (isBluetoothEnabled) null else "Turn on Bluetooth to continue."
    }

    LaunchedEffect(hasBluetoothPermission, selectedRole) {
        if (hasBluetoothPermission) {
            isBluetoothEnabled = bridgeManager.bluetoothController.isBluetoothEnabled
            if (isBluetoothEnabled && selectedRole == DeviceRole.RECEIVER) {
                bridgeManager.bluetoothController.scanActiveSenders()
            }
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(CockpitColors.PureBlack)
            .verticalScroll(rememberScrollState())
            .padding(20.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        var showTutorial by remember { mutableStateOf(false) }
        if (showTutorial) {
            TutorialDialog(onDismiss = { showTutorial = false })
        }

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = "SELECT PHONE ROLE",
                color = CockpitColors.TextBright,
                fontSize = 24.sp,
                fontWeight = FontWeight.Black,
                fontFamily = FontFamily.Monospace,
                letterSpacing = 1.sp
            )
            Row(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                TutorialButton(onClick = { showTutorial = true })
                InfoTipButton(
                    title = "HOW THE TWO PHONES WORK",
                    description = "• Main Pocket Phone: Stays safely in your jacket, reads calls, WhatsApp & Spotify, and sends them over offline Bluetooth.\n\n• Bike Cockpit Display: Mounts on your handlebars, shows large glanceable alerts, music controls, and group intercom beacons."
                )
            }
        }
        Text(
            text = "Select what this phone will be doing during your ride:",
            color = CockpitColors.TextDim,
            fontSize = 14.sp
        )

        when {
            !bridgeManager.bluetoothController.isBluetoothSupported -> {
                Text("This phone does not support Bluetooth.", color = CockpitColors.HazardRed, fontSize = 13.sp)
            }
            !hasBluetoothPermission -> {
                Button(onClick = {
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                        bluetoothPermissionLauncher.launch(Manifest.permission.BLUETOOTH_CONNECT)
                    } else {
                        setupMessage = "Bluetooth permission is missing. Check this app's permissions in Android Settings."
                    }
                }) {
                    Text("GRANT BLUETOOTH ACCESS")
                }
            }
            !isBluetoothEnabled -> {
                Button(onClick = {
                    enableBluetoothLauncher.launch(Intent(BluetoothAdapter.ACTION_REQUEST_ENABLE))
                }) {
                    Text("TURN ON BLUETOOTH")
                }
            }
        }
        setupMessage?.let { message ->
            Text(text = message, color = CockpitColors.HazardRed, fontSize = 13.sp)
        }

        // Option 1: Bike Cockpit (Receiver)
        RoleCard(
            title = "🏍️ Bike Cockpit Display",
            subtitle = "Mounted on handlebars. Shows alerts from your primary phone. Android Auto connects separately for navigation and call controls.",
            isSelected = selectedRole == DeviceRole.RECEIVER,
            accentColor = CockpitColors.NeonCyan,
            onClick = { selectedRole = DeviceRole.RECEIVER }
        )

        // Option 2: Pocket Phone (Sender)
        RoleCard(
            title = "📱 Main Pocket Phone",
            subtitle = "Stays in your jacket or backpack. Listens for incoming calls, WhatsApp, messages and mirrors them via Bluetooth.",
            isSelected = selectedRole == DeviceRole.SENDER,
            accentColor = CockpitColors.NeonYellow,
            onClick = { selectedRole = DeviceRole.SENDER }
        )

        // Option 3: Single Phone Mode (Solo / Group Rider with 1 phone)
        RoleCard(
            title = "🧭 Single Phone Mode (1-Phone Rider)",
            subtitle = "Only using 1 phone? Get the full Cockpit HUD, Auto Dashboard, music controls, and Group Intercom (Cardo/Sena/Edyell) without a second phone.",
            isSelected = selectedRole == DeviceRole.SOLO,
            accentColor = CockpitColors.SignalGreen,
            onClick = { selectedRole = DeviceRole.SOLO }
        )

        // If Bike Cockpit is chosen, show Paired Bluetooth Devices list to connect to Pocket Phone
        AnimatedVisibility(visible = selectedRole == DeviceRole.RECEIVER) {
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
                        text = if (isScanning) "SCANNING ACTIVE SENDERS..." else "SELECT POCKET PHONE",
                        color = CockpitColors.NeonCyan,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Bold,
                        fontFamily = FontFamily.Monospace,
                        letterSpacing = 1.sp
                    )

                    IconButton(
                        onClick = {
                            if (hasBluetoothPermission) {
                                bridgeManager.bluetoothController.scanActiveSenders()
                            }
                        },
                        modifier = Modifier.size(28.dp)
                    ) {
                        Icon(Icons.Default.Refresh, contentDescription = "Scan Active Senders", tint = CockpitColors.TextBright)
                    }
                }

                if (!hasBluetoothPermission || !isBluetoothEnabled || !bridgeManager.bluetoothController.isBluetoothSupported) {
                    // The readiness guidance above explains what is needed before device discovery.
                } else {
                    val phoneDevices = pairedDeviceItems.filter { it.isNotiMirrorActive || it.isPhone }
                    val otherDevices = pairedDeviceItems.filter { !it.isNotiMirrorActive && !it.isPhone }

                    if (phoneDevices.isEmpty() && otherDevices.isEmpty()) {
                        Text(
                            text = "No paired phones found. Pair your Main Phone & Bike Phone in Bluetooth Settings first, then tap Refresh.",
                            color = CockpitColors.TextDim,
                            fontSize = 13.sp
                        )
                    } else {
                        if (phoneDevices.isEmpty()) {
                            Text(
                                text = "No paired phones detected. If your Main Phone is paired, tap \"Show other saved BT devices\" below or pair it in Bluetooth Settings.",
                                color = CockpitColors.TextDim,
                                fontSize = 12.sp
                            )
                        } else {
                            phoneDevices.forEach { device ->
                                BluetoothDeviceRow(
                                    device = device,
                                    isSelected = targetBtAddress == device.address,
                                    onClick = { bridgeManager.setTargetBtAddress(device.address) }
                                )
                            }
                        }

                        if (otherDevices.isNotEmpty()) {
                            Text(
                                text = if (showOtherDevices) "Hide other saved BT devices (${otherDevices.size})" else "Show other saved BT devices (${otherDevices.size})",
                                color = CockpitColors.NeonCyan,
                                fontSize = 12.sp,
                                fontWeight = FontWeight.Bold,
                                modifier = Modifier
                                    .clip(RoundedCornerShape(8.dp))
                                    .clickable { showOtherDevices = !showOtherDevices }
                                    .padding(vertical = 4.dp)
                            )
                            AnimatedVisibility(visible = showOtherDevices) {
                                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                    otherDevices.forEach { device ->
                                        BluetoothDeviceRow(
                                            device = device,
                                            isSelected = targetBtAddress == device.address,
                                            onClick = { bridgeManager.setTargetBtAddress(device.address) }
                                        )
                                    }
                                }
                            }
                        }
                    }

                    // Quick button to open Android Bluetooth Settings if phones aren't paired yet
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(10.dp))
                            .background(CockpitColors.DarkElevated)
                            .clickable {
                                context.startActivity(
                                    Intent(Settings.ACTION_BLUETOOTH_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                                )
                            }
                            .padding(vertical = 10.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = "PAIR NEW PHONE IN BLUETOOTH SETTINGS",
                            color = CockpitColors.NeonYellow,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Bold,
                            fontFamily = FontFamily.Monospace
                        )
                    }
                }
            }
        }

        Spacer(modifier = Modifier.height(10.dp))

        // Confirm Button
        Button(
            onClick = {
                if (selectedRole != DeviceRole.UNSET) {
                    bridgeManager.setRole(selectedRole)
                    if (selectedRole == DeviceRole.RECEIVER) {
                        targetBtAddress?.let { address ->
                            BluetoothBridgeService.startReceiver(context, address)
                        }
                    } else if (selectedRole == DeviceRole.SENDER) {
                        BluetoothBridgeService.startSender(context)
                    } else if (selectedRole == DeviceRole.SOLO) {
                        BluetoothBridgeService.stop(context)
                    }
                    onRoleConfirmed()
                }
            },
            enabled = selectedRole != DeviceRole.UNSET &&
                    (selectedRole == DeviceRole.SOLO ||
                        (hasBluetoothPermission && bridgeManager.bluetoothController.isBluetoothSupported && isBluetoothEnabled &&
                            (selectedRole != DeviceRole.RECEIVER || targetBtAddress != null))),
            modifier = Modifier
                .fillMaxWidth()
                .height(52.dp),
            shape = RoundedCornerShape(14.dp),
            colors = ButtonDefaults.buttonColors(
                containerColor = CockpitColors.NeonCyan,
                contentColor = CockpitColors.PureBlack,
                disabledContainerColor = CockpitColors.DarkElevated,
                disabledContentColor = CockpitColors.TextDim
            )
        ) {
            Text(
                text = when {
                    selectedRole == DeviceRole.RECEIVER && targetBtAddress == null -> "SELECT THE PRIMARY PHONE FIRST"
                    selectedRole == DeviceRole.RECEIVER || selectedRole == DeviceRole.SOLO -> "CONTINUE TO COCKPIT HUD"
                    selectedRole == DeviceRole.SENDER -> "CONTINUE TO SENDER DASHBOARD"
                    else -> "SELECT A PHONE ROLE"
                },
                fontSize = 15.sp,
                fontWeight = FontWeight.Black,
                letterSpacing = 1.sp
            )
        }

        // GitHub OTA Update Card
        AppUpdateCard(bridgeManager = bridgeManager)
    }
}

@Composable
private fun AppUpdateCard(bridgeManager: BridgeManager) {
    val repo by bridgeManager.appUpdater.githubRepo.collectAsState()
    val updateState by bridgeManager.appUpdater.updateState.collectAsState()
    var repoInput by remember(repo) { mutableStateOf(repo) }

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
            Text(
                text = "GIT AUTO-UPDATES",
                color = CockpitColors.TextBright,
                fontSize = 12.sp,
                fontWeight = FontWeight.Bold,
                fontFamily = FontFamily.Monospace,
                letterSpacing = 1.sp
            )
            Text(
                text = "v${BuildConfig.VERSION_NAME} (#${BuildConfig.VERSION_CODE})",
                color = CockpitColors.TextDim,
                fontSize = 11.sp,
                fontFamily = FontFamily.Monospace
            )
        }

        androidx.compose.material3.OutlinedTextField(
            value = repoInput,
            onValueChange = {
                repoInput = it
                bridgeManager.appUpdater.setGithubRepo(it)
            },
            label = { Text("GitHub Repo (owner/repo)") },
            singleLine = true,
            modifier = Modifier.fillMaxWidth(),
            colors = androidx.compose.material3.OutlinedTextFieldDefaults.colors(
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
                    Text("Download & Install ${state.versionTag}", fontWeight = FontWeight.Bold)
                }
            }
            is UpdateState.Downloading -> {
                Text("Downloading update: ${state.progressPercent}%", color = CockpitColors.NeonCyan, fontSize = 12.sp)
                androidx.compose.material3.LinearProgressIndicator(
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
                    Text("Install Downloaded APK", fontWeight = FontWeight.Bold)
                }
            }
            is UpdateState.Error -> {
                Text(state.message, color = CockpitColors.HazardRed, fontSize = 12.sp)
            }
        }

        Button(
            onClick = { bridgeManager.appUpdater.checkForUpdates() },
            enabled = updateState !is UpdateState.Checking && updateState !is UpdateState.Downloading,
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(10.dp),
            colors = ButtonDefaults.buttonColors(containerColor = CockpitColors.DarkElevated, contentColor = CockpitColors.NeonCyan)
        ) {
            Text("Check for Updates on GitHub", fontWeight = FontWeight.Bold)
        }
    }
}

private fun hasBluetoothConnectPermission(context: android.content.Context): Boolean =
    Build.VERSION.SDK_INT < Build.VERSION_CODES.S ||
            ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.BLUETOOTH_CONNECT
            ) == PackageManager.PERMISSION_GRANTED

@Composable
private fun RoleCard(
    title: String,
    subtitle: String,
    isSelected: Boolean,
    accentColor: Color,
    onClick: () -> Unit
) {
    val borderColor by animateColorAsState(
        targetValue = if (isSelected) accentColor else CockpitColors.BorderSubtle,
        label = "BorderAnim"
    )

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(20.dp))
            .background(CockpitColors.DarkSurface)
            .border(2.dp, borderColor, RoundedCornerShape(20.dp))
            .clickable { onClick() }
            .padding(18.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = title,
                color = if (isSelected) accentColor else CockpitColors.TextBright,
                fontSize = 18.sp,
                fontWeight = FontWeight.Bold
            )
            RadioButton(
                selected = isSelected,
                onClick = onClick,
                colors = RadioButtonDefaults.colors(
                    selectedColor = accentColor,
                    unselectedColor = CockpitColors.TextDim
                )
            )
        }
        Text(
            text = subtitle,
            color = CockpitColors.TextMuted,
            fontSize = 13.sp,
            lineHeight = 18.sp
        )
    }
}

@Composable
private fun BluetoothDeviceRow(
    device: com.notimirror.app.bluetooth.BluetoothController.PairedDeviceItem,
    isSelected: Boolean,
    onClick: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .background(if (isSelected) CockpitColors.DarkElevated else Color.Transparent)
            .border(
                width = if (device.isNotiMirrorActive) 1.5.dp else 0.dp,
                color = if (device.isNotiMirrorActive) CockpitColors.SignalGreen else Color.Transparent,
                shape = RoundedCornerShape(12.dp)
            )
            .clickable { onClick() }
            .padding(horizontal = 12.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Icon(
            imageVector = if (device.isPhone) Icons.Default.PhoneAndroid else Icons.Default.Bluetooth,
            contentDescription = null,
            tint = when {
                device.isNotiMirrorActive -> CockpitColors.SignalGreen
                isSelected -> CockpitColors.NeonCyan
                else -> CockpitColors.TextDim
            }
        )
        Column(modifier = Modifier.weight(1f)) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Text(
                    text = device.name,
                    color = CockpitColors.TextBright,
                    fontSize = 14.sp,
                    fontWeight = FontWeight.Bold
                )
                if (device.isNotiMirrorActive) {
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(6.dp))
                            .background(CockpitColors.SignalGreen)
                            .padding(horizontal = 6.dp, vertical = 2.dp)
                    ) {
                        Text(
                            text = "ACTIVE SENDER",
                            color = CockpitColors.PureBlack,
                            fontSize = 9.sp,
                            fontWeight = FontWeight.Black,
                            fontFamily = FontFamily.Monospace
                        )
                    }
                }
            }
            Text(
                text = device.address,
                color = CockpitColors.TextDim,
                fontSize = 11.sp,
                fontFamily = FontFamily.Monospace
            )
        }
        if (isSelected) {
            Icon(
                imageVector = Icons.Default.CheckCircle,
                contentDescription = null,
                tint = CockpitColors.NeonCyan,
                modifier = Modifier.size(18.dp)
            )
        }
    }
}

