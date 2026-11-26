package com.notimirror.app.service

import android.app.Notification
import android.content.pm.PackageManager
import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification
import android.os.Build
import android.util.Log
import com.notimirror.app.data.BridgeManager
import com.notimirror.app.model.DeviceRole
import com.notimirror.app.model.NotificationPacket

class NotiMirrorListenerService : NotificationListenerService() {

    companion object {
        private const val TAG = "NotiListenerService"
    }

    private val bridgeManager: BridgeManager by lazy { BridgeManager.getInstance(applicationContext) }

    override fun onListenerConnected() {
        super.onListenerConnected()
        Log.i(TAG, "NotificationListener connected successfully!")
    }

    override fun onNotificationPosted(sbn: StatusBarNotification?) {
        super.onNotificationPosted(sbn)
        if (sbn == null) return

        // Only mirror if configured as SENDER (Main Phone)
        if (bridgeManager.deviceRole.value != DeviceRole.SENDER) return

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

        // Ignore generic ongoing background notifications (e.g. download in progress)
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

