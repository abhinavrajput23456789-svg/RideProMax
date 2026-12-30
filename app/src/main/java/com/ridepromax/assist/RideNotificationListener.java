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
        actOnMatch(sbn.getPackageName(), n, t0);
    }

    private void actOnMatch(String pkg, Notification n, long t0) {
        // only for an offer that was matched just now, with fare and pickup distance actually read
        if (!pkg.equals(RidePipeline.matchedPkg) || System.currentTimeMillis() - RidePipeline.matchedAt > 1000L) return;
        RidePipeline.matchedPkg = null;
        if (n.actions != null) for (Notification.Action a : n.actions) {
            String t = a.title == null ? "" : a.title.toString().trim().toLowerCase(java.util.Locale.US);
            if (a.actionIntent != null && (t.startsWith("accept") || t.equals("confirm") || t.equals("go"))) { send(a.actionIntent); return; }
        }
        if (!pkg.startsWith("com.rapido") && n.contentIntent != null) send(n.contentIntent);
    }

    private void send(android.app.PendingIntent i) {
        try {
            android.os.Bundle o = null;
            if (android.os.Build.VERSION.SDK_INT >= 34) o = android.app.ActivityOptions.makeBasic()
                    .setPendingIntentBackgroundActivityStartMode(android.app.ActivityOptions.MODE_BACKGROUND_ACTIVITY_START_ALLOWED).toBundle();
            i.send(this, 0, null, null, null, null, o);
        } catch (Exception e) { android.util.Log.w("RidePro", "notification action failed: " + e.getMessage()); }
    }

    @Override public void onNotificationRemoved(StatusBarNotification sbn) {
        if (sbn != null && RidePipeline.supported(sbn.getPackageName())) RidePipeline.onSourceRemoved(this, sbn.getPackageName());
    }
}
