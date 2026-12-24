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

    public static android.net.Uri tone(android.content.Context c) {
        return android.net.Uri.parse("android.resource://" + c.getPackageName() + "/" + R.raw.ridepro_tone);
    }

    private static void save(android.content.Context c, String title, String body, String uid) {
        try {
            android.content.SharedPreferences sp = c.getSharedPreferences("push_inbox", MODE_PRIVATE);
            org.json.JSONArray old = new org.json.JSONArray(sp.getString("list", "[]")), list = new org.json.JSONArray();
            list.put(new org.json.JSONObject().put("title", title).put("body", body == null ? "" : body)
                    .put("uid", uid == null ? "" : uid).put("created_ms", System.currentTimeMillis()));
            for (int i = 0; i < old.length() && list.length() < 30; i++) list.put(old.get(i));
            sp.edit().putString("list", list.toString()).apply();
        } catch (Exception ignored) { }
    }

    /** Pushes received on this phone, for this account. */
    public static void addSaved(android.content.Context c, org.json.JSONArray into) {
        FirebaseUser u = FirebaseAuth.getInstance().getCurrentUser();
        try {
            org.json.JSONArray l = new org.json.JSONArray(c.getSharedPreferences("push_inbox", MODE_PRIVATE).getString("list", "[]"));
            for (int i = 0; i < l.length(); i++) {
                org.json.JSONObject n = l.getJSONObject(i);
                if (n.optString("uid").isEmpty() || (u != null && n.optString("uid").equals(u.getUid()))) into.put(n);
            }
        } catch (Exception ignored) { }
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
        save(this, title, body, uid);
        NotificationManager nm = getSystemService(NotificationManager.class);
        NotificationChannel ch = new NotificationChannel("ridepro_push_v2", "RidePro messages", NotificationManager.IMPORTANCE_HIGH);
        ch.setSound(tone(this), new android.media.AudioAttributes.Builder().setUsage(android.media.AudioAttributes.USAGE_NOTIFICATION).build());
        nm.createNotificationChannel(ch);
        int screen = "10".equals(d.get("screen")) ? 10 : 44;
        int id = (int) System.currentTimeMillis();
        Intent i = new Intent(this, ScreenActivity.class).putExtra(ScreenActivity.EXTRA_ID, screen)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TASK);
        PendingIntent pi = PendingIntent.getActivity(this, id, i, PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
        nm.notify(id, new NotificationCompat.Builder(this, "ridepro_push_v2")
                .setSound(tone(this))
                .setSmallIcon(R.drawable.ic_stat_rider).setColor(0xFF14204A).setLargeIcon(android.graphics.BitmapFactory.decodeResource(getResources(), R.drawable.notif_large)).setContentTitle(title).setContentText(body)
                .setStyle(new NotificationCompat.BigTextStyle().bigText(body))
                .setContentIntent(pi).setAutoCancel(true).build());
    }
}
