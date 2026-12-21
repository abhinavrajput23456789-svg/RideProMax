package com.ridepromax.ui;

import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageInfo;
import android.net.Uri;
import android.os.Handler;
import android.os.Looper;
import android.provider.Settings;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.TextView;

import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.ScrollView;
import androidx.activity.OnBackPressedCallback;
import java.util.WeakHashMap;
import androidx.core.content.FileProvider;
import androidx.core.content.pm.PackageInfoCompat;

import com.google.firebase.firestore.FirebaseFirestore;
import com.ridepromax.R;

import java.io.File;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.security.MessageDigest;
import java.util.Map;

/**
 * In-app updater. The admin panel writes the newest build into Firestore (config/app, fields
 * update_*). The Home screen shows an "Update available" card; the button downloads the APK
 * inside the app and opens Android's install screen. Android always asks the rider to confirm
 * the install - that step cannot be skipped by any normal app.
 */
public final class UpdateManager {
    private UpdateManager() {}

    private static final long CACHE_MS = 10 * 60 * 1000L;
    private static final long MIN_APK_BYTES = 500_000L;

    private static final Handler MAIN = new Handler(Looper.getMainLooper());

    private static final class Info {
        long code;
        String name = "";
        String url = "";
        String notes = "";
        String sha256 = "";
        String video = "";
        boolean force;
    }

    private static Info cached;          // newest info from the server (null = none / not checked)
    private static long cachedAt;
    private static boolean downloading;
    private static int progress;         // 0..100
    private static String status = "";

    // ------------------------------------------------------------------ public entry

    /** Adds the update card (if an update exists) at the current end of [root]. */
    public static void addCard(ScreenActivity a, LinearLayout root) {
        final Context c = a;
        final LinearLayout box = new LinearLayout(c);
        box.setOrientation(LinearLayout.VERTICAL);
        root.addView(box);

        if (cached != null && System.currentTimeMillis() - cachedAt < CACHE_MS) {
            fill(a, box, cached);
            return;
        }
        if (cached == null && cachedAt != 0 && System.currentTimeMillis() - cachedAt < CACHE_MS) return; // checked recently: none

        try {
            FirebaseFirestore.getInstance().collection("config").document("app").get()
                    .addOnCompleteListener(t -> {
                        try {
                            cachedAt = System.currentTimeMillis();
                            cached = null;
                            if (t.isSuccessful() && t.getResult() != null && t.getResult().exists()) {
                                Info i = parse(t.getResult().getData());
                                if (i != null && i.code > installedCode(c) && i.url.startsWith("https://")) cached = i;
                            }
                            if (cached != null && !a.isFinishing() && !a.isDestroyed()) fill(a, box, cached);
                        } catch (Throwable ignored) { }
                    });
        } catch (Throwable ignored) { }
    }

    // ------------------------------------------------------------------ card

    private static void fill(ScreenActivity a, LinearLayout box, Info info) {
        final Context c = a;
        if (info.force) showBlocking(a, info);       // important update: full screen as soon as the app opens
        box.removeAllViews();
        LinearLayout k = Ui.card(c, box);
        k.addView(Ui.text(c, info.force ? "Update required" : "Update available", 16, info.force ? R.color.red : R.color.yellow, true));
        String v = info.name.isEmpty() ? ("build " + info.code) : ("version " + info.name);
        k.addView(Ui.dim(c, "New " + v + " is ready."), Ui.lp(c, 2));
        if (!info.notes.isEmpty()) k.addView(Ui.dim(c, info.notes), Ui.lp(c, 6));

        if (!info.video.isEmpty()) {
            View vid = HomeVideo.heroFor(a, info.video);
            if (vid != null) k.addView(vid, Ui.lp(c, 8));
        }
        final TextView st = Ui.text(c, downloading ? ("Downloading " + progress + "%") : status, 13, R.color.text_dim, false);
        k.addView(st, Ui.lp(c, 6));

        final Button b = Ui.primary(c, downloading ? "Downloading..." : "Update now", () -> { });
        b.setEnabled(!downloading);
        b.setOnClickListener(x -> start(a, info, b, st));
        k.addView(b, Ui.lp(c, 10));
    }

    // ------------------------------------------------------------------ important update (full screen)

    private static final WeakHashMap<ScreenActivity, View> BLOCKING = new WeakHashMap<>();

    /** Covers the whole screen until the rider updates. The back button is switched off while it is shown. */
    private static void showBlocking(final ScreenActivity a, final Info info) {
        if (BLOCKING.containsKey(a)) return;
        final Context c = a;
        ViewGroup host = (ViewGroup) a.findViewById(android.R.id.content);
        if (host == null) return;

        ScrollView sv = new ScrollView(c);
        sv.setBackgroundColor(Ui.col(c, R.color.bg));
        sv.setFillViewport(true);
        sv.setClickable(true);

        LinearLayout col = new LinearLayout(c);
        col.setOrientation(LinearLayout.VERTICAL);
        col.setGravity(Gravity.CENTER_HORIZONTAL);
        int pad = Ui.dp(c, 24);
        col.setPadding(pad, Ui.dp(c, 72), pad, pad);

        col.addView(Ui.icon(c, R.drawable.ic_star, 64, R.color.yellow));
        TextView t = Ui.text(c, "Important update", 24, R.color.text, true);
        t.setGravity(Gravity.CENTER);
        col.addView(t, Ui.lp(c, 14));
        String v = info.name.isEmpty() ? ("Build " + info.code) : ("Version " + info.name);
        TextView vd = Ui.dim(c, v + " is ready. Please update to keep using RidePro.");
        vd.setGravity(Gravity.CENTER);
        col.addView(vd, Ui.lp(c, 6));
        if (!info.notes.isEmpty()) {
            TextView n = Ui.dim(c, info.notes);
            n.setGravity(Gravity.CENTER);
            col.addView(n, Ui.lp(c, 12));
        }
        if (!info.video.isEmpty()) {
            View vid = HomeVideo.heroFor(a, info.video);
            if (vid != null) col.addView(vid, Ui.lp(c, 16));
        }
        final TextView st = Ui.text(c, downloading ? ("Downloading " + progress + "%") : status, 13, R.color.text_dim, false);
        st.setGravity(Gravity.CENTER);
        col.addView(st, Ui.lp(c, 14));
        final Button b = Ui.primary(c, downloading ? "Downloading..." : "Update now", () -> { });
        b.setEnabled(!downloading);
        b.setOnClickListener(x -> start(a, info, b, st));
        col.addView(b, Ui.lp(c, 10));

        sv.addView(col, new ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        host.addView(sv, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        BLOCKING.put(a, sv);
        a.getOnBackPressedDispatcher().addCallback(a, new OnBackPressedCallback(true) {
            @Override public void handleOnBackPressed() { /* the important update cannot be skipped */ }
        });
    }

    // ------------------------------------------------------------------ flow

    private static void start(ScreenActivity a, Info info, Button b, TextView st) {
        final Context c = a.getApplicationContext();
        if (downloading) return;

        // 1) Android needs the "install unknown apps" permission for this app (one time).
        try {
            if (!c.getPackageManager().canRequestPackageInstalls()) {
                Ui.toast(a, "Allow \"Install unknown apps\" for RidePro, then come back and tap Update now.");
                Intent s = new Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, Uri.parse("package:" + c.getPackageName()));
                s.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
                a.startActivity(s);
                return;
            }
        } catch (Throwable ignored) { }

        // 2) Download inside the app.
        downloading = true;
        progress = 0;
        status = "";
        b.setEnabled(false);
        b.setText("Downloading...");
        st.setText("Downloading 0%");

        new Thread(() -> {
            File out = null;
            try {
                File dir = new File(c.getCacheDir(), "updates");
                if (!dir.exists()) dir.mkdirs();
                File[] old = dir.listFiles();
                if (old != null) for (File f : old) f.delete();
                out = new File(dir, "RidePro-update.apk");

                HttpURLConnection h = (HttpURLConnection) new URL(info.url).openConnection();
                h.setConnectTimeout(15000);
                h.setReadTimeout(30000);
                h.setInstanceFollowRedirects(true);
                int code = h.getResponseCode();
                if (code != 200) throw new IllegalStateException("Server answered " + code + ". Check the APK link in the admin panel.");
                long total = h.getContentLengthLong();

                MessageDigest md = MessageDigest.getInstance("SHA-256");
                long done = 0;
                int lastPct = -1;
                try (InputStream in = h.getInputStream(); FileOutputStream fo = new FileOutputStream(out)) {
                    byte[] buf = new byte[32 * 1024];
                    int n;
                    while ((n = in.read(buf)) > 0) {
                        fo.write(buf, 0, n);
                        md.update(buf, 0, n);
                        done += n;
                        if (total > 0) {
                            int pct = (int) (done * 100 / total);
                            if (pct != lastPct) {
                                lastPct = pct;
                                final int p = pct;
                                MAIN.post(() -> { progress = p; st.setText("Downloading " + p + "%"); });
                            }
                        }
                    }
                }
                h.disconnect();

                // 3) Check the file before installing it.
                if (out.length() < MIN_APK_BYTES) throw new IllegalStateException("Downloaded file is too small. Check the APK link.");
                if (!info.sha256.isEmpty()) {
                    String got = hex(md.digest());
                    if (!got.equalsIgnoreCase(info.sha256.trim())) throw new IllegalStateException("File check (SHA-256) did not match. Update cancelled.");
                }
                PackageInfo pi = c.getPackageManager().getPackageArchiveInfo(out.getAbsolutePath(), 0);
                if (pi == null) throw new IllegalStateException("The downloaded file is not a valid app.");
                if (!c.getPackageName().equals(pi.packageName)) throw new IllegalStateException("The downloaded file is a different app.");
                if (PackageInfoCompat.getLongVersionCode(pi) <= installedCode(c)) throw new IllegalStateException("The downloaded file is not newer than this app.");

                final File apk = out;
                MAIN.post(() -> {
                    downloading = false;
                    status = "Downloaded. Confirm the install on the next screen.";
                    st.setText(status);
                    b.setEnabled(true);
                    b.setText("Install again");
                    install(a, apk);
                });
            } catch (Throwable e) {
                if (out != null) out.delete();
                final String m = e.getMessage() == null ? e.getClass().getSimpleName() : e.getMessage();
                MAIN.post(() -> {
                    downloading = false;
                    status = "Update failed: " + m;
                    st.setText(status);
                    b.setEnabled(true);
                    b.setText("Try again");
                });
            }
        }, "ridepro-update").start();
    }

    private static void install(ScreenActivity a, File apk) {
        try {
            Uri uri = FileProvider.getUriForFile(a, a.getPackageName() + ".fileprovider", apk);
            Intent i = new Intent(Intent.ACTION_VIEW);
            i.setDataAndType(uri, "application/vnd.android.package-archive");
            i.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION | Intent.FLAG_ACTIVITY_NEW_TASK);
            a.startActivity(i);
        } catch (Throwable e) {
            Ui.toast(a, "Could not open the installer.");
        }
    }

    // ------------------------------------------------------------------ helpers

    private static Info parse(Map<String, Object> d) {
        if (d == null) return null;
        Object code = d.get("update_version_code");
        if (!(code instanceof Number)) return null;
        Info i = new Info();
        i.code = ((Number) code).longValue();
        i.name = str(d.get("update_version_name"));
        i.url = str(d.get("update_apk_url")).trim();
        i.notes = str(d.get("update_notes")).trim();
        i.sha256 = str(d.get("update_sha256")).trim();
        i.video = str(d.get("update_video_url")).trim();
        Object f = d.get("update_force");
        i.force = f instanceof Number ? ((Number) f).intValue() == 1 : Boolean.TRUE.equals(f);
        return i.code > 0 ? i : null;
    }

    private static String str(Object o) { return o == null ? "" : String.valueOf(o); }

    private static long installedCode(Context c) {
        try {
            return PackageInfoCompat.getLongVersionCode(c.getPackageManager().getPackageInfo(c.getPackageName(), 0));
        } catch (Throwable e) {
            return Long.MAX_VALUE; // unknown: never offer an update
        }
    }

    private static String hex(byte[] b) {
        StringBuilder sb = new StringBuilder(b.length * 2);
        for (byte x : b) sb.append(String.format("%02x", x));
        return sb.toString();
    }
}
