package com.notimirror.app.model

import kotlinx.serialization.Serializable

@Serializable
enum class NavDirection {
    STRAIGHT,
    LEFT,
    RIGHT,
    SLIGHT_LEFT,
    SLIGHT_RIGHT,
    UTURN,
    ROUNDABOUT,
    DESTINATION
}

@Serializable
data class NavTurnPacket(
    val distance: String,
    val instruction: String,
    val eta: String = "",
    val direction: NavDirection = NavDirection.STRAIGHT,
    val isActive: Boolean = true,
    val timestamp: Long = System.currentTimeMillis()
)
