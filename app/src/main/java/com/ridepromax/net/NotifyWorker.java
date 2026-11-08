package com.ridepromax.net;

import android.Manifest;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.content.Context;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.os.Build;

import androidx.annotation.NonNull;
import androidx.core.app.NotificationCompat;
import androidx.core.app.NotificationManagerCompat;
import androidx.work.Constraints;
import androidx.work.ExistingPeriodicWorkPolicy;
import androidx.work.NetworkType;
import androidx.work.PeriodicWorkRequest;
import androidx.work.WorkManager;
import androidx.work.Worker;
import androidx.work.WorkerParameters;

import com.ridepromax.R;
import com.ridepromax.data.SecureStore;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.concurrent.TimeUnit;

/** Checks the server for new notifications about every 15 minutes (Android's minimum) and shows them. No push service. */
public final class NotifyWorker extends Worker {
    private static final String WORK = "notify_poll";
    private static final String CHANNEL = "account_updates";

    public NotifyWorker(@NonNull Context c, @NonNull WorkerParameters p) { super(c, p); }

    public static void schedule(Context c) {
        PeriodicWorkRequest w = new PeriodicWorkRequest.Builder(NotifyWorker.class, 15, TimeUnit.MINUTES)
                .setConstraints(new Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build()).build();
        WorkManager.getInstance(c).enqueueUniquePeriodicWork(WORK, ExistingPeriodicWorkPolicy.KEEP, w);
    }

    public static void cancel(Context c) { WorkManager.getInstance(c).cancelUniqueWork(WORK); }

    @NonNull @Override
    public Result doWork() {
        Context c = getApplicationContext();
        if (new SecureStore(c).token() == null || !new com.ridepromax.data.DemoStore(c).consent("notifications")) return Result.success();
        ApiClient.Result r = ApiClient.callSync(c, "GET", "notifications", null, true);
        if (!r.ok) return r.status == 0 ? Result.retry() : Result.success();
        SharedPreferences sp = c.getSharedPreferences("ridepro_notify", Context.MODE_PRIVATE);
        long last = sp.getLong("last_id", 0);
        long max = last;
        JSONArray arr = r.arr();
        boolean allowed = Build.VERSION.SDK_INT < 33
                || c.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED;
        NotificationManager nm = (NotificationManager) c.getSystemService(Context.NOTIFICATION_SERVICE);
        if (Build.VERSION.SDK_INT >= 26 && nm.getNotificationChannel(CHANNEL) == null)
            nm.createNotificationChannel(new NotificationChannel(CHANNEL, "Account updates", NotificationManager.IMPORTANCE_DEFAULT));
        for (int i = 0; i < arr.length(); i++) {
            JSONObject n = arr.optJSONObject(i);
            if (n == null) continue;
            long id = n.optLong("id");
            if (id <= last) continue;
            if (id > max) max = id;
            if (!allowed || !n.isNull("read_at")) continue;
            try {
                NotificationManagerCompat.from(c).notify((int) id, new NotificationCompat.Builder(c, CHANNEL)
                        .setSmallIcon(R.drawable.ic_stat_bolt)
                        .setContentTitle(n.optString("title"))
                        .setContentText(n.optString("body"))
                        .setAutoCancel(true).build());
            } catch (SecurityException ignored) { }
        }
        if (max > last) sp.edit().putLong("last_id", max).apply();
        return Result.success();
    }
}
