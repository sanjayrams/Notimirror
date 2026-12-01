package com.notimirror.app

import com.notimirror.app.group.BleMeshExtender
import com.notimirror.app.group.GroupRideManager
import com.notimirror.app.model.AppPacket
import com.notimirror.app.model.BeaconType
import com.notimirror.app.model.GroupBeaconPacket
import com.notimirror.app.model.GroupPacket
import com.notimirror.app.model.GroupVoicePacket
import com.notimirror.app.model.MediaAction
import com.notimirror.app.model.MediaPlaybackPacket
import com.notimirror.app.model.NotificationPacket
import com.notimirror.app.model.TelemetryPacket
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class PacketSerializationTest {

    private val json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
        isLenient = true
    }

    @Test
    fun testNotificationPacketSerialization() {
        val notif = NotificationPacket(
            id = "test_101",
            packageName = "com.whatsapp",
            appName = "WhatsApp",
            title = "Rider Group",
            text = "Pitstop in 5km",
            isCall = false,
            accentColorHex = "#25D366"
        )
        val packet: AppPacket = AppPacket.NotificationEvent(notif)
        val serialized = json.encodeToString(packet)

        val deserialized = json.decodeFromString<AppPacket>(serialized)
        assertTrue(deserialized is AppPacket.NotificationEvent)
        val event = deserialized as AppPacket.NotificationEvent
        assertEquals("test_101", event.notification.id)
        assertEquals("Rider Group", event.notification.title)
        assertEquals("#25D366", event.notification.accentColorHex)
    }

    @Test
    fun testTelemetryPacketSerialization() {
        val telemetry = TelemetryPacket(batteryLevel = 84, isCharging = true)
        val packet: AppPacket = AppPacket.TelemetryEvent(telemetry)
        val serialized = json.encodeToString(packet)

        val deserialized = json.decodeFromString<AppPacket>(serialized)
        assertTrue(deserialized is AppPacket.TelemetryEvent)
        val event = deserialized as AppPacket.TelemetryEvent
        assertEquals(84, event.telemetry.batteryLevel)
        assertTrue(event.telemetry.isCharging)
    }

    @Test
    fun testDismissPacketSerialization() {
        val packet: AppPacket = AppPacket.DismissEvent("notif_999")
        val serialized = json.encodeToString(packet)

        val deserialized = json.decodeFromString<AppPacket>(serialized)
        assertTrue(deserialized is AppPacket.DismissEvent)
        assertEquals("notif_999", (deserialized as AppPacket.DismissEvent).id)
    }

    @Test
    fun testGroupBeaconAndVoiceSerialization() {
        val beacon: GroupPacket = GroupPacket.BeaconEvent(
            GroupBeaconPacket(
                id = "b1",
                senderName = "Sanjay",
                intercomBrand = "Cardo",
                beaconType = BeaconType.FUEL
            )
        )
        val decodedBeacon = json.decodeFromString<GroupPacket>(json.encodeToString(beacon))
        assertTrue(decodedBeacon is GroupPacket.BeaconEvent)
        assertEquals(BeaconType.FUEL, (decodedBeacon as GroupPacket.BeaconEvent).beacon.beaconType)

        val voice: GroupPacket = GroupPacket.VoiceEvent(
            GroupVoicePacket(
                id = "v1",
                senderName = "Alex",
                intercomBrand = "Edyell C6",
                audioBase64 = "AAAA"
            )
        )
        val decodedVoice = json.decodeFromString<GroupPacket>(json.encodeToString(voice))
        assertTrue(decodedVoice is GroupPacket.VoiceEvent)
        assertEquals("Edyell C6", (decodedVoice as GroupPacket.VoiceEvent).voice.intercomBrand)
    }

    @Test
    fun testMediaPlaybackAndCommandSerialization() {
        val media: AppPacket = AppPacket.MediaPlaybackEvent(
            MediaPlaybackPacket(
                trackTitle = "Blinding Lights",
                artist = "The Weeknd",
                appName = "Spotify",
                isPlaying = true
            )
        )
        val decodedMedia = json.decodeFromString<AppPacket>(json.encodeToString(media))
        assertTrue(decodedMedia is AppPacket.MediaPlaybackEvent)
        assertEquals("Blinding Lights", (decodedMedia as AppPacket.MediaPlaybackEvent).media.trackTitle)
        assertTrue(decodedMedia.media.isPlaying)

        val cmd: AppPacket = AppPacket.MediaCommandEvent(MediaAction.NEXT)
        val decodedCmd = json.decodeFromString<AppPacket>(json.encodeToString(cmd))
        assertTrue(decodedCmd is AppPacket.MediaCommandEvent)
        assertEquals(MediaAction.NEXT, (decodedCmd as AppPacket.MediaCommandEvent).action)
    }

    @Test
    fun testBleMeshBinaryEncoding() {
        val raw = BleMeshExtender.encodePacket(123456, 6, BeaconType.HAZARD, "Sanjay")
        val decoded = BleMeshExtender.decodePacket(raw)
        assertTrue(decoded != null)
        assertEquals(123456, decoded?.msgId)
        assertEquals(6, decoded?.ttl)
        assertEquals(BeaconType.HAZARD, decoded?.type)
        assertEquals("Sanjay", decoded?.senderName)
    }

    @Test
    fun testQrHostIpExtraction() {
        assertEquals("192.168.43.1", GroupRideManager.extractHostIpFromQr("http://192.168.43.1:45456"))
        assertEquals("192.168.137.1", GroupRideManager.extractHostIpFromQr("192.168.137.1"))
        assertEquals("192.168.1.50", GroupRideManager.extractHostIpFromQr("https://192.168.1.50:45456/"))
    }
}

