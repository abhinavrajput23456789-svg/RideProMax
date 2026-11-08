package com.ridepromax.net;

import android.content.Context;
import android.os.Handler;
import android.os.Looper;

import com.ridepromax.R;
import com.ridepromax.data.SecureStore;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/** Small JSON-over-HTTPS client for the RidePro PHP API. Never logs tokens or bodies. */
public final class ApiClient {
    private ApiClient() {}

    public static final class Result {
        public boolean ok;
        public int status;
        public String code = "";
        public String message = "";
        public Object data;

        public JSONObject obj() { return data instanceof JSONObject ? (JSONObject) data : new JSONObject(); }
        public JSONArray arr() { return data instanceof JSONArray ? (JSONArray) data : new JSONArray(); }
    }

    public interface Callback { void done(Result r); }

    private static final ExecutorService EX = Executors.newFixedThreadPool(2);
    private static final Handler MAIN = new Handler(Looper.getMainLooper());

    private static String saved(Context c) {
        return c.getApplicationContext().getSharedPreferences("ridepro_server", Context.MODE_PRIVATE).getString("url", "");
    }

    /** Rider/admin can set the server address inside the app; it overrides the build default. Returns an error text or null. */
    public static String setBase(Context c, String url) {
        String u = url == null ? "" : url.trim();
        while (u.endsWith("/")) u = u.substring(0, u.length() - 1);
        if (u.isEmpty()) { c.getApplicationContext().getSharedPreferences("ridepro_server", Context.MODE_PRIVATE).edit().remove("url").apply(); return null; }
        if (!u.startsWith("https://") || u.length() < 12 || u.contains(" ")) return "Address must start with https:// (example: https://api.yourdomain.com/api/v1)";
        c.getApplicationContext().getSharedPreferences("ridepro_server", Context.MODE_PRIVATE).edit().putString("url", u).apply();
        return null;
    }

    public static String base(Context c) {
        String sv = saved(c).trim();
        String b = sv.isEmpty() ? c.getString(R.string.api_base_url).trim() : sv;
        while (b.endsWith("/")) b = b.substring(0, b.length() - 1);
        return b;
    }

    public static boolean configured(Context c) { return base(c).startsWith("https://"); }

    /** Runs the request off the main thread; the callback runs on the main thread. */
    public static void call(Context ctx, String method, String path, JSONObject body, boolean auth, Callback cb) {
        final Context c = ctx.getApplicationContext();
        EX.execute(() -> {
            Result r = execute(c, method, path, body, auth);
            if (!r.ok && r.status == 0 && "GET".equals(method)) r = execute(c, method, path, body, auth); // one retry for safe reads
            final Result out = r;
            MAIN.post(() -> cb.done(out));
        });
    }

    /** Synchronous variant for background workers. Do not call on the main thread. */
    public static Result callSync(Context ctx, String method, String path, JSONObject body, boolean auth) {
        return execute(ctx.getApplicationContext(), method, path, body, auth);
    }

    private static Result fail(int status, String code, String msg) {
        Result r = new Result();
        r.status = status; r.code = code; r.message = msg;
        return r;
    }

    private static Result execute(Context c, String method, String path, JSONObject body, boolean auth) {
        if (!configured(c)) return fail(0, "not_configured", "Server is not set up yet. The API address is missing in this build.");
        HttpURLConnection h = null;
        try {
            h = (HttpURLConnection) new URL(base(c) + "/" + path).openConnection();
            h.setConnectTimeout(10000);
            h.setReadTimeout(15000);
            h.setRequestMethod(method);
            h.setRequestProperty("Accept", "application/json");
            if (auth) {
                String t = new SecureStore(c).token();
                if (t == null) return fail(401, "unauthorized", "Please log in again.");
                h.setRequestProperty("Authorization", "Bearer " + t);
            }
            if (body != null) {
                h.setDoOutput(true);
                h.setRequestProperty("Content-Type", "application/json; charset=utf-8");
                try (OutputStream o = h.getOutputStream()) { o.write(body.toString().getBytes(StandardCharsets.UTF_8)); }
            }
            int status = h.getResponseCode();
            InputStream in = status >= 400 ? h.getErrorStream() : h.getInputStream();
            String text = in == null ? "" : read(in);
            JSONObject j;
            try { j = new JSONObject(text); }
            catch (Exception e) {
                return fail(status, "bad_response", "The server did not return valid data. Check the API address and hosting.");
            }
            Result r = new Result();
            r.status = status;
            r.ok = j.optBoolean("ok", false) && status < 400;
            if (r.ok) r.data = j.opt("data");
            else {
                JSONObject er = j.optJSONObject("error");
                r.code = er == null ? "error" : er.optString("code", "error");
                r.message = er == null ? "Request failed" : er.optString("message", "Request failed");
            }
            if (auth && status == 401) new SecureStore(c).clearToken();
            return r;
        } catch (java.net.SocketTimeoutException e) {
            return fail(0, "timeout", "The server took too long to answer. Try again.");
        } catch (Exception e) {
            return fail(0, "network", "No connection to the server. Check your internet.");
        } finally {
            if (h != null) h.disconnect();
        }
    }

    private static String read(InputStream in) throws Exception {
        ByteArrayOutputStream bo = new ByteArrayOutputStream();
        byte[] buf = new byte[4096];
        int n, total = 0;
        while ((n = in.read(buf)) > 0) {
            total += n;
            if (total > 1_000_000) throw new Exception("too large");
            bo.write(buf, 0, n);
        }
        in.close();
        return bo.toString("UTF-8");
    }
}
