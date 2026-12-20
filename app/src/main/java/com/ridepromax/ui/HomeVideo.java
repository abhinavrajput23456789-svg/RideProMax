package com.ridepromax.ui;

import android.annotation.SuppressLint;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.graphics.Color;
import android.graphics.drawable.GradientDrawable;
import android.net.Uri;
import android.os.Handler;
import android.os.Looper;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.webkit.JavascriptInterface;
import android.webkit.WebChromeClient;
import android.webkit.WebResourceRequest;
import android.webkit.WebSettings;
import android.webkit.WebView;
import android.webkit.WebViewClient;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.VideoView;

import androidx.lifecycle.Lifecycle;
import androidx.lifecycle.LifecycleEventObserver;

import com.google.firebase.firestore.FirebaseFirestore;

import java.util.HashSet;
import java.util.Set;
import java.util.WeakHashMap;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * The guide video, shown inside the Home screen (no separate screen).
 *  - The link comes from the admin panel (Firestore config/app, field guide_video_url).
 *  - No link, or a link that cannot be played  ->  nothing is shown at all.
 *  - A direct video file link (.mp4 / .webm) shows ONLY the video.
 *  - A YouTube link is shown with YouTube's own small player controls (YouTube always adds those).
 * The player is kept while Home redraws itself, so the video does not restart.
 */
final class HomeVideo {
    private HomeVideo() {}

    private static final String PREFS = "ridepro_guide";
    private static final String KEY = "video_url";
    private static final long FETCH_EVERY_MS = 10 * 60 * 1000L;
    private static final Pattern YT_ID = Pattern.compile("(?:youtu\\.be/|[?&]v=|/embed/|/shorts/|/live/)([A-Za-z0-9_-]{11})");
    private static final Pattern DIRECT = Pattern.compile("(?i)^https://.+\\.(mp4|webm|3gp|mkv)(\\?.*)?$");

    private static final Handler MAIN = new Handler(Looper.getMainLooper());
    private static final Set<String> BROKEN = new HashSet<>();                 // links that failed to play this session
    private static final Set<String> FALLBACK = new HashSet<>();               // YouTube links that cannot be embedded
    private static boolean ytReady;
    private static final WeakHashMap<ScreenActivity, Boolean> OBSERVED = new WeakHashMap<>();

    private static View player;            // the view that is moved into the Home slot
    private static WebView webRef;
    private static VideoView videoRef;
    private static String playerUrl = "";
    private static ScreenActivity owner;
    private static FrameLayout currentSlot;
    private static long fetchedAt;

    // ------------------------------------------------------------------ entry

    /** Adds the video slot at the current end of [root]. The slot stays hidden when there is nothing to play. */
    static void attach(ScreenActivity a, LinearLayout root) {
        FrameLayout slot = new FrameLayout(a);
        slot.setVisibility(View.GONE);
        root.addView(slot, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0));
        currentSlot = slot;
        observe(a);
        show(a, slot);
        refreshFromServer(a);
    }

    // ------------------------------------------------------------------ show / hide

    private static void show(ScreenActivity a, FrameLayout slot) {
        String url = savedUrl(a);
        if (url.isEmpty() || BROKEN.contains(url)) {
            releasePlayer();
            slot.setVisibility(View.GONE);
            return;
        }
        if (player == null || !url.equals(playerUrl) || owner != a) {
            releasePlayer();
            player = build(a, url);
            if (player == null) { slot.setVisibility(View.GONE); return; }
            playerUrl = url;
            owner = a;
        }
        ViewGroup old = (ViewGroup) player.getParent();
        if (old != null) old.removeView(player);

        int w = a.getResources().getDisplayMetrics().widthPixels - Ui.dp(a, 32);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, w * 9 / 16);
        lp.topMargin = Ui.dp(a, 12);
        slot.setLayoutParams(lp);
        GradientDrawable bg = new GradientDrawable();
        bg.setColor(Color.BLACK);
        bg.setCornerRadius(Ui.dp(a, 16));
        slot.setBackground(bg);
        slot.setClipToOutline(true);
        slot.removeAllViews();
        slot.addView(player, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        slot.setVisibility(View.VISIBLE);
    }

    private static void hideNow() {
        releasePlayer();
        if (currentSlot != null) currentSlot.setVisibility(View.GONE);
    }

    private static String savedUrl(Context c) {
        String u = c.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getString(KEY, "");
        u = u == null ? "" : u.trim().replace(" ", "");
        if (u.isEmpty()) return "";
        if (u.startsWith("http://")) u = "https://" + u.substring(7);
        else if (!u.startsWith("https://")) u = "https://" + u;
        return u;
    }

    // ------------------------------------------------------------------ server link

    private static void refreshFromServer(ScreenActivity a) {
        long now = System.currentTimeMillis();
        if (fetchedAt != 0 && now - fetchedAt < FETCH_EVERY_MS) return;
        fetchedAt = now;
        try {
            FirebaseFirestore.getInstance().collection("config").document("app").get().addOnSuccessListener(d -> {
                try {
                    String u = d == null ? null : d.getString("guide_video_url");
                    String v = u == null ? "" : u.trim();
                    SharedPreferences sp = a.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
                    if (v.equals(sp.getString(KEY, ""))) return;
                    sp.edit().putString(KEY, v).apply();          // empty = the admin removed the video
                    if (!a.isFinishing() && !a.isDestroyed() && currentSlot != null && currentSlot.getContext() == a) show(a, currentSlot);
                } catch (Throwable ignored) { }
            });
        } catch (Throwable ignored) { }
    }

    // ------------------------------------------------------------------ players

    private static View build(ScreenActivity a, String url) {
        try {
            if (FALLBACK.contains(url)) return buildFallback(a, url);
            if (DIRECT.matcher(url).matches()) return buildDirect(a, url);
            Matcher m = YT_ID.matcher(url);
            if (m.find()) return buildYoutube(a, url, m.group(1));
        } catch (Throwable ignored) { }
        return null;
    }

    /** A plain video file: only the picture, tap to play / pause. */
    private static View buildDirect(ScreenActivity a, String url) {
        FrameLayout box = new FrameLayout(a);
        box.setBackgroundColor(Color.BLACK);
        final VideoView vv = new VideoView(a);
        box.addView(vv, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT, Gravity.CENTER));
        final TextView play = new TextView(a);
        play.setText("▶");
        play.setTextSize(44);
        play.setTextColor(Color.WHITE);
        play.setGravity(Gravity.CENTER);
        box.addView(play, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.CENTER));
        vv.setVideoURI(Uri.parse(url));
        vv.setOnPreparedListener(mp -> vv.seekTo(1));                    // show the first picture
        vv.setOnCompletionListener(mp -> play.setVisibility(View.VISIBLE));
        vv.setOnErrorListener((mp, what, extra) -> {
            BROKEN.add(url);
            MAIN.post(HomeVideo::hideNow);
            return true;
        });
        box.setOnClickListener(v -> {
            if (vv.isPlaying()) { vv.pause(); play.setVisibility(View.VISIBLE); }
            else { vv.start(); play.setVisibility(View.GONE); }
        });
        videoRef = vv;
        return box;
    }

    /** YouTube refused to play this video inside the app (the owner switched embedding off): a tap opens it in YouTube. */
    private static View buildFallback(ScreenActivity a, String url) {
        FrameLayout box = new FrameLayout(a);
        box.setBackgroundColor(0xFF111111);
        TextView t = new TextView(a);
        t.setText("▶  Watch guide video");
        t.setTextColor(Color.WHITE);
        t.setTextSize(18);
        t.setGravity(Gravity.CENTER);
        box.addView(t, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.CENTER));
        box.setOnClickListener(v -> {
            try { a.startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse(url)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)); }
            catch (Throwable ignored) { }
        });
        return box;
    }

    /** The embedded player reported an error or never got ready: switch the slot to the "open in YouTube" card. */
    private static void failYoutube(String url) {
        FALLBACK.add(url);
        MAIN.post(() -> {
            releasePlayer();
            if (currentSlot != null && currentSlot.getContext() instanceof ScreenActivity) show((ScreenActivity) currentSlot.getContext(), currentSlot);
        });
    }

    /** A YouTube link, played in a small embedded player. If YouTube refuses to embed it, the slot disappears. */
    @SuppressLint({"SetJavaScriptEnabled", "AddJavascriptInterface"})
    private static View buildYoutube(ScreenActivity a, String url, String id) {
        WebView w = new WebView(a);
        WebSettings ws = w.getSettings();
        ws.setJavaScriptEnabled(true);
        ws.setDomStorageEnabled(true);
        ws.setMediaPlaybackRequiresUserGesture(true);
        ws.setAllowFileAccess(false);
        ws.setAllowContentAccess(false);
        w.setBackgroundColor(Color.BLACK);
        w.setWebChromeClient(new WebChromeClient());
        w.setWebViewClient(new WebViewClient() {
            @Override public boolean shouldOverrideUrlLoading(WebView v, WebResourceRequest r) {
                return r.isForMainFrame();     // the page itself can never be sent to YouTube's website
            }
        });
        ytReady = false;
        w.addJavascriptInterface(new Object() {
            @JavascriptInterface public void onError(int code) { failYoutube(url); }
            @JavascriptInterface public void onReady() { ytReady = true; }
        }, "Android");
        final WebView self = w;
        MAIN.postDelayed(() -> { if (webRef == self && !ytReady) failYoutube(url); }, 9000L);
        String html = "<html><head><meta name='viewport' content='width=device-width,initial-scale=1'></head>"
                + "<body style='margin:0;background:#000'><div id='p' style='width:100vw;height:100vh'></div>"
                + "<script src='https://www.youtube.com/iframe_api'></script>"
                + "<script>function onYouTubeIframeAPIReady(){new YT.Player('p',{videoId:'" + id + "',width:'100%',height:'100%',"
                + "playerVars:{playsinline:1,rel:0,modestbranding:1,iv_load_policy:3,fs:0,controls:1},"
                + "events:{onReady:function(){Android.onReady();},onError:function(e){Android.onError(e.data);}}});}</script></body></html>";
        w.loadDataWithBaseURL("https://www.youtube.com", html, "text/html", "utf-8", null);
        webRef = w;
        return w;
    }

    // ------------------------------------------------------------------ lifecycle

    private static void observe(ScreenActivity a) {
        if (OBSERVED.containsKey(a)) return;
        OBSERVED.put(a, Boolean.TRUE);
        a.getLifecycle().addObserver((LifecycleEventObserver) (src, ev) -> {
            if (owner != a) return;
            if (ev == Lifecycle.Event.ON_PAUSE) {
                if (webRef != null) webRef.onPause();
                if (videoRef != null && videoRef.isPlaying()) videoRef.pause();
            } else if (ev == Lifecycle.Event.ON_RESUME) {
                if (webRef != null) webRef.onResume();
            } else if (ev == Lifecycle.Event.ON_DESTROY) {
                releasePlayer();
            }
        });
    }

    private static void releasePlayer() {
        try {
            if (player != null) {
                ViewGroup p = (ViewGroup) player.getParent();
                if (p != null) p.removeView(player);
            }
            if (webRef != null) { webRef.loadUrl("about:blank"); webRef.destroy(); }
            if (videoRef != null) videoRef.stopPlayback();
        } catch (Throwable ignored) { }
        player = null; webRef = null; videoRef = null; playerUrl = ""; owner = null;
    }
}
