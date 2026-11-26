package com.notimirror.app.model

import kotlinx.serialization.Serializable

@Serializable
data class NotificationPacket(
    val id: String,
    val packageName: String,
    val appName: String,
    val title: String,
    val text: String,
    val subText: String? = null,
    val timestamp: Long = System.currentTimeMillis(),
    val isCall: Boolean = false,
    val isOngoing: Boolean = false,
    val accentColorHex: String = "#00F0FF"
)

