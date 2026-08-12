package com.junuh.v30playerhome;

import android.service.notification.NotificationListenerService;
import android.service.notification.StatusBarNotification;
import android.content.Intent;

/** Refreshes the home screen whenever Spotify or Samsung Music changes its notification. */
public class MediaNotificationListener extends NotificationListenerService {
    public static final String ACTION_MEDIA_CHANGED = "com.junuh.v30playerhome.MEDIA_CHANGED";

    private void notifyHome() {
        sendBroadcast(new Intent(ACTION_MEDIA_CHANGED).setPackage(getPackageName()));
    }

    @Override public void onNotificationPosted(StatusBarNotification sbn) { notifyHome(); }
    @Override public void onNotificationRemoved(StatusBarNotification sbn) { notifyHome(); }
    @Override public void onListenerConnected() { notifyHome(); }
}
