package com.notimirror.app.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.HelpOutline
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.notimirror.app.ui.theme.CockpitColors

private data class TutorialStep(
    val badge: String,
    val title: String,
    val bullets: List<String>
)

private val tutorialSteps = listOf(
    TutorialStep(
        badge = "STEP 1 • PHONE SETUP",
        title = "2-Phone or Single-Phone Mode",
        bullets = listOf(
            "• 2-Phone Setup: Pair your Main Phone & Bike Phone once in Android Bluetooth Settings. Start 'Main Pocket Phone' first, then select its 'ACTIVE SENDER' badge on the Bike Cockpit.",
            "• 1-Phone Riders: Pick 'Single Phone Mode (SOLO)'—no second phone needed! Works straight away for HUD, music, maps & group rides.",
            "• Android 13+ Tip: If Notification Access is greyed out, go to Settings → Apps → NotiMirror → ⋮ → Allow restricted settings."
        )
    ),
    TutorialStep(
        badge = "STEP 2 • FREE AUTO DASHBOARD",
        title = "Navigation, Music & Ride Timer",
        bullets = listOf(
            "• Tap AUTO in the top bar for a 3-tile split dashboard (Turn-by-Turn Maps + Media Controls + Group Alerts).",
            "• Start Google Maps on your Main Phone to mirror turn arrows & ETA over offline Bluetooth—or tap OPEN MAPS on the bike phone.",
            "• Tap START RIDE / RIDE to control your trip timer, or leave AUTO ON so it starts automatically when your Main Phone connects."
        )
    ),
    TutorialStep(
        badge = "STEP 3 • MIXED INTERCOMS",
        title = "Cardo, Sena, Edyell C6 & Earbuds",
        bullets = listOf(
            "• Tap GROUP in the top bar and pick your Intercom Brand—NotiMirror auto-selects the best audio route:",
            "• Sena & Cardo: Uses A2DP Media ★ (mixes cleanly with music & mesh).",
            "• Edyell C6 / Earbuds: Uses HFP / SCO Call ★ so voice alerts break through.",
            "• Automatic Ducking: Music on your Main Phone lowers smoothly whenever anyone speaks and restores afterward."
        )
    ),
    TutorialStep(
        badge = "STEP 4 • ZERO-SIM GROUP & MESH",
        title = "Hands-Free VOX & Range Extender",
        bullets = listOf(
            "• VOX Hands-Free: Tap VOX ON—just speak into your helmet mic and it auto-sends after 1.2s of silence (use LOW sensitivity on highways to filter wind).",
            "• 1-Tap Beacons: FUEL, STOP, HAZARD, and ALL OK speak aloud into every rider's helmet.",
            "• Drop Alerts & 6-Hop Mesh: If a rider leaves range, everyone hears '<Name> dropped out of the group'. Every phone relays beacons up to 6 hops with zero cell signal!"
        )
    )
)

@Composable
fun TutorialButton(
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Box(
        modifier = modifier
            .size(28.dp)
            .clip(CircleShape)
            .background(CockpitColors.DarkElevated)
            .border(1.dp, CockpitColors.NeonYellow, CircleShape)
            .clickable { onClick() },
        contentAlignment = Alignment.Center
    ) {
        Icon(
            imageVector = Icons.AutoMirrored.Filled.HelpOutline,
            contentDescription = "Ride Tutorial",
            tint = CockpitColors.NeonYellow,
            modifier = Modifier.size(16.dp)
        )
    }
}

@Composable
fun TutorialDialog(
    onDismiss: () -> Unit
) {
    var stepIndex by remember { mutableIntStateOf(0) }
    val step = tutorialSteps[stepIndex]

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth(0.92f)
                .clip(RoundedCornerShape(24.dp))
                .background(CockpitColors.DarkSurface)
                .border(1.5.dp, CockpitColors.NeonCyan, RoundedCornerShape(24.dp))
                .padding(20.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = step.badge,
                    color = CockpitColors.NeonYellow,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Black,
                    fontFamily = FontFamily.Monospace,
                    letterSpacing = 1.sp
                )
                IconButton(onClick = onDismiss, modifier = Modifier.size(28.dp)) {
                    Icon(Icons.Default.Close, contentDescription = "Close", tint = CockpitColors.TextBright)
                }
            }

            Text(
                text = step.title,
                color = CockpitColors.TextBright,
                fontSize = 20.sp,
                fontWeight = FontWeight.Black
            )

            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                step.bullets.forEach { bullet ->
                    Text(
                        text = bullet,
                        color = CockpitColors.TextMuted,
                        fontSize = 13.sp,
                        lineHeight = 19.sp
                    )
                }
            }

            Spacer(modifier = Modifier.height(4.dp))

            // Step dots
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.Center,
                verticalAlignment = Alignment.CenterVertically
            ) {
                tutorialSteps.indices.forEach { idx ->
                    Box(
                        modifier = Modifier
                            .padding(horizontal = 4.dp)
                            .size(if (idx == stepIndex) 10.dp else 7.dp)
                            .clip(CircleShape)
                            .background(if (idx == stepIndex) CockpitColors.NeonCyan else CockpitColors.BorderSubtle)
                            .clickable { stepIndex = idx }
                    )
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                if (stepIndex > 0) {
                    Button(
                        onClick = { stepIndex-- },
                        modifier = Modifier.weight(1f),
                        shape = RoundedCornerShape(10.dp),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = CockpitColors.DarkElevated,
                            contentColor = CockpitColors.TextBright
                        )
                    ) {
                        Text("BACK", fontWeight = FontWeight.Bold)
                    }
                }

                Button(
                    onClick = {
                        if (stepIndex < tutorialSteps.lastIndex) {
                            stepIndex++
                        } else {
                            onDismiss()
                        }
                    },
                    modifier = Modifier.weight(1f),
                    shape = RoundedCornerShape(10.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = CockpitColors.NeonCyan,
                        contentColor = CockpitColors.PureBlack
                    )
                ) {
                    Text(
                        text = if (stepIndex < tutorialSteps.lastIndex) "NEXT" else "READY TO RIDE",
                        fontWeight = FontWeight.Black
                    )
                }
            }
        }
    }
}
