package com.ridepromax.assist;

import android.app.Notification;
import android.service.notification.NotificationListenerService;
import android.service.notification.StatusBarNotification;

/** Looks ONLY at notifications posted by the supported driver apps. All other notifications are ignored and never stored or uploaded. */
public class RideNotificationListener extends NotificationListenerService {
    @Override public void onNotificationPosted(StatusBarNotification sbn) {
        if (sbn == null || !RidePipeline.supported(sbn.getPackageName())) return;
        long t0 = System.nanoTime();
        Notification n = sbn.getNotification();
        if (n == null || n.extras == null) return;
        if ((n.flags & Notification.FLAG_GROUP_SUMMARY) != 0) return;   // summary rows duplicate their children
        StringBuilder sb = new StringBuilder();
        for (String k : new String[]{Notification.EXTRA_TITLE, Notification.EXTRA_TEXT, Notification.EXTRA_BIG_TEXT, Notification.EXTRA_SUB_TEXT, Notification.EXTRA_INFO_TEXT}) {
            CharSequence v = n.extras.getCharSequence(k);
            if (v != null) sb.append(v).append(" | ");
        }
        long postTime = sbn.getPostTime() > 0 ? sbn.getPostTime() : System.currentTimeMillis();
        RidePipeline.onText(this, sbn.getPackageName(), sb.toString(), "notification", t0, postTime);
    }

    @Override public void onNotificationRemoved(StatusBarNotification sbn) {
        if (sbn != null && RidePipeline.supported(sbn.getPackageName())) RidePipeline.onSourceRemoved(this, sbn.getPackageName());
    }
}
