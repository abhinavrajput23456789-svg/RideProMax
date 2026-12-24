package com.ridepromax.assist;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.Service;
import android.content.Context;
import android.content.Intent;
import android.content.pm.ServiceInfo;
import android.os.IBinder;

import androidx.core.app.NotificationCompat;

import com.ridepromax.R;
import com.ridepromax.data.DemoStore;
import com.ridepromax.ui.ScreenActivity;

/**
 * Foreground service (type: location) that keeps live GPS and the monitoring notification alive while the
 * rider has monitoring ON. It shows the real engine state; it stops itself when monitoring is switched off
 * or a needed permission is revoked. Android may still delay or stop background work (battery saver, OEM
 * limits): exact timing is not guaranteed.
 */
public class MonitorService extends Service {
    private static final String CHANNEL = "monitoring";
    private static final int ID = 7001;

    public static boolean shouldRun(Context c) {
        DemoStore s = new DemoStore(c);
        return s.consent("monitoring") && s.engineRunning() && PermissionStatus.location(c);
    }

    /** Start or stop to match the stored state. Safe to call from the UI at any time. */
    public static void sync(Context c) {
        if (shouldRun(c)) {
            try { c.startForegroundService(new Intent(c, MonitorService.class)); } catch (Exception ignored) { }
        } else {
            c.stopService(new Intent(c, MonitorService.class));
        }
    }

    @Override public int onStartCommand(Intent i, int flags, int id) {
        if (!shouldRun(this)) { LocationMonitor.stop(this); stopSelf(); return START_NOT_STICKY; }
        NotificationManager nm = (NotificationManager) getSystemService(NOTIFICATION_SERVICE);
        if (nm.getNotificationChannel(CHANNEL) == null)
            nm.createNotificationChannel(new NotificationChannel(CHANNEL, "Monitoring", NotificationManager.IMPORTANCE_LOW));
        Notification n = new NotificationCompat.Builder(this, CHANNEL)
                .setSmallIcon(R.drawable.ic_stat_rider).setColor(0xFF14204A)
                .setContentTitle("RidePro is monitoring")
                .setContentText("Live GPS on. You accept rides yourself.")
                .setOngoing(true)
                .setContentIntent(PendingIntent.getActivity(this, 0, new Intent(this, ScreenActivity.class), PendingIntent.FLAG_IMMUTABLE))
                .build();
        try {
            startForeground(ID, n, ServiceInfo.FOREGROUND_SERVICE_TYPE_LOCATION);
        } catch (Exception e) {            // e.g. started while app not allowed to use location FGS
            stopSelf();
            return START_NOT_STICKY;
        }
        LocationMonitor.start(this);
        return START_STICKY;
    }

    @Override public void onDestroy() { LocationMonitor.stop(this); super.onDestroy(); }
    @Override public IBinder onBind(Intent i) { return null; }
}
