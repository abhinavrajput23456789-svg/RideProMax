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
        openForOffer(sbn.getPackageName(), n, sb.toString());
        long postTime = sbn.getPostTime() > 0 ? sbn.getPostTime() : System.currentTimeMillis();
        RidePipeline.onText(this, sbn.getPackageName(), sb.toString(), "notification", t0, postTime);
    }

    private static long openedAt;

    /** Porter's popup cannot be read from outside the app: when an order rings, bring Porter to the front. */
    private void openForOffer(String pkg, Notification n, String text) {
        if (!pkg.startsWith("com.theporter")) return;
        com.ridepromax.data.DemoStore store = new com.ridepromax.data.DemoStore(this);
        if (!store.engineRunning() || !store.rules().porterEnabled) return;
        boolean order = n.fullScreenIntent != null || Notification.CATEGORY_CALL.equals(n.category)
                || text.toLowerCase(java.util.Locale.US).matches("(?s).*(new order|new trip|order request|\u20b9).*");
        long now = android.os.SystemClock.elapsedRealtime();
        android.app.PendingIntent open = n.fullScreenIntent != null ? n.fullScreenIntent : n.contentIntent;
        if (!order || open == null || now - openedAt < 8000L) return;
        openedAt = now;
        try {
            android.os.Bundle opts = null;
            if (android.os.Build.VERSION.SDK_INT >= 34) {
                opts = android.app.ActivityOptions.makeBasic().setPendingIntentBackgroundActivityStartMode(
                        android.app.ActivityOptions.MODE_BACKGROUND_ACTIVITY_START_ALLOWED).toBundle();
            }
            open.send(this, 0, null, null, null, null, opts);
        } catch (Exception e) {
            android.util.Log.w("RidePro", "could not open Porter: " + e.getMessage());
        }
    }

    @Override public void onNotificationRemoved(StatusBarNotification sbn) {
        if (sbn != null && RidePipeline.supported(sbn.getPackageName())) RidePipeline.onSourceRemoved(this, sbn.getPackageName());
    }
}
