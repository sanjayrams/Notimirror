package com.notimirror.app.model

import kotlinx.serialization.Polymorphic
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

@Serializable
sealed class AppPacket {

    @Serializable
    @SerialName("notif")
    data class NotificationEvent(val notification: NotificationPacket) : AppPacket()

    @Serializable
    @SerialName("telemetry")
    data class TelemetryEvent(val telemetry: TelemetryPacket) : AppPacket()

    @Serializable
    @SerialName("dismiss")
    data class DismissEvent(val id: String) : AppPacket()

    @Serializable
    @SerialName("ping")
    data class PingEvent(val timestamp: Long = System.currentTimeMillis()) : AppPacket()

    @Serializable
    @SerialName("pong")
    data class PongEvent(val timestamp: Long = System.currentTimeMillis()) : AppPacket()

    @Serializable
    @SerialName("media")
    data class MediaPlaybackEvent(val media: MediaPlaybackPacket) : AppPacket()

    @Serializable
    @SerialName("media_cmd")
    data class MediaCommandEvent(val action: MediaAction) : AppPacket()

    @Serializable
    @SerialName("duck")
    data class DuckMusicEvent(val isDucking: Boolean) : AppPacket()

    @Serializable
    @SerialName("nav")
    data class NavTurnEvent(val nav: NavTurnPacket) : AppPacket()
}

