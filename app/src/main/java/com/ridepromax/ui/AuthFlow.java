package com.ridepromax.ui;

import android.widget.TextView;

import com.ridepromax.data.Fb;

import org.json.JSONObject;

/** Register / login / logout on Firebase. */
final class AuthFlow {
    private AuthFlow() {}
    private static boolean busy;

    static void register(ScreenActivity a, String name, String rawMobile, String email, String ref, TextView msg) {
        String m = com.ridepromax.data.DemoStore.normalizeMobile(rawMobile);
        if (m == null) { msg.setText("Enter a valid 10-digit mobile number."); return; }
        if (busy) return;
        busy = true;
        msg.setText("Please wait...");
        Fb.register(a, name, m, email, ref, (u, err) -> {
            busy = false;
            if (a.isFinishing() || a.isDestroyed()) return;
            if (err != null) { msg.setText(err); return; }
            a.store.setApiSession(u.optString("name"), u.optString("mobile"), u.optString("email"), u.optString("code"));
            a.store.setGuidePending(true);   // only brand-new accounts get the guide
            Fb.fetchConfig(a, null);
            a.reset(10);
        });
    }

    static void login(ScreenActivity a, String rawMobile, String email, TextView msg) {
        String m = com.ridepromax.data.DemoStore.normalizeMobile(rawMobile);
        if (m == null) { msg.setText("Enter a valid 10-digit mobile number."); return; }
        if (busy) return;
        busy = true;
        msg.setText("Please wait...");
        Fb.login(a, m, email, (u, err) -> {
            busy = false;
            if (a.isFinishing() || a.isDestroyed()) return;
            if (err != null) { msg.setText(err); return; }
            a.store.setApiSession(u.optString("name"), u.optString("mobile"), u.optString("email"), u.optString("code"));
            a.store.setGuidePending(false);
            Fb.fetchConfig(a, null);
            a.reset(10);
        });
    }

    /** Asks whether THIS phone already has an account (masked hints only). Callback gets null on failure. */
    static void deviceCheck(ScreenActivity a, java.util.function.Consumer<JSONObject> cb) {
        Fb.deviceCheck(a, (o, err) -> { if (!a.isFinishing() && !a.isDestroyed()) cb.accept(o); });
    }

    static void logout(ScreenActivity a) {
        Fb.logout();
        a.store.logout();
        a.reset(6);
    }
}
