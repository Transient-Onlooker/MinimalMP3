package com.junuh.v30playerhome

import android.content.Intent
import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification

/** Refreshes the home screen whenever an observed media app changes its notification. */
class MediaNotificationListener : NotificationListenerService() {
    private fun notifyHome() {
        sendBroadcast(Intent(ACTION_MEDIA_CHANGED).setPackage(packageName))
    }

    override fun onNotificationPosted(sbn: StatusBarNotification) = notifyHome()

    override fun onNotificationRemoved(sbn: StatusBarNotification) = notifyHome()

    override fun onListenerConnected() = notifyHome()

    companion object {
        const val ACTION_MEDIA_CHANGED = "com.junuh.v30playerhome.MEDIA_CHANGED"
    }
}
