package com.ridepromax.data;

import android.content.Context;
import android.content.SharedPreferences;

import com.google.firebase.auth.FirebaseAuth;
import com.google.firebase.auth.FirebaseUser;
import com.google.firebase.firestore.FieldValue;
import com.google.firebase.firestore.FirebaseFirestore;
import com.google.firebase.firestore.SetOptions;

import java.util.HashMap;
import java.util.Map;

/**
 * Free rides for riders without a plan. The admin sets two numbers (config/app): free_rides_new for every new rider and
 * free_rides_referred for a rider who joined with a referral code. Each accepted ride uses one. When they are used up
 * the engine stops and the plan screen is shown. The used count is kept on the phone and also in freeuse/{uid}.
 */
public final class FreeRides {
    private FreeRides() {}

    private static final String PREFS = "ridepro_free";
    private static final long SYNC_EVERY_MS = 5 * 60 * 1000L;
    private static long syncedAt;

    private static SharedPreferences prefs(Context c) {
        return c.getApplicationContext().getSharedPreferences(PREFS, Context.MODE_PRIVATE);
    }

    public static int left(Context c) { return Math.max(0, prefs(c).getInt("left", 0)); }
    public static boolean hasLeft(Context c) { return left(c) > 0; }

    /** The engine may run with a plan, when no plan is needed, or while free rides are left. */
    public static boolean canRun(Context c, DemoStore s) { return s.canRunEngine() || hasLeft(c); }

    /** Reads the two numbers from the server and works out how many free rides are left. */
    public static void sync(Context c) {
        long now = System.currentTimeMillis();
        if (syncedAt != 0 && now - syncedAt < SYNC_EVERY_MS) return;
        syncedAt = now;
        try {
            final Context app = c.getApplicationContext();
            FirebaseUser u = FirebaseAuth.getInstance().getCurrentUser();
            if (u == null) return;
            final String uid = u.getUid();
            final FirebaseFirestore db = FirebaseFirestore.getInstance();
            db.collection("config").document("app").get().addOnSuccessListener(cfg -> {
                final long forNew = num(cfg == null ? null : cfg.getDouble("free_rides_new"));
                final long forRef = num(cfg == null ? null : cfg.getDouble("free_rides_referred"));
                db.collection("users").document(uid).get().addOnSuccessListener(ud -> {
                    String rb = ud == null ? null : ud.getString("referred_by");
                    final long allowance = (rb != null && !rb.isEmpty()) ? forRef : forNew;
                    db.collection("freeuse").document(uid).get().addOnCompleteListener(fu -> {
                        long used = 0;
                        if (fu.isSuccessful() && fu.getResult() != null && fu.getResult().exists()) {
                            Long l = fu.getResult().getLong("used");
                            used = l == null ? 0 : l;
                        }
                        SharedPreferences p = prefs(app);
                        used = Math.max(used, p.getLong("used", 0L));      // never forget rides used while offline
                        p.edit().putLong("used", used).putLong("allowance", allowance)
                                .putInt("left", (int) Math.max(0, allowance - used)).apply();
                    });
                });
            });
        } catch (Throwable ignored) { }
    }

    /** One accepted ride: uses a free ride when the rider has no active plan. */
    public static void consume(Context c) {
        try {
            DemoStore s = new DemoStore(c);
            if (s.planActive()) return;
            SharedPreferences p = prefs(c);
            int left = p.getInt("left", 0);
            if (left <= 0) return;
            p.edit().putLong("used", p.getLong("used", 0L) + 1).putInt("left", left - 1).apply();
            try {
                FirebaseUser u = FirebaseAuth.getInstance().getCurrentUser();
                if (u != null) {
                    Map<String, Object> m = new HashMap<>();
                    m.put("used", FieldValue.increment(1));
                    FirebaseFirestore.getInstance().collection("freeuse").document(u.getUid()).set(m, SetOptions.merge());
                }
            } catch (Throwable ignored) { }
            if (left - 1 <= 0) s.setEngineState(DemoStore.ENGINE_STOPPED);   // free rides are over
        } catch (Throwable ignored) { }
    }

    private static long num(Double d) { return d == null ? 0L : Math.max(0L, d.longValue()); }
}
