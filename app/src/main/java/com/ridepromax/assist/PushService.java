package com.ridepromax.assist;

import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.content.Intent;

import androidx.core.app.NotificationCompat;

import com.google.firebase.auth.FirebaseAuth;
import com.google.firebase.auth.FirebaseUser;
import com.google.firebase.messaging.FirebaseMessaging;
import com.google.firebase.messaging.FirebaseMessagingService;
import com.google.firebase.messaging.RemoteMessage;
import com.ridepromax.R;
import com.ridepromax.ui.ScreenActivity;

import java.util.Map;

/** Push messages sent from the admin panel. Everyone listens on "all"; private messages use "u_<uid>". */
public class PushService extends FirebaseMessagingService {
    public static void sync() {
        FirebaseUser u = FirebaseAuth.getInstance().getCurrentUser();
        if (u == null) return;
        FirebaseMessaging.getInstance().subscribeToTopic("all");
        FirebaseMessaging.getInstance().subscribeToTopic("u_" + u.getUid());
    }

    @Override
    public void onMessageReceived(RemoteMessage m) {
        Map<String, String> d = m.getData();
        String title = d.get("title"), body = d.get("body"), uid = d.get("uid");
        if (title == null) return;
        if (uid != null && !uid.isEmpty()) {
            FirebaseUser u = FirebaseAuth.getInstance().getCurrentUser();
            if (u == null || !u.getUid().equals(uid)) return;   // logged out or another account
        }
        NotificationManager nm = getSystemService(NotificationManager.class);
        nm.createNotificationChannel(new NotificationChannel("ridepro_push", "RidePro messages", NotificationManager.IMPORTANCE_HIGH));
        int screen = "10".equals(d.get("screen")) ? 10 : 44;
        int id = (int) System.currentTimeMillis();
        Intent i = new Intent(this, ScreenActivity.class).putExtra(ScreenActivity.EXTRA_ID, screen)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TASK);
        PendingIntent pi = PendingIntent.getActivity(this, id, i, PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
        nm.notify(id, new NotificationCompat.Builder(this, "ridepro_push")
                .setSmallIcon(R.drawable.ic_stat_bolt).setContentTitle(title).setContentText(body)
                .setStyle(new NotificationCompat.BigTextStyle().bigText(body))
                .setContentIntent(pi).setAutoCancel(true).build());
    }
}
