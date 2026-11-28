package com.notimirror.app.ui.setup

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.notimirror.app.data.BridgeManager
import com.notimirror.app.ui.theme.CockpitColors

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun RiderNameScreen(
    bridgeManager: BridgeManager
) {
    val savedName by bridgeManager.riderName.collectAsState()
    val savedBrand by bridgeManager.intercomBrand.collectAsState()

    var nameInput by remember(savedName) { mutableStateOf(savedName) }
    var selectedBrand by remember(savedBrand) { mutableStateOf(savedBrand) }

    val brands = listOf("Cardo", "Sena", "Edyell C6", "Earbuds / Other")

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(CockpitColors.PureBlack)
            .safeDrawingPadding()
            .padding(24.dp),
        verticalArrangement = Arrangement.Center
    ) {
        Text(
            text = "NOTIMIRROR",
            color = CockpitColors.NeonCyan,
            fontSize = 13.sp,
            fontWeight = FontWeight.Black,
            fontFamily = FontFamily.Monospace,
            letterSpacing = 2.sp
        )
        Spacer(modifier = Modifier.height(8.dp))
        Text(
            text = "WHO'S RIDING?",
            color = CockpitColors.TextBright,
            fontSize = 28.sp,
            fontWeight = FontWeight.Black,
            fontFamily = FontFamily.Monospace
        )
        Spacer(modifier = Modifier.height(6.dp))
        Text(
            text = "Enter your name so your riding group and cockpit alerts identify you.",
            color = CockpitColors.TextMuted,
            fontSize = 14.sp
        )

        Spacer(modifier = Modifier.height(24.dp))

        OutlinedTextField(
            value = nameInput,
            onValueChange = { nameInput = it },
            label = { Text("Your Rider Name") },
            placeholder = { Text("e.g. Sanjay") },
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

        Spacer(modifier = Modifier.height(20.dp))

        Text(
            text = "HELMET INTERCOM (OPTIONAL)",
            color = CockpitColors.TextDim,
            fontSize = 11.sp,
            fontWeight = FontWeight.Bold,
            fontFamily = FontFamily.Monospace,
            letterSpacing = 1.sp
        )
        Spacer(modifier = Modifier.height(8.dp))

        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            brands.forEach { brand ->
                val isSelected = selectedBrand == brand
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(10.dp))
                        .background(if (isSelected) CockpitColors.NeonCyan else CockpitColors.DarkElevated)
                        .border(
                            1.dp,
                            if (isSelected) CockpitColors.NeonCyan else CockpitColors.BorderSubtle,
                            RoundedCornerShape(10.dp)
                        )
                        .clickable { selectedBrand = brand }
                        .padding(horizontal = 14.dp, vertical = 9.dp)
                ) {
                    Text(
                        text = brand,
                        color = if (isSelected) CockpitColors.PureBlack else CockpitColors.TextMuted,
                        fontSize = 13.sp,
                        fontWeight = FontWeight.Bold
                    )
                }
            }
        }

        Spacer(modifier = Modifier.height(32.dp))

        Button(
            onClick = {
                bridgeManager.setRiderIdentity(nameInput, selectedBrand)
            },
            enabled = nameInput.isNotBlank(),
            modifier = Modifier
                .fillMaxWidth()
                .height(54.dp),
            shape = RoundedCornerShape(14.dp),
            colors = ButtonDefaults.buttonColors(
                containerColor = CockpitColors.NeonCyan,
                contentColor = CockpitColors.PureBlack,
                disabledContainerColor = CockpitColors.DarkElevated,
                disabledContentColor = CockpitColors.TextDim
            )
        ) {
            Text(
                text = "NEXT: SELECT PHONE MODE",
                fontSize = 15.sp,
                fontWeight = FontWeight.Black,
                letterSpacing = 1.sp
            )
        }
    }
}
