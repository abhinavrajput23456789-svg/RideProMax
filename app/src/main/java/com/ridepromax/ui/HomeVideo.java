package com.ridepromax.ui;

import android.annotation.SuppressLint;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Color;
import android.graphics.drawable.GradientDrawable;
import android.net.Uri;
import android.os.Handler;
import android.os.Looper;
import android.util.LruCache;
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
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.VideoView;

import androidx.appcompat.app.AppCompatActivity;
import androidx.lifecycle.Lifecycle;
import androidx.lifecycle.LifecycleEventObserver;

import com.google.firebase.firestore.FirebaseFirestore;
import com.ridepromax.R;

import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.net.URLEncoder;
import java.util.concurrent.ConcurrentHashMap;
import java.util.ArrayList;
import java.util.List;
import java.util.WeakHashMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Guide videos on the Home screen. The admin adds any number of videos (config/app, field guide_videos, one per line:
 * "Title | link | picture link"). Each shows its picture with a play button; a tap plays it right there, inside the app.
 * With several videos a row of small pictures lets the rider pick another one. No link = nothing is shown.
 */
final class HomeVideo {
    private HomeVideo() {}

    private static final String PREFS = "ridepro_guide";
    private static final String KEY_LIST = "videos";
    private static final String KEY_ONE = "video_url";
    private static final long FETCH_EVERY_MS = 10 * 60 * 1000L;
    private static final Pattern YT_ID = Pattern.compile("(?:youtu\\.be/|[?&]v=|/embed/|/shorts/|/live/)([A-Za-z0-9_-]{11})");
    private static final Pattern DIRECT = Pattern.compile("(?i)^https://.+\\.(mp4|webm|3gp|mkv)(\\?.*)?$");

    private static final Handler MAIN = new Handler(Looper.getMainLooper());
    private static final LruCache<String, Bitmap> THUMBS = new LruCache<>(30);
    private static final ExecutorService IO = Executors.newFixedThreadPool(2);
    private static final WeakHashMap<AppCompatActivity, List<Hero>> HEROES = new WeakHashMap<>();
    private static final WeakHashMap<AppCompatActivity, Boolean> OBSERVED = new WeakHashMap<>();

    private static long fetchedAt;
    /** YouTube video id -> can it be shown inside the app? (the owner can switch embedding off) */
    private static final ConcurrentHashMap<String, Boolean> EMBED = new ConcurrentHashMap<>();

    // ------------------------------------------------------------------ data

    static final class V {
        final String title, url, thumb, ytId;
        final boolean direct;
        boolean external;
        V(String title, String url, String thumb) {
            this.title = title;
            this.url = url;
            Matcher m = YT_ID.matcher(url);
            this.ytId = m.find() ? m.group(1) : null;
            this.direct = DIRECT.matcher(url).matches();
            String t = normalize(thumb);
            if (t.isEmpty() && ytId != null) t = "https://i.ytimg.com/vi/" + ytId + "/mqdefault.jpg";
            this.thumb = t;
        }
    }

    private static String normalize(String u) {
        if (u == null) return "";
        u = u.trim().replace(" ", "");
        if (u.isEmpty()) return "";
        if (u.startsWith("http://")) return "https://" + u.substring(7);
        return u.startsWith("https://") ? u : "https://" + u;
    }

    /** One video per line: "Title | link | picture link" (picture optional) or just a link. */
    static List<V> parse(String raw, String single) {
        List<V> out = new ArrayList<>();
        if (raw != null) {
            for (String line : raw.split("\\r?\\n")) {
                String l = line.trim();
                if (l.isEmpty() || out.size() >= 100) continue;
                String title = "", url, thumb = "";
                if (l.contains("|")) {
                    String[] p = l.split("\\|");
                    if (p.length >= 2) { title = p[0].trim(); url = p[1].trim(); if (p.length > 2) thumb = p[2].trim(); }
                    else url = p[0].trim();
                } else {
                    url = l;
                }
                url = normalize(url);
                if (url.isEmpty()) continue;
                V v = new V(title, url, thumb);
                v.external = (l.contains("|") && l.split("\\|").length > 3 && l.split("\\|")[3].trim().equalsIgnoreCase("external"))
                        || (v.ytId == null && !v.direct);   // other platforms can only open outside
                out.add(v);
            }
        }
        if (out.isEmpty() && single != null && !single.trim().isEmpty()) {
            String u = normalize(single);
            V v = new V("", u, "");
            if (v.ytId != null || v.direct) out.add(v);
        }
        return out;
    }

    // ------------------------------------------------------------------ list

    static List<V> list(Context c) {
        SharedPreferences sp = c.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
        return parse(sp.getString(KEY_LIST, ""), sp.getString(KEY_ONE, ""));
    }

    static boolean hasVideos(Context c) { return !list(c).isEmpty(); }

    // ------------------------------------------------------------------ one video (also used by the update card)

    /** A single video with picture and play button, for a link such as the "video for this update". Null when it cannot be played. */
    static View heroFor(AppCompatActivity a, String url) {
        List<V> l = parse("", url);
        if (l.isEmpty()) return null;
        Hero h = new Hero(a);
        register(a, h);
        h.show(l.get(0));
        return h;
    }

    static Boolean embeddable(String id) { return id == null ? null : EMBED.get(id); }

    /** Asks YouTube whether the video may be shown inside other apps (embedding switched off answers 401/403). */
    static void checkEmbeddable(final String id, final Runnable done) {
        if (id == null || EMBED.containsKey(id)) return;
        IO.execute(() -> {
            boolean ok;
            try {
                String q = URLEncoder.encode("https://www.youtube.com/watch?v=" + id, "UTF-8");
                HttpURLConnection cn = (HttpURLConnection) new URL("https://www.youtube.com/oembed?format=json&url=" + q).openConnection();
                cn.setConnectTimeout(6000);
                cn.setReadTimeout(6000);
                int code = cn.getResponseCode();
                cn.disconnect();
                ok = !(code == 401 || code == 403 || code == 404);
            } catch (Throwable e) {
                return;                      // offline: unknown, the player is simply tried
            }
            EMBED.put(id, ok);
            if (done != null) MAIN.post(done);
        });
    }

    static Hero newHero(AppCompatActivity a) {
        Hero h = new Hero(a);
        register(a, h);
        return h;
    }

    static final class Hero extends FrameLayout {
        final AppCompatActivity act;
        V cur;
        final ImageView thumb;
        final TextView playBtn;
        final TextView ytBadge;
        boolean redirectMode;
        View player;
        WebView web;
        VideoView vv;
        boolean ready;

        Hero(AppCompatActivity a) {
            super(a);
            act = a;
            GradientDrawable bg = new GradientDrawable();
            bg.setColor(0xFF0F1220);
            bg.setCornerRadius(Ui.dp(a, 16));
            setBackground(bg);
            setClipToOutline(true);
            thumb = new ImageView(a);
            thumb.setScaleType(ImageView.ScaleType.CENTER_CROP);
            addView(thumb, new LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
            playBtn = new TextView(a);
            playBtn.setText("▶");
            playBtn.setTextColor(Color.WHITE);
            playBtn.setTextSize(26);
            playBtn.setGravity(Gravity.CENTER);
            GradientDrawable pb = new GradientDrawable();
            pb.setShape(GradientDrawable.OVAL);
            pb.setColor(0xA0000000);
            playBtn.setBackground(pb);
            int s = Ui.dp(a, 64);
            addView(playBtn, new LayoutParams(s, s, Gravity.CENTER));
            ytBadge = new TextView(a);
            ytBadge.setText("Watch on YouTube");
            ytBadge.setTextColor(Color.WHITE);
            ytBadge.setTextSize(12);
            ytBadge.setPadding(Ui.dp(a, 10), Ui.dp(a, 5), Ui.dp(a, 10), Ui.dp(a, 5));
            GradientDrawable bb = new GradientDrawable();
            bb.setColor(0xCC000000);
            bb.setCornerRadius(Ui.dp(a, 12));
            ytBadge.setBackground(bb);
            LayoutParams bl = new LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.BOTTOM | Gravity.START);
            bl.setMargins(Ui.dp(a, 12), 0, 0, Ui.dp(a, 12));
            addView(ytBadge, bl);
            ytBadge.setVisibility(View.GONE);
            setOnClickListener(v -> onTap());
        }

        @Override
        protected void onMeasure(int w, int h) {
            int width = MeasureSpec.getSize(w);
            super.onMeasure(MeasureSpec.makeMeasureSpec(width, MeasureSpec.EXACTLY), MeasureSpec.makeMeasureSpec(width * 9 / 16, MeasureSpec.EXACTLY));
        }

        boolean isShowing(V v) { return cur != null && cur.url.equals(v.url); }

        void show(V v) {
            stopPlayer();
            cur = v;
            thumb.setVisibility(View.VISIBLE);
            playBtn.setVisibility(View.VISIBLE);
            if (!v.thumb.isEmpty()) loadThumb(v.thumb, thumb);
            else thumb.setImageDrawable(null);
            if (v.ytId != null && embeddable(v.ytId) == null) checkEmbeddable(v.ytId, this::updateMode);
            updateMode();
        }

        /** A video that cannot play inside the app gets a YouTube-style red button and a "Watch on YouTube" label. */
        void updateMode() {
            redirectMode = cur != null && cur.ytId != null && Boolean.FALSE.equals(embeddable(cur.ytId));
            ytBadge.setVisibility(redirectMode ? View.VISIBLE : View.GONE);
            GradientDrawable pb = new GradientDrawable();
            if (redirectMode) {
                pb.setColor(0xFFFF0000);
                pb.setCornerRadius(Ui.dp(act, 14));
                playBtn.setLayoutParams(new LayoutParams(Ui.dp(act, 72), Ui.dp(act, 50), Gravity.CENTER));
            } else {
                pb.setShape(GradientDrawable.OVAL);
                pb.setColor(0xA0000000);
                playBtn.setLayoutParams(new LayoutParams(Ui.dp(act, 64), Ui.dp(act, 64), Gravity.CENTER));
            }
            playBtn.setBackground(pb);
        }

        /** Opens the video straight in the YouTube app (or the browser when the app is not installed). */
        private void openYoutube(String id) {
            try {
                act.startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse("vnd.youtube:" + id)));
            } catch (Throwable e) {
                try { act.startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse("https://www.youtube.com/watch?v=" + id))); }
                catch (Throwable ignored) { }
            }
        }

        private void onTap() {
            if (cur == null) return;
            if (player == null) { play(); return; }
            if (vv != null) {
                if (vv.isPlaying()) { vv.pause(); playBtn.setVisibility(View.VISIBLE); }
                else { vv.start(); playBtn.setVisibility(View.GONE); }
            }
        }

        void play() {
            if (cur == null) return;
            if (cur.external) {
                try { act.startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse(cur.url))); } catch (Throwable ignored) { }
                return;
            }
            if (redirectMode && cur.ytId != null) { openYoutube(cur.ytId); return; }
            stopPlayer();
            if (cur.direct) startDirect();
            else if (cur.ytId != null) startYoutube();
            else fail();
        }

        private void startDirect() {
            final VideoView v = new VideoView(act);
            vv = v;
            player = v;
            addView(v, 1, new LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT, Gravity.CENTER));
            v.setVideoURI(Uri.parse(cur.url));
            v.setOnPreparedListener(mp -> { thumb.setVisibility(View.GONE); v.start(); });
            v.setOnCompletionListener(mp -> playBtn.setVisibility(View.VISIBLE));
            v.setOnErrorListener((mp, what, extra) -> { fail(); return true; });
            playBtn.setVisibility(View.GONE);
        }

        @SuppressLint({"SetJavaScriptEnabled", "AddJavascriptInterface"})
        private void startYoutube() {
            final WebView w = new WebView(act);
            web = w;
            player = w;
            ready = false;
            WebSettings ws = w.getSettings();
            ws.setJavaScriptEnabled(true);
            ws.setDomStorageEnabled(true);
            ws.setMediaPlaybackRequiresUserGesture(false);
            ws.setAllowFileAccess(false);
            ws.setAllowContentAccess(false);
            w.setBackgroundColor(Color.TRANSPARENT);
            w.setWebChromeClient(new WebChromeClient());
            w.setWebViewClient(new WebViewClient() {
                @Override public boolean shouldOverrideUrlLoading(WebView v, WebResourceRequest r) {
                    return r.isForMainFrame();            // the page can never be sent to YouTube's website
                }
            });
            w.addJavascriptInterface(new Object() {
                @JavascriptInterface public void onReady() {
                    MAIN.post(() -> { ready = true; thumb.setVisibility(View.GONE); playBtn.setVisibility(View.GONE); });
                }
                @JavascriptInterface public void onError(int code) { MAIN.post(Hero.this::fail); }
            }, "Android");
            addView(w, 1, new LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
            playBtn.setVisibility(View.GONE);
            String html = "<html><head><meta name='viewport' content='width=device-width,initial-scale=1'><meta name='referrer' content='strict-origin-when-cross-origin'></head>"
                    + "<body style='margin:0;background:#000'><div id='p' style='width:100vw;height:100vh'></div>"
                    + "<script src='https://www.youtube.com/iframe_api'></script>"
                    + "<script>function onYouTubeIframeAPIReady(){new YT.Player('p',{videoId:'" + cur.ytId + "',width:'100%',height:'100%',"
                    + "playerVars:{origin:'https://ridepro.site.je',autoplay:1,playsinline:1,rel:0,modestbranding:1,iv_load_policy:3,fs:0,controls:1},"
                    + "events:{onReady:function(e){Android.onReady();e.target.playVideo();},onError:function(e){Android.onError(e.data);}}});}</script></body></html>";
            w.loadDataWithBaseURL("https://ridepro.site.je", html, "text/html", "utf-8", null);
            MAIN.postDelayed(() -> { if (web == w && !ready) fail(); }, 9000L);
        }

        /** The video could not be played inside the app: remember it, show the YouTube button, and open YouTube. */
        void fail() {
            String id = cur == null ? null : cur.ytId;
            if (id != null) EMBED.put(id, Boolean.FALSE);
            stopPlayer();
            thumb.setVisibility(View.VISIBLE);
            playBtn.setVisibility(View.VISIBLE);
            updateMode();
            if (id != null) openYoutube(id);
        }

        void stopPlayer() {
            try {
                if (web != null) { removeView(web); web.loadUrl("about:blank"); web.destroy(); }
                if (vv != null) { vv.stopPlayback(); removeView(vv); }
            } catch (Throwable ignored) { }
            web = null; vv = null; player = null; ready = false;
        }

        void pausePlayer() {
            try {
                if (web != null) web.onPause();
                if (vv != null && vv.isPlaying()) { vv.pause(); playBtn.setVisibility(View.VISIBLE); }
            } catch (Throwable ignored) { }
        }

        void resumePlayer() { try { if (web != null) web.onResume(); } catch (Throwable ignored) { } }

        void release() { stopPlayer(); }
    }

    // ------------------------------------------------------------------ pictures

    /** Loads a picture from an https link (cached in memory). The view shows nothing until it has arrived. */
    static void loadThumb(final String url, final ImageView iv) {
        if (url == null || !url.startsWith("https://")) { iv.setImageDrawable(null); return; }
        iv.setTag(url);
        Bitmap cached = THUMBS.get(url);
        if (cached != null) { iv.setImageBitmap(cached); return; }
        iv.setImageDrawable(null);
        IO.execute(() -> {
            try {
                HttpURLConnection c = (HttpURLConnection) new URL(url).openConnection();
                c.setConnectTimeout(8000);
                c.setReadTimeout(8000);
                try (InputStream in = c.getInputStream()) {
                    final Bitmap bm = BitmapFactory.decodeStream(in);
                    if (bm != null) {
                        THUMBS.put(url, bm);
                        MAIN.post(() -> { if (url.equals(iv.getTag())) iv.setImageBitmap(bm); });
                    }
                } finally {
                    c.disconnect();
                }
            } catch (Throwable ignored) { }
        });
    }

    // ------------------------------------------------------------------ server + lifecycle

    /** Fetches the newest video list (at most every 10 minutes); [onChange] runs on the main thread only when it changed. */
    static void refreshConfig(final Context c, final Runnable onChange) {
        long now = System.currentTimeMillis();
        if (fetchedAt != 0 && now - fetchedAt < FETCH_EVERY_MS) return;
        fetchedAt = now;
        try {
            final Context app = c.getApplicationContext();
            FirebaseFirestore.getInstance().collection("config").document("app").get().addOnSuccessListener(d -> {
                try {
                    String list = d == null ? "" : str(d.getString("guide_videos"));
                    String one = d == null ? "" : str(d.getString("guide_video_url"));
                    SharedPreferences sp = app.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
                    if (list.equals(sp.getString(KEY_LIST, "")) && one.equals(sp.getString(KEY_ONE, ""))) return;
                    sp.edit().putString(KEY_LIST, list).putString(KEY_ONE, one).apply();   // empty = the admin removed the videos
                    if (onChange != null) MAIN.post(onChange);
                } catch (Throwable ignored) { }
            });
        } catch (Throwable ignored) { }
    }

    private static String str(String s) { return s == null ? "" : s.trim(); }

    private static void register(AppCompatActivity a, Hero h) {
        List<Hero> l = HEROES.get(a);
        if (l == null) { l = new ArrayList<>(); HEROES.put(a, l); }
        l.add(h);
        observe(a);
    }

    private static void observe(final AppCompatActivity a) {
        if (OBSERVED.containsKey(a)) return;
        OBSERVED.put(a, Boolean.TRUE);
        a.getLifecycle().addObserver((LifecycleEventObserver) (src, ev) -> {
            List<Hero> l = HEROES.get(a);
            if (l == null) return;
            if (ev == Lifecycle.Event.ON_PAUSE) { for (Hero h : l) h.pausePlayer(); }
            else if (ev == Lifecycle.Event.ON_RESUME) { for (Hero h : l) h.resumePlayer(); }
            else if (ev == Lifecycle.Event.ON_DESTROY) {
                for (Hero h : l) h.release();
                HEROES.remove(a);
            }
        });
    }
}
