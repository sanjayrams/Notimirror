package com.notimirror.app.model

import kotlinx.serialization.Serializable

@Serializable
data class TelemetryPacket(
    val batteryLevel: Int,
    val isCharging: Boolean,
    val timestamp: Long = System.currentTimeMillis()
)

