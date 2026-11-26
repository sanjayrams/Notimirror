package com.notimirror.app.model

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

enum class AudioRouteMode {
    AUTO_A2DP,     // Best quality for Cardo Packtalk / Sena Mesh multitasking
    FORCE_HFP_SCO  // Forces Bluetooth HFP/SCO call channel to break into Edyell C6 / single-channel headsets
}

enum class BeaconType(val label: String, val spokenText: String, val colorHex: String) {
    FUEL("FUEL", "Need fuel soon", "#FFB800"),
    STOP("STOP", "Pulling over", "#FF2A4D"),
    HAZARD("HAZARD", "Road hazard ahead", "#FF6D00"),
    OK("ALL OK", "All good", "#00E676")
}

@Serializable
data class GroupMember(
    val id: String,
    val riderName: String,
    val intercomBrand: String,
    val lastSeen: Long = System.currentTimeMillis()
)

@Serializable
data class GroupBeaconPacket(
    val id: String,
    val senderName: String,
    val intercomBrand: String,
    val beaconType: BeaconType,
    val message: String = beaconType.spokenText,
    val timestamp: Long = System.currentTimeMillis()
)

@Serializable
data class GroupVoicePacket(
    val id: String,
    val senderName: String,
    val intercomBrand: String,
    val audioBase64: String,
    val sampleRate: Int = 16000,
    val timestamp: Long = System.currentTimeMillis()
)

@Serializable
sealed class GroupPacket {
    @Serializable
    @SerialName("join")
    data class JoinEvent(val member: GroupMember) : GroupPacket()

    @Serializable
    @SerialName("roster")
    data class RosterEvent(val members: List<GroupMember>) : GroupPacket()

    @Serializable
    @SerialName("beacon")
    data class BeaconEvent(val beacon: GroupBeaconPacket) : GroupPacket()

    @Serializable
    @SerialName("voice")
    data class VoiceEvent(val voice: GroupVoicePacket) : GroupPacket()
}
