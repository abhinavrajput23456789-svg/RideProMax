package com.ridepromax.ui;

import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.graphics.Bitmap;
import android.net.Uri;
import android.os.Bundle;
import android.view.View;
import android.view.ViewGroup;
import android.webkit.WebChromeClient;
import android.webkit.WebResourceRequest;
import android.webkit.WebSettings;
import android.webkit.WebView;
import android.webkit.WebViewClient;
import android.widget.FrameLayout;
import android.widget.LinearLayout;

import androidx.appcompat.app.AppCompatActivity;

import com.google.firebase.firestore.FirebaseFirestore;
import com.ridepromax.R;

import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Plays the guide video inside the app. The link comes from the admin panel (Firestore config/app,
 * field guide_video_url); the last link is remembered so the video also opens without internet lookup.
 */
public class VideoGuideActivity extends AppCompatActivity {
    private static final String DEFAULT_URL = "https://youtu.be/n0a98-4fMDc";
    private static final Pattern ID = Pattern.compile("(?:youtu\\.be/|[?&]v=|/embed/|/shorts/|/live/)([A-Za-z0-9_-]{11})");

    private WebView web;
    private FrameLayout fullscreenHolder;
    private View customView;
    private WebChromeClient.CustomViewCallback customCb;
    private String currentUrl = "";

    @Override
    @SuppressWarnings("SetJavaScriptEnabled")
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        Context c = this;
        final FrameLayout frame = new FrameLayout(c);
        frame.setBackgroundColor(Ui.col(c, R.color.bg));

        LinearLayout col = new LinearLayout(c);
        col.setOrientation(LinearLayout.VERTICAL);
        int pad = Ui.dp(c, 16);
        col.setPadding(pad, Ui.dp(c, 40), pad, pad);
        col.addView(Ui.title(c, "Guide video"));
        col.addView(Ui.dim(c, "Watch how to set up and use RidePro."), Ui.lp(c, 4));

        web = new WebView(c);
        WebSettings ws = web.getSettings();
        ws.setJavaScriptEnabled(true);
        ws.setDomStorageEnabled(true);
        ws.setMediaPlaybackRequiresUserGesture(false);
        ws.setAllowFileAccess(false);
        ws.setAllowContentAccess(false);
        web.setBackgroundColor(0xFF000000);
        web.setWebViewClient(new WebViewClient() {
            @Override public boolean shouldOverrideUrlLoading(WebView v, WebResourceRequest r) {
                String h = r.getUrl().getHost();
                boolean ok = h != null && (h.endsWith("youtube.com") || h.endsWith("youtube-nocookie.com") || h.endsWith("ytimg.com")
                        || h.endsWith("googlevideo.com") || h.endsWith("google.com") || h.endsWith("gstatic.com"));
                return !ok; // never wander off to other sites inside the app
            }
            @Override public void onPageStarted(WebView v, String u, Bitmap f) { }
        });
        web.setWebChromeClient(new WebChromeClient() {
            @Override public void onShowCustomView(View view, CustomViewCallback cb) {
                if (customView != null) { cb.onCustomViewHidden(); return; }
                customView = view; customCb = cb;
                fullscreenHolder = new FrameLayout(c);
                fullscreenHolder.setBackgroundColor(0xFF000000);
                fullscreenHolder.addView(view, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
                frame.addView(fullscreenHolder, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
            }
            @Override public void onHideCustomView() { leaveFullscreen(frame); }
        });
        LinearLayout.LayoutParams wl = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f);
        wl.topMargin = Ui.dp(c, 12);
        col.addView(web, wl);
        col.addView(Ui.secondary(c, "Open in YouTube", () -> openExternal()), Ui.lp(c, 12));
        frame.addView(col, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        setContentView(frame);

        // 1) play what we know right away (last link from the admin panel, else the built-in one)
        SharedPreferences sp = getSharedPreferences("ridepro_guide", MODE_PRIVATE);
        play(sp.getString("video_url", DEFAULT_URL));

        // 2) ask the server for the newest link; if the admin changed it, switch to it
        try {
            FirebaseFirestore.getInstance().collection("config").document("app").get().addOnSuccessListener(d -> {
                try {
                    String u = d == null ? null : d.getString("guide_video_url");
                    if (u != null && !u.trim().isEmpty() && !u.trim().equals(currentUrl) && !isFinishing()) {
                        sp.edit().putString("video_url", u.trim()).apply();
                        play(u.trim());
                    }
                } catch (Throwable ignored) { }
            });
        } catch (Throwable ignored) { }
    }

    private void play(String url) {
        currentUrl = url;
        Matcher m = ID.matcher(url);
        if (!m.find()) { openExternal(); return; }
        String html = "<html><body style='margin:0;background:#000'><iframe src='https://www.youtube.com/embed/" + m.group(1)
                + "?playsinline=1&rel=0&modestbranding=1' frameborder='0' allowfullscreen "
                + "allow='autoplay; encrypted-media; picture-in-picture; fullscreen' "
                + "style='position:absolute;top:0;left:0;width:100%;height:100%'></iframe></body></html>";
        web.loadDataWithBaseURL("https://www.youtube.com", html, "text/html", "utf-8", null);
    }

    private void openExternal() {
        try {
            startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse(currentUrl.isEmpty() ? DEFAULT_URL : currentUrl)));
        } catch (Throwable e) {
            Ui.toast(this, "Link could not be opened.");
        }
    }

    private void leaveFullscreen(FrameLayout frame) {
        if (customView == null) return;
        frame.removeView(fullscreenHolder);
        fullscreenHolder = null;
        customView = null;
        if (customCb != null) customCb.onCustomViewHidden();
        customCb = null;
    }

    @Override
    public void onBackPressed() {
        if (customView != null && customCb != null) { customCb.onCustomViewHidden(); return; }
        super.onBackPressed();
    }

    @Override protected void onPause() { super.onPause(); if (web != null) web.onPause(); }
    @Override protected void onResume() { super.onResume(); if (web != null) web.onResume(); }

    @Override
    protected void onDestroy() {
        if (web != null) {
            ViewGroup p = (ViewGroup) web.getParent();
            if (p != null) p.removeView(web);
            web.destroy();
            web = null;
        }
        super.onDestroy();
    }
}
