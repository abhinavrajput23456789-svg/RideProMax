package com.ridepromax.data;

import android.content.Context;
import android.content.SharedPreferences;
import android.os.Handler;
import android.os.Looper;

import com.google.firebase.auth.FirebaseAuth;
import com.google.firebase.auth.FirebaseUser;
import com.ridepromax.R;

import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;

/**
 * Razorpay plan payments. The phone never sees the Razorpay secret and never decides the price or the plan:
 * the payment server (Cloudflare Worker, see cloudflare worker.js) creates the order, asks Razorpay if the payment is really complete, and only then
 * switches the plan on. If the app is closed in the middle of a payment, recover() asks the server to check the order again.
 */
public final class Pay {
    private Pay() {}

    /** The payment server is a free Cloudflare Worker. Its address is set in res/values/config.xml (pay_api_url). */
    private static String endpoint(Context c) { return c.getApplicationContext().getString(R.string.pay_api_url).trim(); }

    private static final Handler MAIN = new Handler(Looper.getMainLooper());

    public static void createOrder(Context c, String planId, Fb.Cb<JSONObject> cb) {
        try {
            call(c, "order", new JSONObject().put("plan_id", planId), (j, err) -> {
                if (err == null && j != null) rememberOrder(c, j.optString("order_id"));
                cb.done(j, err);
            });
        } catch (Exception e) { cb.done(null, "Something went wrong. Please try again."); }
    }

    public static void verify(Context c, String orderId, String paymentId, String signature, Fb.Cb<JSONObject> cb) {
        try {
            call(c, "verify", new JSONObject().put("order_id", orderId).put("payment_id", paymentId).put("signature", signature), (j, err) -> {
                if (err == null) forgetOrder(c);
                cb.done(j, err);
            });
        } catch (Exception e) { cb.done(null, "Something went wrong. Please try again."); }
    }

    // ------------------------------------------------------------------ a payment that may have been made but not confirmed
    private static SharedPreferences sp(Context c) { return c.getApplicationContext().getSharedPreferences("ridepro_pay", Context.MODE_PRIVATE); }

    static void rememberOrder(Context c, String orderId) {
        if (orderId == null || orderId.isEmpty()) return;
        sp(c).edit().putString("order", orderId).putLong("ts", System.currentTimeMillis()).apply();
    }

    public static void forgetOrder(Context c) { sp(c).edit().remove("order").remove("ts").apply(); }

    public static boolean hasPendingOrder(Context c) { return !sp(c).getString("order", "").isEmpty(); }

    /** Asks the server to check the last order. Callback value: {activated, found, message}. */
    public static void recover(Context c, Fb.Cb<JSONObject> cb) {
        final String order = sp(c).getString("order", "");
        final long ts = sp(c).getLong("ts", 0);
        if (order.isEmpty()) { cb.done(null, null); return; }
        try {
            call(c, "recover", new JSONObject().put("order_id", order), (j, err) -> {
                if (err == null && j != null) {
                    boolean old = System.currentTimeMillis() - ts > 15 * 60 * 1000L;
                    if (j.optBoolean("activated") || j.optBoolean("found") || old) forgetOrder(c);
                }
                cb.done(j, err);
            });
        } catch (Exception e) { cb.done(null, "Something went wrong. Please try again."); }
    }

    // ------------------------------------------------------------------ network
    private static long lastWarm = 0;

    /** Wakes the payment server while the rider is still looking at the checkout page, so "Pay" answers faster. */
    public static void warmUp(Context ctx) {
        final String base = endpoint(ctx);
        long now = System.currentTimeMillis();
        if (base.isEmpty() || now - lastWarm < 60000) return;
        lastWarm = now;
        new Thread(() -> {
            try {
                HttpURLConnection h = (HttpURLConnection) new URL(base + (base.contains("?") ? "&" : "?") + "warm=1").openConnection();
                h.setConnectTimeout(8000);
                h.setReadTimeout(8000);
                h.getResponseCode();
                h.disconnect();
            } catch (Exception ignored) { }
        }).start();
    }

    public static String extToken, extState;
    public static void google(Context c, String planId, String productId, String purchase, Fb.Cb<JSONObject> cb) {
        try { call(c, "google", new JSONObject().put("plan_id", planId).put("product_id", productId).put("token", purchase), cb); }
        catch (org.json.JSONException e) { cb.done(null, "Please try again."); }
    }
    private static void call(Context ctx, String action, JSONObject body, Fb.Cb<JSONObject> cb) { call(ctx, action, body, cb, false); }

    private static void call(Context ctx, String action, JSONObject body, Fb.Cb<JSONObject> cb, boolean force) {
        final String base = endpoint(ctx);
        if (base.isEmpty()) { cb.done(null, "The payment server is not set up yet."); return; }
        FirebaseUser u = FirebaseAuth.getInstance().getCurrentUser();
        if (u == null) { cb.done(null, "Please log in."); return; }
        u.getIdToken(force).addOnCompleteListener(t -> {
            if (!t.isSuccessful() || t.getResult() == null || t.getResult().getToken() == null) {
                cb.done(null, "No internet connection. Please try again.");
                return;
            }
            final String token = t.getResult().getToken();
            new Thread(() -> {
                JSONObject res = null;
                String error = null;
                try {
                    body.put("idt", token);
                    if (extToken != null && "order".equals(action)) { body.put("ext_token", extToken); body.put("ext_state", extState); }
                    HttpURLConnection h = (HttpURLConnection) new URL(base + (base.contains("?") ? "&" : "?") + "a=" + action).openConnection();
                    h.setRequestMethod("POST");
                    h.setConnectTimeout(10000);
                    h.setReadTimeout(45000);
                    h.setDoOutput(true);
                    h.setRequestProperty("Content-Type", "application/json; charset=utf-8");
                    try (OutputStream os = h.getOutputStream()) { os.write(body.toString().getBytes(StandardCharsets.UTF_8)); }
                    int code = h.getResponseCode();
                    if (code == 401 && !force) { h.disconnect(); MAIN.post(() -> call(ctx, action, body, cb, true)); return; }
                    InputStream is = code >= 400 ? h.getErrorStream() : h.getInputStream();
                    String txt = is == null ? "" : read(is);
                    h.disconnect();
                    JSONObject j = null;
                    try { j = new JSONObject(txt); } catch (Exception ignored) { }
                    if (j == null) error = "The payment server is busy. Please try again in a minute. (code " + code + ")";
                    else if (!j.optBoolean("ok")) error = j.optString("error", "Something went wrong. Please try again.");
                    if (j != null) j.put("http", code);
                    res = j;
                } catch (java.io.IOException e) {
                    error = "No internet connection. Please try again.";
                } catch (Exception e) {
                    error = "Something went wrong. Please try again.";
                }
                final JSONObject fr = res;
                final String fe = error;
                MAIN.post(() -> cb.done(fr, fe));
            }).start();
        });
    }

    private static String read(InputStream is) throws java.io.IOException {
        ByteArrayOutputStream bo = new ByteArrayOutputStream();
        byte[] buf = new byte[4096];
        int n;
        while ((n = is.read(buf)) > 0) bo.write(buf, 0, n);
        is.close();
        return bo.toString("UTF-8");
    }
}
