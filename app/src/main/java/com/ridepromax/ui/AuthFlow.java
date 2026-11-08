package com.ridepromax.ui;

import android.os.Build;
import android.widget.TextView;

import com.ridepromax.data.SecureStore;
import com.ridepromax.net.ApiClient;
import com.ridepromax.net.NotifyWorker;

import org.json.JSONObject;

/** Server-backed register / login / logout. Device secret and token live in the Keystore-encrypted store. */
final class AuthFlow {
    private AuthFlow() {}
    private static boolean busy;

    static void register(ScreenActivity a, String name, String rawMobile, String email, String ref, TextView msg) {
        send(a, "auth/register", name, rawMobile, email, ref, msg, 10);
    }

    static void login(ScreenActivity a, String rawMobile, String email, TextView msg) {
        send(a, "auth/login", null, rawMobile, email, null, msg, 10);
    }

    private static void send(ScreenActivity a, String path, String name, String mobile, String email, String ref, TextView msg, int nextScreen) {
        if (busy) return;
        if (!ApiClient.configured(a)) { msg.setText("Service is not available right now. Please try again later."); return; }
        SecureStore ss = new SecureStore(a);
        String secret = ss.deviceSecret();
        if (secret == null) { msg.setText("This phone cannot store your login securely."); return; }
        try {
            JSONObject b = new JSONObject().put("mobile", mobile).put("email", email)
                    .put("install_id", ss.installId()).put("device_secret", secret).put("device_label", Build.MODEL);
            if (name != null) b.put("full_name", name);
            if (ref != null && !ref.isEmpty()) b.put("referral_code", ref);
            busy = true;
            msg.setText("Please wait…");
            ApiClient.call(a, "POST", path, b, false, r -> {
                busy = false;
                if (a.isFinishing() || a.isDestroyed()) return;
                if (!r.ok) { msg.setText(r.message.isEmpty() ? "Request failed" : r.message); return; }
                JSONObject d = r.obj();
                JSONObject u = d.optJSONObject("user");
                if (u == null || !ss.saveToken(d.optString("token"))) { msg.setText("Could not save the session securely."); return; }
                a.store.setApiSession(u.optString("full_name"), u.optString("mobile"), u.optString("email"), u.optString("referral_code"));
                NotifyWorker.schedule(a);
                if (path.equals("auth/register")) a.store.setGuidePending(true);   // only brand-new accounts get the guide
                a.reset(nextScreen);
            });
        } catch (Exception e) {
            busy = false;
            msg.setText("Request failed");
        }
    }

    /** Asks the server whether THIS phone already has an account (returns masked hints only). Callback gets null on failure. */
    static void deviceCheck(ScreenActivity a, java.util.function.Consumer<JSONObject> cb) {
        SecureStore ss = new SecureStore(a);
        String secret = ss.deviceSecret();
        if (!ApiClient.configured(a) || secret == null) { cb.accept(null); return; }
        try {
            JSONObject b = new JSONObject().put("install_id", ss.installId()).put("device_secret", secret);
            ApiClient.call(a, "POST", "auth/device-check", b, false, r -> {
                if (a.isFinishing() || a.isDestroyed()) return;
                cb.accept(r.ok ? r.obj() : null);
            });
        } catch (Exception e) { cb.accept(null); }
    }

    static void recover(ScreenActivity a, String mobile, String code, TextView msg) {
        if (busy) return;
        if (!ApiClient.configured(a)) { msg.setText("Service is not available right now. Please try again later."); return; }
        SecureStore ss = new SecureStore(a);
        String secret = ss.deviceSecret();
        if (secret == null) { msg.setText("This phone cannot store your login securely."); return; }
        try {
            JSONObject b = new JSONObject().put("mobile", mobile).put("recovery_code", code)
                    .put("install_id", ss.installId()).put("device_secret", secret).put("device_label", Build.MODEL);
            busy = true;
            msg.setText("Please wait…");
            ApiClient.call(a, "POST", "auth/recover", b, false, r -> {
                busy = false;
                if (a.isFinishing() || a.isDestroyed()) return;
                if (!r.ok) { msg.setText(r.message); return; }
                JSONObject u = r.obj().optJSONObject("user");
                if (u == null || !ss.saveToken(r.obj().optString("token"))) { msg.setText("Could not save the session securely."); return; }
                a.store.setApiSession(u.optString("full_name"), u.optString("mobile"), u.optString("email"), u.optString("referral_code"));
                NotifyWorker.schedule(a);
                a.reset(10);
            });
        } catch (Exception e) { busy = false; msg.setText("Request failed"); }
    }

    /** Ends the server session (best effort) and clears everything local. */
    static void logout(ScreenActivity a) {
        if (a.store.apiSession()) ApiClient.call(a, "POST", "auth/logout", new JSONObject(), true, r -> { });
        new SecureStore(a).clearToken();
        NotifyWorker.cancel(a);
        a.store.logout();
        a.reset(6);
    }
}
