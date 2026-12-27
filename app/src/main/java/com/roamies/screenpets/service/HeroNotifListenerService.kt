package com.roamies.screenpets.service

import android.app.Notification
import android.app.NotificationManager
import android.content.Context
import android.media.AudioManager
import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification
import com.roamies.screenpets.data.PetPreferences

/**
 * Opt-in NotificationListenerService powering Spider-Man's 6-stage delivery animation.
 * Strictly on-device, never stores or transmits any notification data.
 * Skips full animation during calls, Do Not Disturb, or when user disables delivery.
 */
class HeroNotifListenerService : NotificationListenerService() {

    override fun onListenerConnected() {
        super.onListenerConnected()
        NotifQueueRepository.isListenerConnected = true
    }

    override fun onListenerDisconnected() {
        NotifQueueRepository.isListenerConnected = false
        super.onListenerDisconnected()
    }

    override fun onNotificationPosted(sbn: StatusBarNotification?) {
        if (sbn == null) return
        val pkg = sbn.packageName ?: return
        if (pkg == packageName) return // never deliver our own overlay notification!

        val notif = sbn.notification ?: return
        if (sbn.isOngoing || (notif.flags and Notification.FLAG_GROUP_SUMMARY) != 0) return

        val prefs = PetPreferences(this)
        val settings = prefs.loadSettings()
        if (!settings.spideyDeliversNotifs) return

        val extras = notif.extras ?: return
        val title = extras.getCharSequence(Notification.EXTRA_TITLE)?.toString()?.trim().orEmpty()
        val text = extras.getCharSequence(Notification.EXTRA_TEXT)?.toString()?.trim().orEmpty()
        if (title.isEmpty() && text.isEmpty()) return

        val appName = try {
            val ai = packageManager.getApplicationInfo(pkg, 0)
            packageManager.getApplicationLabel(ai).toString()
        } catch (_: Exception) {
            pkg
        }
        val appIcon = try {
            packageManager.getApplicationIcon(pkg)
        } catch (_: Exception) {
            null
        }

        // Respect Call / DND -> quiet corner peek + small badge only!
        val am = getSystemService(Context.AUDIO_SERVICE) as AudioManager
        val nm = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        val inCall = am.mode == AudioManager.MODE_IN_CALL || am.mode == AudioManager.MODE_RINGTONE
        val inDnd = nm.currentInterruptionFilter != NotificationManager.INTERRUPTION_FILTER_ALL
        val quiet = inCall || inDnd

        val item = NotifDeliveryItem(
            packageName = pkg,
            appName = appName,
            title = title.ifEmpty { appName },
            text = if (settings.hideNotifText) "" else text,
            appIcon = appIcon,
            contentIntent = notif.contentIntent,
            quietCornerOnly = quiet
        )
        NotifQueueRepository.enqueue(item)
        PetOverlayService.triggerNotifDelivery(this)
    }
}
