package com.ridepromax.ui;

import android.Manifest;
import android.app.Activity;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.content.Context;
import android.content.pm.PackageManager;
import android.media.AudioAttributes;
import android.media.RingtoneManager;
import android.os.Build;
import android.os.VibrationEffect;
import android.os.Vibrator;
import android.os.VibratorManager;

import androidx.core.app.NotificationCompat;
import androidx.core.app.NotificationManagerCompat;

import com.ridepromax.R;
import com.ridepromax.engine.RideRequest;

/**
 * Driver-assistance alert: when a ride matches the rider's rules, buzz + notify. The rider then accepts
 * in the ride app by hand. Nothing here touches another app.
 */
final class MatchAlert {
    private static final String CHANNEL = "ride_match_v2";
    private static final int REQ_NOTIF = 4401;

    private MatchAlert() {}

    static void fire(Activity a, RideRequest r) {
        vibrate(a);
        if (Build.VERSION.SDK_INT >= 33
                && a.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) {
            a.requestPermissions(new String[]{Manifest.permission.POST_NOTIFICATIONS}, REQ_NOTIF);
            return; // vibration + on-screen result still shown; notification starts once allowed
        }
        NotificationManager nm = (NotificationManager) a.getSystemService(Context.NOTIFICATION_SERVICE);
        if (Build.VERSION.SDK_INT >= 26 && nm.getNotificationChannel(CHANNEL) == null) {
            NotificationChannel ch = new NotificationChannel(CHANNEL, "Ride matches", NotificationManager.IMPORTANCE_HIGH);
            ch.setSound(com.ridepromax.assist.PushService.tone(a), new android.media.AudioAttributes.Builder().setUsage(android.media.AudioAttributes.USAGE_NOTIFICATION).build());
            ch.setDescription("Alerts when a ride matches your rules");
            ch.enableVibration(true);
            nm.createNotificationChannel(ch);
        }
        String text = r.platform + " · " + r.category + " · ₹" + Math.round(r.fare) + " · pickup " + r.pickupKm + " km";
        NotificationCompat.Builder b = new NotificationCompat.Builder(a, CHANNEL)
                .setSmallIcon(R.drawable.ic_stat_rider).setColor(0xFF14204A)
                .setContentTitle("Ride matches your rules")
                .setContentText(text + (r.simulated ? " (test ride)" : " — accept it in the ride app"))
                .setPriority(NotificationCompat.PRIORITY_HIGH)
                .setCategory(NotificationCompat.CATEGORY_ALARM)
                .setAutoCancel(true);
        try { NotificationManagerCompat.from(a).notify((int) (System.currentTimeMillis() & 0x7fffffff), b.build()); }
        catch (SecurityException ignored) { }
    }

    @SuppressWarnings("deprecation")
    private static void vibrate(Context c) {
        try {
            Vibrator v;
            if (Build.VERSION.SDK_INT >= 31) v = ((VibratorManager) c.getSystemService(Context.VIBRATOR_MANAGER_SERVICE)).getDefaultVibrator();
            else v = (Vibrator) c.getSystemService(Context.VIBRATOR_SERVICE);
            if (v != null && v.hasVibrator()) v.vibrate(VibrationEffect.createWaveform(new long[]{0, 250, 120, 250}, -1));
        } catch (Exception ignored) { }
    }
}
