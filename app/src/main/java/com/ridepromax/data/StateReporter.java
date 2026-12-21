package com.ridepromax.data;

import android.content.Context;
import android.content.pm.PackageInfo;
import android.os.Build;

import androidx.core.content.pm.PackageInfoCompat;

import com.google.firebase.auth.FirebaseAuth;
import com.google.firebase.auth.FirebaseUser;
import com.google.firebase.firestore.FieldValue;
import com.google.firebase.firestore.FirebaseFirestore;
import com.ridepromax.assist.PermissionStatus;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Tells the admin panel (userstate/{uid}) which app version this rider has and what is still pending in the setup,
 * so the admin can call the rider and fix it. It holds no ride, name or location data.
 */
public final class StateReporter {
    private StateReporter() {}

    private static long lastSentAt;
    private static String lastMissing = "";

    private interface Check { boolean run() throws Throwable; }

    private static boolean ok(Check c) {
        try { return c.run(); } catch (Throwable t) { return false; }
    }

    /** Sends the state at most every 5 minutes, or at once when the list of pending things has changed. */
    public static void report(final Context c) {
        try {
            FirebaseUser u = FirebaseAuth.getInstance().getCurrentUser();
            if (u == null) return;
            DemoStore s = new DemoStore(c);

            List<String> miss = new ArrayList<>();
            if (!ok(() -> PermissionStatus.accessibility(c))) miss.add("Accessibility is OFF");
            if (!ok(() -> PermissionStatus.overlay(c))) miss.add("Display over other apps is OFF");
            if (!ok(() -> PermissionStatus.batteryUnrestricted(c))) miss.add("Battery is restricted");
            if (!ok(() -> PermissionStatus.notificationAccess(c))) miss.add("Notification access is OFF");
            if (!ok(() -> PermissionStatus.appNotifications(c))) miss.add("Notifications are blocked");
            boolean running = s.engineRunning();
            if (running && !s.consent("monitoring")) miss.add("Monitoring permission not given");
            String missing = String.join("; ", miss);

            long now = System.currentTimeMillis();
            if (missing.equals(lastMissing) && lastSentAt != 0 && now - lastSentAt < 5 * 60 * 1000L) return;
            lastMissing = missing;
            lastSentAt = now;

            PackageInfo pi = c.getPackageManager().getPackageInfo(c.getPackageName(), 0);
            boolean trip = c.getSharedPreferences("ridepro_trip", Context.MODE_PRIVATE).getBoolean("on", false);

            Map<String, Object> m = new HashMap<>();
            m.put("app_code", PackageInfoCompat.getLongVersionCode(pi));
            m.put("app_name", pi.versionName == null ? "" : pi.versionName);
            m.put("phone", Build.MANUFACTURER + " " + Build.MODEL);
            m.put("android", Build.VERSION.RELEASE);
            m.put("missing", missing);
            m.put("ok", miss.isEmpty());
            m.put("engine", running ? "ON" : (trip ? "Trip mode" : "OFF"));
            m.put("updated_at", FieldValue.serverTimestamp());
            FirebaseFirestore.getInstance().collection("userstate").document(u.getUid()).set(m);
        } catch (Throwable ignored) { }
    }
}
