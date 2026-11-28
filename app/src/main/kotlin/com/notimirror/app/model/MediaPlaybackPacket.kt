package com.notimirror.app.model

import kotlinx.serialization.Serializable

@Serializable
enum class MediaAction {
    PLAY_PAUSE,
    NEXT,
    PREVIOUS
}

@Serializable
data class MediaPlaybackPacket(
    val trackTitle: String,
    val artist: String = "",
    val appName: String = "Music",
    val isPlaying: Boolean = false,
    val timestamp: Long = System.currentTimeMillis()
)
