package com.notimirror.app.service

import android.app.Notification
import android.content.ComponentName
import android.content.Context
import android.content.pm.PackageManager
import android.media.MediaMetadata
import android.media.session.MediaController
import android.media.session.MediaSessionManager
import android.media.session.PlaybackState
import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification
import android.os.Build
import android.util.Log
import com.notimirror.app.data.BridgeManager
import com.notimirror.app.model.DeviceRole
import com.notimirror.app.model.MediaAction
import com.notimirror.app.model.MediaPlaybackPacket
import com.notimirror.app.model.NavDirection
import com.notimirror.app.model.NavTurnPacket
import com.notimirror.app.model.NotificationPacket

class NotiMirrorListenerService : NotificationListenerService() {

    companion object {
        private const val TAG = "NotiListenerService"
    }

    private val bridgeManager: BridgeManager by lazy { BridgeManager.getInstance(applicationContext) }
    private var mediaSessionManager: MediaSessionManager? = null
    private var activeMediaController: MediaController? = null

    private val mediaCallback = object : MediaController.Callback() {
        override fun onPlaybackStateChanged(state: PlaybackState?) {
            publishCurrentMediaState()
        }

        override fun onMetadataChanged(metadata: MediaMetadata?) {
            publishCurrentMediaState()
        }
    }

    private val sessionsChangedListener = MediaSessionManager.OnActiveSessionsChangedListener { controllers ->
        attachToPrimaryMediaController(controllers)
    }

    override fun onListenerConnected() {
        super.onListenerConnected()
        Log.i(TAG, "NotificationListener connected successfully!")
        setupMediaSessionMirroring()
    }

    override fun onListenerDisconnected() {
        super.onListenerDisconnected()
        teardownMediaSessionMirroring()
    }

    override fun onDestroy() {
        super.onDestroy()
        teardownMediaSessionMirroring()
    }

    private fun setupMediaSessionMirroring() {
        try {
            val component = ComponentName(this, NotiMirrorListenerService::class.java)
            val msm = getSystemService(Context.MEDIA_SESSION_SERVICE) as? MediaSessionManager ?: return
            mediaSessionManager = msm
            msm.addOnActiveSessionsChangedListener(sessionsChangedListener, component)
            attachToPrimaryMediaController(msm.getActiveSessions(component))

            bridgeManager.onMediaCommandListener = { action ->
                val controls = activeMediaController?.transportControls
                val state = activeMediaController?.playbackState?.state
                when (action) {
                    MediaAction.PLAY_PAUSE -> {
                        if (state == PlaybackState.STATE_PLAYING) controls?.pause() else controls?.play()
                    }
                    MediaAction.NEXT -> controls?.skipToNext()
                    MediaAction.PREVIOUS -> controls?.skipToPrevious()
                }
            }
        } catch (e: Exception) {
            Log.w(TAG, "Unable to attach MediaSessionManager: ${e.message}")
        }
    }

    private fun teardownMediaSessionMirroring() {
        try {
            activeMediaController?.unregisterCallback(mediaCallback)
            mediaSessionManager?.removeOnActiveSessionsChangedListener(sessionsChangedListener)
        } catch (_: Exception) {
        }
        activeMediaController = null
        bridgeManager.onMediaCommandListener = null
    }

    private fun attachToPrimaryMediaController(controllers: List<MediaController>?) {
        activeMediaController?.unregisterCallback(mediaCallback)
        val primary = controllers?.firstOrNull {
            val st = it.playbackState?.state
            st == PlaybackState.STATE_PLAYING || st == PlaybackState.STATE_PAUSED || st == PlaybackState.STATE_BUFFERING
        } ?: controllers?.firstOrNull()

        activeMediaController = primary
        primary?.registerCallback(mediaCallback)
        publishCurrentMediaState()
    }

    private fun publishCurrentMediaState() {
        val role = bridgeManager.deviceRole.value
        if (role != DeviceRole.SENDER && role != DeviceRole.SOLO) return
        val controller = activeMediaController ?: return
        val meta = controller.metadata
        val title = meta?.getString(MediaMetadata.METADATA_KEY_TITLE)?.trim().orEmpty()
        val artist = meta?.getString(MediaMetadata.METADATA_KEY_ARTIST)?.trim().orEmpty()
        if (title.isBlank()) return

        val appLabel = try {
            val appInfo = packageManager.getApplicationInfo(controller.packageName, 0)
            packageManager.getApplicationLabel(appInfo).toString()
        } catch (_: Exception) {
            controller.packageName.substringAfterLast('.')
        }

        val isPlaying = controller.playbackState?.state == PlaybackState.STATE_PLAYING ||
            controller.playbackState?.state == PlaybackState.STATE_BUFFERING

        bridgeManager.sendMediaPlayback(
            MediaPlaybackPacket(
                trackTitle = title,
                artist = artist,
                appName = appLabel,
                isPlaying = isPlaying
            )
        )
    }

    override fun onNotificationPosted(sbn: StatusBarNotification?) {
        super.onNotificationPosted(sbn)
        if (sbn == null) return

        // Mirror if configured as SENDER (Main Phone) or SOLO (Single Phone)
        val role = bridgeManager.deviceRole.value
        if (role != DeviceRole.SENDER && role != DeviceRole.SOLO) return

        val packageName = sbn.packageName ?: return

        // Don't mirror own notifications
        if (packageName == this.packageName) return

        val notification = sbn.notification ?: return
        val extras = notification.extras ?: return

        // Extract Title and Text
        val title = extras.getCharSequence(Notification.EXTRA_TITLE)?.toString()?.trim() ?: ""
        val text = extras.getCharSequence(Notification.EXTRA_TEXT)?.toString()?.trim()
            ?: extras.getCharSequence(Notification.EXTRA_BIG_TEXT)?.toString()?.trim()
            ?: ""
        val subText = extras.getCharSequence(Notification.EXTRA_SUB_TEXT)?.toString()?.trim()

        val isCall = notification.category == Notification.CATEGORY_CALL ||
                (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S &&
                        extras.getString(Notification.EXTRA_TEMPLATE)?.contains("CallStyle") == true) ||
                packageName.contains("dialer", ignoreCase = true) ||
                packageName.contains("telecom", ignoreCase = true) ||
                packageName == "com.android.phone" ||
                extras.containsKey(Notification.EXTRA_CALL_PERSON)

        // Ignore empty / purely technical notifications
        if (title.isBlank() && text.isBlank() && !isCall) return

        // Resolve App Label
        val appName = try {
            val pm = packageManager
            val appInfo = pm.getApplicationInfo(packageName, 0)
            pm.getApplicationLabel(appInfo).toString()
        } catch (e: PackageManager.NameNotFoundException) {
            packageName.substringAfterLast('.')
        }

        val isOngoing = (sbn.isOngoing || (notification.flags and Notification.FLAG_ONGOING_EVENT != 0)) && !isCall

        // Mirror live Google Maps turn-by-turn navigation instead of dropping it
        if (isOngoing && packageName == "com.google.android.apps.maps") {
            val combined = "$title $text".lowercase()
            val direction = when {
                "u-turn" in combined || "uturn" in combined -> NavDirection.UTURN
                "roundabout" in combined -> NavDirection.ROUNDABOUT
                "slight left" in combined || "keep left" in combined -> NavDirection.SLIGHT_LEFT
                "left" in combined -> NavDirection.LEFT
                "slight right" in combined || "keep right" in combined -> NavDirection.SLIGHT_RIGHT
                "right" in combined -> NavDirection.RIGHT
                "destination" in combined || "arrive" in combined -> NavDirection.DESTINATION
                else -> NavDirection.STRAIGHT
            }
            bridgeManager.sendNavTurn(
                NavTurnPacket(
                    distance = title.ifBlank { "NAV" },
                    instruction = text.ifBlank { title },
                    eta = subText.orEmpty(),
                    direction = direction,
                    isActive = true
                )
            )
            return
        }

        // Ignore other generic ongoing background notifications (e.g. download in progress)
        if (isOngoing) return

        val accentColor = getAccentColorForApp(packageName, isCall)

        val packet = NotificationPacket(
            id = "${sbn.key}_${sbn.postTime}",
            packageName = packageName,
            appName = appName,
            title = title.ifBlank { appName },
            text = text,
            subText = subText,
            timestamp = sbn.postTime,
            isCall = isCall,
            isOngoing = isCall,
            accentColorHex = accentColor
        )

        bridgeManager.postNotificationFromSystem(packet)
    }

    override fun onNotificationRemoved(sbn: StatusBarNotification?) {
        super.onNotificationRemoved(sbn)
        if (sbn == null) return
        if (sbn.packageName == "com.google.android.apps.maps") {
            bridgeManager.clearNavTurn()
        }
        val id = "${sbn.key}_${sbn.postTime}"
        bridgeManager.dismissNotification(id)
    }

    private fun getAccentColorForApp(packageName: String, isCall: Boolean): String {
        if (isCall) return "#FF334B" // High-visibility emergency hazard red for calls

        return when {
            packageName.contains("whatsapp", ignoreCase = true) -> "#25D366"
            packageName.contains("telegram", ignoreCase = true) -> "#2AABEE"
            packageName.contains("messaging", ignoreCase = true) || packageName.contains("sms", ignoreCase = true) -> "#0084FF"
            packageName.contains("maps", ignoreCase = true) -> "#4285F4"
            packageName.contains("spotify", ignoreCase = true) -> "#1DB954"
            packageName.contains("gmail", ignoreCase = true) -> "#EA4335"
            packageName.contains("slack", ignoreCase = true) -> "#E01E5A"
            else -> "#00F0FF" // Electric cyan default
        }
    }
}

