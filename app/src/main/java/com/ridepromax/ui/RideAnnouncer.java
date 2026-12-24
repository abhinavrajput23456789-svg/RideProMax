package com.ridepromax.ui;

import android.content.Context;
import android.content.SharedPreferences;
import android.graphics.PixelFormat;
import android.graphics.drawable.GradientDrawable;
import android.media.AudioAttributes;
import android.os.Handler;
import android.os.Looper;
import android.speech.tts.TextToSpeech;
import android.speech.tts.Voice;
import android.text.TextUtils;
import android.view.Gravity;
import android.view.ViewGroup;
import android.view.WindowManager;
import android.widget.LinearLayout;
import android.widget.TextView;

import com.ridepromax.R;
import com.ridepromax.engine.RideTextParser;

import java.util.Locale;

/**
 * After RidePro presses Accept: a small popup (fare, pickup, drop, distances) and a spoken summary.
 * The popup is an accessibility overlay, so it needs no extra permission. Both can be switched off on Home.
 */
public final class RideAnnouncer implements TextToSpeech.OnInitListener {
    private static final String PREFS = "ridepro_announce";
    private static final long POPUP_MS = 10_000L;

    public static boolean popupOn(Context c) { return c.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getBoolean("popup", true); }
    public static boolean voiceOn(Context c) { return c.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getBoolean("voice", true); }
    public static void setPopup(Context c, boolean on) { c.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putBoolean("popup", on).apply(); }
    public static void setVoice(Context c, boolean on) { c.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putBoolean("voice", on).apply(); }

    private static RideAnnouncer testInstance;

    /** "Test voice" button on Home: speaks a sample ride so the rider can check the voice works on this phone. */
    public static void testVoice(Context c) {
        try {
            if (testInstance != null) testInstance.release();
            final RideAnnouncer t = new RideAnnouncer(c.getApplicationContext(), true);
            testInstance = t;
            RideTextParser.ParsedRide r = new RideTextParser.ParsedRide();
            r.fare = 45; r.pickupDistance = 1.0; r.distance = 2.9;
            r.pickupArea = "Malviya Nagar"; r.dropArea = "MNIT";
            t.pendingSample = r;
        } catch (Throwable e) {
            Ui.toast(c, "Voice could not start on this phone.");
        }
    }

    private final Context ctx;
    private final boolean testMode;
    private final WindowManager wm;
    private final Handler main = new Handler(Looper.getMainLooper());
    private TextToSpeech tts;
    private boolean ttsReady = false;
    private boolean hindi = true;
    private String pendingSpeech;
    private RideTextParser.ParsedRide pendingSample;
    private LinearLayout popup;
    private final Runnable dismiss = this::hidePopup;

    public RideAnnouncer(Context serviceContext) { this(serviceContext, false); }

    private RideAnnouncer(Context c, boolean testMode) {
        this.ctx = c;
        this.testMode = testMode;
        this.wm = (WindowManager) c.getSystemService(Context.WINDOW_SERVICE);
        try { tts = new TextToSpeech(c.getApplicationContext(), this); } catch (Throwable e) { tts = null; }
    }

    // ------------------------------------------------------------------ public

    /** Called on the main thread right after the Accept press. */
    public void onAccepted(String platform, RideTextParser.ParsedRide r) {
        try { if (popupOn(ctx)) showPopup(platform, r); } catch (Throwable ignored) { }
        try { if (voiceOn(ctx)) speak(buildSpeech(r)); } catch (Throwable ignored) { }
    }

    public void release() {
        main.removeCallbacksAndMessages(null);
        hidePopup();
        try { if (tts != null) { tts.stop(); tts.shutdown(); } } catch (Throwable ignored) { }
        tts = null;
        ttsReady = false;
    }

    // ------------------------------------------------------------------ popup

    private void showPopup(String platform, RideTextParser.ParsedRide r) {
        hidePopup();
        int pad = Ui.dp(ctx, 16);
        LinearLayout box = new LinearLayout(ctx);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(pad, pad, pad, pad);
        GradientDrawable bg = new GradientDrawable();
        bg.setColor(Ui.col(ctx, R.color.card));
        bg.setCornerRadius(Ui.dp(ctx, 18));
        bg.setStroke(Ui.dp(ctx, 2), Ui.col(ctx, R.color.green));
        box.setBackground(bg);

        LinearLayout head = new LinearLayout(ctx);
        head.setOrientation(LinearLayout.HORIZONTAL);
        head.setGravity(Gravity.CENTER_VERTICAL);
        TextView ok = Ui.text(ctx, "✓ " + Lang.word(Lang.get(ctx), 0), 16, R.color.green, true);
        head.addView(ok, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        head.addView(Ui.text(ctx, "₹" + money(r.fare), 26, R.color.yellow, true));
        box.addView(head);

        String sub = platform == null ? "" : platform;
        if (r.tip > 0) sub += (sub.isEmpty() ? "" : "  ·  ") + "₹" + money(r.baseFare) + " + ₹" + money(r.tip) + " extra";
        if (!sub.isEmpty()) box.addView(Ui.text(ctx, sub, 13, R.color.text_dim, false));

        addPlace(box, Lang.word(Lang.get(ctx), 1), r.pickupArea, r.pickupPlace, r.pickupDistance, "away");
        addPlace(box, Lang.word(Lang.get(ctx), 2), r.dropArea, r.dropPlace, r.distance, "trip");
        if (com.ridepromax.data.TripMode.autoOn(ctx)) {
            TextView trip = Ui.text(ctx, "Trip mode ON. New rides are paused. Tap the floating icon, then End trip.", 12, R.color.yellow, false);
            trip.setTextColor(0xFFFF8A00);
            LinearLayout.LayoutParams tl = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            tl.topMargin = Ui.dp(ctx, 12);
            box.addView(trip, tl);
        }
        box.setOnClickListener(v -> hidePopup());

        int width = ctx.getResources().getDisplayMetrics().widthPixels - Ui.dp(ctx, 24);
        WindowManager.LayoutParams lp = new WindowManager.LayoutParams(width, WindowManager.LayoutParams.WRAP_CONTENT,
                WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE | WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL,
                PixelFormat.TRANSLUCENT);
        lp.gravity = Gravity.TOP | Gravity.CENTER_HORIZONTAL;
        lp.y = Ui.dp(ctx, 70);
        box.setAlpha(0f);
        box.setTranslationY(-Ui.dp(ctx, 40));
        wm.addView(box, lp);
        box.animate().alpha(1f).translationY(0f).setDuration(260).setInterpolator(new android.view.animation.DecelerateInterpolator()).start();
        popup = box;
        main.postDelayed(dismiss, POPUP_MS);
    }

    private void addPlace(LinearLayout box, String label, String area, String full, double km, String word) {
        String dist = Double.isNaN(km) || km <= 0 ? "" : "  ·  " + km(km) + " km " + word;
        LinearLayout.LayoutParams top = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        top.topMargin = Ui.dp(ctx, 12);
        box.addView(Ui.text(ctx, label + dist, 12, R.color.text_dim, true), top);
        String main = TextUtils.isEmpty(area) ? (TextUtils.isEmpty(full) ? "Place not shown on screen" : full) : area;
        box.addView(Ui.text(ctx, main, 18, R.color.text, true));
        if (!TextUtils.isEmpty(area) && !TextUtils.isEmpty(full)) {
            TextView t = Ui.text(ctx, full.length() > 90 ? full.substring(0, 90) + "…" : full, 12, R.color.text_dim, false);
            t.setMaxLines(2);
            t.setEllipsize(TextUtils.TruncateAt.END);
            box.addView(t);
        }
    }

    private void hidePopup() {
        main.removeCallbacks(dismiss);
        if (popup != null) {
            try { wm.removeView(popup); } catch (Throwable ignored) { }
            popup = null;
        }
    }

    // ------------------------------------------------------------------ voice

    private String buildSpeech(RideTextParser.ParsedRide r) {
        String chosen = Lang.get(ctx);
        if (!chosen.isEmpty()) {
            // no voice installed for that language: speak English
            if (tts != null && ttsReady && tts.isLanguageAvailable(new Locale(chosen, "IN")) < TextToSpeech.LANG_AVAILABLE) chosen = "en";
            return Lang.speech(chosen, r);
        }
        boolean hasPick = !TextUtils.isEmpty(r.pickupArea) || (!Double.isNaN(r.pickupDistance) && r.pickupDistance > 0);
        boolean hasDrop = !TextUtils.isEmpty(r.dropArea) || r.distance > 0;
        StringBuilder sb = new StringBuilder();
        if (hindi) {
            sb.append("राइड एक्सेप्ट हो गई। किराया ").append(money(r.fare)).append(" रुपये। ");
            if (hasPick) {
                sb.append("पिकअप ");
                if (!TextUtils.isEmpty(r.pickupArea)) sb.append(r.pickupArea).append(" से");
                if (!Double.isNaN(r.pickupDistance) && r.pickupDistance > 0) sb.append(", ").append(km(r.pickupDistance)).append(" किलोमीटर दूर");
                sb.append("। ");
            }
            if (hasDrop) {
                sb.append("ड्रॉप ");
                if (!TextUtils.isEmpty(r.dropArea)) sb.append(r.dropArea);
                if (r.distance > 0) sb.append(", ").append(km(r.distance)).append(" किलोमीटर");
                sb.append("। ");
            }
            if (com.ridepromax.data.TripMode.autoOn(ctx)) sb.append("ट्रिप मोड चालू।");
        } else {
            sb.append("Ride accepted. Fare ").append(money(r.fare)).append(" rupees. ");
            if (hasPick) {
                sb.append("Pickup ");
                if (!TextUtils.isEmpty(r.pickupArea)) sb.append("from ").append(r.pickupArea);
                if (!Double.isNaN(r.pickupDistance) && r.pickupDistance > 0) sb.append(", ").append(km(r.pickupDistance)).append(" kilometres away");
                sb.append(". ");
            }
            if (hasDrop) {
                sb.append("Drop ");
                if (!TextUtils.isEmpty(r.dropArea)) sb.append("at ").append(r.dropArea);
                if (r.distance > 0) sb.append(", ").append(km(r.distance)).append(" kilometres");
                sb.append(". ");
            }
            if (com.ridepromax.data.TripMode.autoOn(ctx)) sb.append("Trip mode on.");
        }
        return sb.toString();
    }

    @Override
    public void onInit(int status) {
        if (status != TextToSpeech.SUCCESS || tts == null) {
            ttsReady = false;
            if (testMode) Ui.toast(ctx, "No voice engine found. Install \"Speech Services by Google\" from the Play Store.");
            return;
        }
        try {
            hindi = tts.setLanguage(new Locale("hi", "IN")) >= TextToSpeech.LANG_AVAILABLE;
            if (!hindi) {
                int e = tts.setLanguage(new Locale("en", "IN"));
                if (e < TextToSpeech.LANG_AVAILABLE) tts.setLanguage(Locale.ENGLISH);
                if (testMode) Ui.toast(ctx, "Hindi voice is not installed, so English is used. Install Hindi in Settings > Text-to-speech.");
            }
            pickFemaleVoice(hindi ? "hi" : "en");
            tts.setSpeechRate(1.0f);
            tts.setPitch(1.1f);
            tts.setAudioAttributes(new AudioAttributes.Builder()
                    .setUsage(AudioAttributes.USAGE_MEDIA)
                    .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH).build());
            ttsReady = true;
            if (pendingSample != null) { RideTextParser.ParsedRide s = pendingSample; pendingSample = null; speak(buildSpeech(s)); }
            if (pendingSpeech != null) { String p = pendingSpeech; pendingSpeech = null; speak(p); }
        } catch (Throwable e) {
            ttsReady = false;
        }
    }

    private void pickFemaleVoice(String lang) {
        try {
            Voice best = null;
            int bestScore = Integer.MIN_VALUE;
            for (Voice v : tts.getVoices()) {
                if (v.getLocale() == null || !lang.equals(v.getLocale().getLanguage())) continue;
                String n = v.getName().toLowerCase(Locale.ROOT);
                int score = 0;
                if (n.contains("female")) score += 5; else if (n.contains("male")) score -= 5;
                if (!v.isNetworkConnectionRequired()) score += 2;
                if (score > bestScore) { bestScore = score; best = v; }
            }
            if (best != null) tts.setVoice(best);
        } catch (Throwable ignored) { }
    }

    private void speak(String text) {
        if (text == null || text.isEmpty()) return;
        if (!ttsReady || tts == null) { pendingSpeech = text; return; }
        try {
            String l = Lang.get(ctx);
            if (!l.isEmpty()) tts.setLanguage(new Locale(l, "IN"));
        } catch (Throwable ignored) { }
        try { tts.speak(text, TextToSpeech.QUEUE_FLUSH, null, "ride"); } catch (Throwable ignored) { }
    }

    // ------------------------------------------------------------------ formatting

    private static String money(double v) { return String.valueOf(Math.round(v)); }

    private static String km(double d) {
        return d == Math.rint(d) ? String.valueOf((long) d) : String.format(Locale.US, "%.1f", d);
    }
}
