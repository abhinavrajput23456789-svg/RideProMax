package com.ridepromax.assist;

import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.content.Context;
import android.content.Intent;
import android.media.AudioAttributes;
import android.media.RingtoneManager;
import android.os.Build;
import android.os.VibrationEffect;
import android.os.Vibrator;

import androidx.core.app.NotificationCompat;
import androidx.core.app.NotificationManagerCompat;

import com.ridepromax.R;
import com.ridepromax.engine.RideRequest;

/** Match alert. Tapping it OPENS the official driver app; the rider presses Accept there. */
public final class AlertNotifier {
    private static final String CHANNEL = "ride_match_live_v2";
    private AlertNotifier() {}

    public static int matched(Context c, RideRequest r, String pkg) {
        NotificationManager nm = (NotificationManager) c.getSystemService(Context.NOTIFICATION_SERVICE);
        if (Build.VERSION.SDK_INT >= 26 && nm.getNotificationChannel(CHANNEL) == null) {
            NotificationChannel ch = new NotificationChannel(CHANNEL, "Ride matches", NotificationManager.IMPORTANCE_HIGH);
            ch.setSound(com.ridepromax.assist.PushService.tone(c), new android.media.AudioAttributes.Builder().setUsage(android.media.AudioAttributes.USAGE_NOTIFICATION).build());
            ch.setDescription("A ride matches your rules. Open the ride app and accept it yourself.");
            ch.enableVibration(true);
            nm.createNotificationChannel(ch);
        }
        Intent launch = c.getPackageManager().getLaunchIntentForPackage(pkg);
        PendingIntent pi = launch == null ? null
                : PendingIntent.getActivity(c, 0, launch, PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT);
        String fare = Double.isNaN(r.fare) ? "fare n/a" : "₹" + Math.round(r.fare);
        String pick = Double.isNaN(r.pickupKm) ? "" : " · pickup " + r.pickupKm + " km";
        NotificationCompat.Builder b = new NotificationCompat.Builder(c, CHANNEL)
                .setSmallIcon(R.drawable.ic_stat_rider).setColor(0xFF14204A)
                .setContentTitle(r.platform + " ride matches your rules")
                .setContentText(r.category + " · " + fare + pick + " — tap to open " + r.platform + " and accept")
                .setPriority(NotificationCompat.PRIORITY_HIGH)
                .setCategory(NotificationCompat.CATEGORY_ALARM)
                .setAutoCancel(true);
        if (pi != null) { b.setContentIntent(pi); b.addAction(0, "Open " + r.platform, pi); }
        int nid = (int) (System.currentTimeMillis() & 0x7fffffff);
        try { NotificationManagerCompat.from(c).notify(nid, b.build()); }
        catch (SecurityException ignored) { }
        vibrate(c);
        return nid;
    }

    @SuppressWarnings("deprecation")
    private static void vibrate(Context c) {
        try {
            Vibrator v = (Vibrator) c.getSystemService(Context.VIBRATOR_SERVICE);
            if (v == null || !v.hasVibrator()) return;
            if (Build.VERSION.SDK_INT >= 26) v.vibrate(VibrationEffect.createWaveform(new long[]{0, 250, 120, 250}, -1));
            else v.vibrate(new long[]{0, 250, 120, 250}, -1);
        } catch (Exception ignored) { }
    }
}
