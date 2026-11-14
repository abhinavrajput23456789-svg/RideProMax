package com.ridepromax.ui;

import android.Manifest;
import android.content.Intent;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.provider.Settings;
import android.speech.tts.TextToSpeech;
import android.speech.tts.Voice;
import android.view.Gravity;
import android.view.ViewGroup;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import androidx.appcompat.app.AppCompatActivity;

import com.ridepromax.R;
import com.ridepromax.assist.PermissionStatus;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * Step-by-step setup guide with a spoken (Hindi, preferably female) voice. Each permission step has a button that
 * opens the right Android settings page, shows whether Android now says "done", and moves on by itself.
 */
public class VoiceGuideActivity extends AppCompatActivity implements TextToSpeech.OnInitListener {

    private static final int K_INFO = 0, K_NOTIF = 1, K_LOCATION = 2, K_OVERLAY = 3, K_RESTRICTED = 4,
            K_ACCESS = 5, K_LISTENER = 6, K_BATTERY = 7;

    private static final class Step {
        final int icon, kind;
        final String title, text, button;
        Step(int icon, int kind, String title, String text, String button) {
            this.icon = icon; this.kind = kind; this.title = title; this.text = text; this.button = button;
        }
    }

    private final List<Step> steps = new ArrayList<>();
    private int index = 0;
    private boolean doneAtShow = false;

    private TextToSpeech tts;
    private boolean ttsReady = false;
    private boolean muted = false;
    private String pendingSpeech = null;

    private final Handler main = new Handler(Looper.getMainLooper());
    private LinearLayout root;

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        buildSteps();
        root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(Ui.col(this, R.color.bg));
        ScrollView sv = new ScrollView(this);
        sv.setFillViewport(true);
        sv.addView(root, new ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        setContentView(sv);
        try { tts = new TextToSpeech(getApplicationContext(), this); } catch (Throwable e) { tts = null; }
        render();
    }

    private void buildSteps() {
        steps.add(new Step(R.drawable.ic_check, K_INFO, "स्वागत है",
                "नमस्ते! मैं आपकी RidePro गाइड हूँ। मैं आपको एक-एक स्टेप बताऊँगी, ताकि ऐप सही से चालू हो जाए। हर स्टेप पूरा होने पर आगे बढ़िए।", null));
        steps.add(new Step(R.drawable.ic_bell, K_NOTIF, "नोटिफिकेशन की अनुमति",
                "सबसे पहले नोटिफिकेशन की अनुमति दीजिए। नीचे का बटन दबाइए, और स्क्रीन पर \"अनुमति दें\" या \"Allow\" दबाइए।", "अनुमति दीजिए"));
        steps.add(new Step(R.drawable.ic_location, K_LOCATION, "लोकेशन की अनुमति",
                "अब लोकेशन की अनुमति दीजिए। यह ज़रूरी नहीं है, लेकिन इससे ऐप बेहतर काम करता है। बटन दबाइए और \"ऐप इस्तेमाल करते समय\" चुनिए।", "लोकेशन की अनुमति"));
        steps.add(new Step(R.drawable.ic_shield, K_OVERLAY, "दूसरे ऐप्स के ऊपर दिखाना",
                "अब \"दूसरे ऐप्स के ऊपर दिखाएँ\" की अनुमति दीजिए, ताकि तैरता हुआ RidePro आइकन दिखे। बटन दबाइए, लिस्ट में RidePro ढूँढिए, और स्विच ऑन कीजिए।", "सेटिंग खोलिए"));
        if (Build.VERSION.SDK_INT >= 33) {
            steps.add(new Step(R.drawable.ic_shield, K_RESTRICTED, "प्रतिबंधित सेटिंग्स की अनुमति",
                    "अगर अगले स्टेप में एक्सेसिबिलिटी का स्विच धुंधला है और दबता नहीं, तो पहले यह कीजिए। बटन दबाकर ऐप की जानकारी खोलिए। ऊपर दाएँ कोने में तीन बिंदु दबाइए, और \"Allow restricted settings\" यानी \"प्रतिबंधित सेटिंग्स की अनुमति दें\" चुनिए। अगर स्विच पहले से दब रहा है, तो इस स्टेप को छोड़कर आगे बढ़िए।", "ऐप की जानकारी खोलिए"));
        }
        steps.add(new Step(R.drawable.ic_power, K_ACCESS, "एक्सेसिबिलिटी — सबसे ज़रूरी",
                "यह सबसे ज़रूरी स्टेप है। बटन दबाइए। फिर \"डाउनलोड की गई ऐप्स\" या \"Installed apps\" में RidePro खोजिए। उसे दबाइए, स्विच ऑन कीजिए, और \"अनुमति दें\" दबाइए। यही सेवा राइड के ऑफ़र पढ़ती है।", "एक्सेसिबिलिटी खोलिए"));
        steps.add(new Step(R.drawable.ic_bell, K_LISTENER, "नोटिफिकेशन एक्सेस",
                "अब नोटिफिकेशन एक्सेस दीजिए। बटन दबाइए, लिस्ट में RidePro ढूँढिए, स्विच ऑन कीजिए, और \"अनुमति दें\" दबाइए।", "नोटिफिकेशन एक्सेस खोलिए"));
        steps.add(new Step(R.drawable.ic_home, K_BATTERY, "बैटरी की रोक हटाइए",
                "अब बैटरी की रोक हटाइए, वरना फ़ोन ऐप को बंद कर सकता है। बटन दबाइए, RidePro चुनिए, और \"अनियंत्रित\", \"Unrestricted\" या \"ऑप्टिमाइज़ न करें\" चुनिए।", "बैटरी सेटिंग खोलिए"));
        steps.add(new Step(R.drawable.ic_star, K_INFO, "प्लान और इंजन",
                "अब होम स्क्रीन पर जाकर अपना प्लान चालू कीजिए। फिर इंजन का स्विच ऑन कीजिए। इंजन ऑन होने पर ही ऐप राइड के ऑफ़र पढ़ेगा।", null));
        steps.add(new Step(R.drawable.ic_rules, K_INFO, "आपके नियम",
                "आपके लिए नियम पहले से सेट हैं। पिकअप शून्य से डेढ़ किलोमीटर, और ड्रॉप आठ से तीस किलोमीटर। इन्हें बदलना हो तो नीचे Rules टैब में जाइए।", null));
        steps.add(new Step(R.drawable.ic_check, K_INFO, "सब तैयार है",
                "बधाई हो! सब तैयार है। अब Rapido, Uber या Porter का ऐप खोलिए और राइड का इंतज़ार कीजिए। जब राइड आपके नियमों से मिलेगी, RidePro उसे अपने आप स्वीकार कर लेगा। आपकी यात्रा शुभ हो!", null));
    }

    // ------------------------------------------------------------------ status + actions

    private boolean isDone(int kind) {
        try {
            switch (kind) {
                case K_NOTIF: return PermissionStatus.appNotifications(this);
                case K_LOCATION: return PermissionStatus.location(this);
                case K_OVERLAY: return PermissionStatus.overlay(this);
                case K_ACCESS: return PermissionStatus.accessibility(this);
                case K_LISTENER: return PermissionStatus.notificationAccess(this);
                case K_BATTERY: return PermissionStatus.batteryUnrestricted(this);
                default: return true;
            }
        } catch (Throwable t) {
            return false;
        }
    }

    private void doAction(int kind) {
        try {
            switch (kind) {
                case K_NOTIF:
                    if (Build.VERSION.SDK_INT >= 33 && checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != android.content.pm.PackageManager.PERMISSION_GRANTED) {
                        requestPermissions(new String[]{Manifest.permission.POST_NOTIFICATIONS}, 11);
                    } else {
                        startActivity(new Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).putExtra(Settings.EXTRA_APP_PACKAGE, getPackageName()));
                    }
                    break;
                case K_LOCATION:
                    requestPermissions(new String[]{Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION}, 12);
                    break;
                case K_OVERLAY:
                    startActivity(new Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:" + getPackageName())));
                    break;
                case K_RESTRICTED:
                    startActivity(new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:" + getPackageName())));
                    break;
                case K_ACCESS:
                    startActivity(new Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS));
                    break;
                case K_LISTENER:
                    startActivity(new Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS));
                    break;
                case K_BATTERY:
                    startActivity(new Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS));
                    break;
                default:
                    break;
            }
        } catch (Throwable e) {
            try {
                startActivity(new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:" + getPackageName())));
            } catch (Throwable ignored) {
                Ui.toast(this, "Settings khul nahi payi. Phone ki Settings me jaakar RidePro dhundhiye.");
            }
        }
    }

    @Override
    public void onRequestPermissionsResult(int code, String[] perms, int[] results) {
        super.onRequestPermissionsResult(code, perms, results);
        afterReturn();
    }

    @Override
    protected void onResume() {
        super.onResume();
        afterReturn();
    }

    /** Back from a settings page: if this step just became done, say so and move on. */
    private void afterReturn() {
        if (root == null || steps.isEmpty()) return;
        Step s = steps.get(index);
        if (s.kind == K_INFO || s.kind == K_RESTRICTED) return;
        boolean now = isDone(s.kind);
        if (now && !doneAtShow) {
            doneAtShow = true;
            render(false);
            speak("बहुत बढ़िया! यह स्टेप पूरा हो गया।");
            final int at = index;
            main.postDelayed(() -> { if (!isFinishing() && index == at && index < steps.size() - 1) { index++; render(); } }, 2200);
        }
    }

    // ------------------------------------------------------------------ screen

    private void render() { render(true); }

    private void render(boolean speakIntro) {
        root.removeAllViews();
        Step s = steps.get(index);
        doneAtShow = isDone(s.kind);
        int pad = Ui.dp(this, 18);
        root.setPadding(pad, Ui.dp(this, 44), pad, pad);

        root.addView(Ui.dim(this, "स्टेप " + (index + 1) + " / " + steps.size()));

        LinearLayout card = Ui.card(this, root);
        card.setGravity(Gravity.CENTER_HORIZONTAL);
        card.addView(Ui.icon(this, s.icon, 48, R.color.yellow));
        TextView t = Ui.title(this, s.title);
        t.setGravity(Gravity.CENTER);
        card.addView(t, Ui.lp(this, 10));
        TextView body = Ui.text(this, s.text, 17, R.color.text, false);
        body.setGravity(Gravity.CENTER);
        body.setLineSpacing(0f, 1.25f);
        card.addView(body, Ui.lp(this, 12));

        if (s.kind != K_INFO && s.kind != K_RESTRICTED) {
            boolean done = doneAtShow;
            TextView chip = Ui.text(this, done ? "✓ हो गया" : "अभी बाकी है", 15, done ? R.color.green : R.color.yellow, true);
            chip.setGravity(Gravity.CENTER);
            card.addView(chip, Ui.lp(this, 12));
        }

        if (s.button != null) {
            final int kind = s.kind;
            Button act = Ui.primary(this, s.button, () -> doAction(kind));
            root.addView(act, Ui.lp(this, 14));
        }

        root.addView(Ui.secondary(this, "🔊 फिर से सुनिए", () -> { muted = false; speak(steps.get(index).text); }), Ui.lp(this, 10));

        LinearLayout nav = new LinearLayout(this);
        nav.setOrientation(LinearLayout.HORIZONTAL);
        LinearLayout.LayoutParams half = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        half.setMargins(0, 0, Ui.dp(this, 6), 0);
        Button back = Ui.secondary(this, "← पीछे", () -> { if (index > 0) { index--; render(); } });
        back.setEnabled(index > 0);
        nav.addView(back, half);
        boolean last = index == steps.size() - 1;
        Button next = last ? Ui.success(this, "पूरा हुआ", this::finish) : Ui.purple(this, "आगे →", () -> { index++; render(); });
        nav.addView(next, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        root.addView(nav, Ui.lp(this, 10));

        TextView change = Ui.dim(this, "आवाज़ बदलें / भाषा डाउनलोड करें");
        change.setGravity(Gravity.CENTER);
        change.setPadding(0, Ui.dp(this, 14), 0, Ui.dp(this, 6));
        change.setOnClickListener(v -> openVoiceSettings());
        root.addView(change);

        if (speakIntro) speak(s.text);
    }

    private void openVoiceSettings() {
        try {
            startActivity(new Intent("com.android.settings.TTS_SETTINGS"));
        } catch (Throwable e) {
            try { startActivity(new Intent(Settings.ACTION_SETTINGS)); } catch (Throwable ignored) { }
        }
    }

    // ------------------------------------------------------------------ voice

    @Override
    public void onInit(int status) {
        if (status != TextToSpeech.SUCCESS || tts == null) { ttsReady = false; return; }
        try {
            int r = tts.setLanguage(new Locale("hi", "IN"));
            if (r == TextToSpeech.LANG_MISSING_DATA || r == TextToSpeech.LANG_NOT_SUPPORTED) {
                Ui.toast(this, "Is phone me Hindi awaaz nahi hai. Neeche \"आवाज़ बदलें\" se Google Text-to-speech me Hindi download kijiye.");
            }
            pickFemaleVoice();
            tts.setSpeechRate(0.92f);
            tts.setPitch(1.12f);
            ttsReady = true;
            if (pendingSpeech != null) { String p = pendingSpeech; pendingSpeech = null; speak(p); }
        } catch (Throwable e) {
            ttsReady = false;
        }
    }

    /** Picks the best Hindi voice the phone offers, preferring ones labelled female. The final voice depends on the phone's speech engine. */
    private void pickFemaleVoice() {
        try {
            Voice best = null;
            int bestScore = Integer.MIN_VALUE;
            for (Voice v : tts.getVoices()) {
                if (v.getLocale() == null || !"hi".equals(v.getLocale().getLanguage())) continue;
                String n = v.getName().toLowerCase(Locale.ROOT);
                int score = 0;
                if (n.contains("female")) score += 5;
                else if (n.contains("male")) score -= 5;
                if (!v.isNetworkConnectionRequired()) score += 2;
                if (v.getQuality() >= Voice.QUALITY_HIGH) score += 1;
                if (score > bestScore) { bestScore = score; best = v; }
            }
            if (best != null) tts.setVoice(best);
        } catch (Throwable ignored) { }
    }

    private void speak(String text) {
        if (muted || text == null) return;
        if (!ttsReady || tts == null) { pendingSpeech = text; return; }
        try {
            tts.speak(text, TextToSpeech.QUEUE_FLUSH, null, "guide");
        } catch (Throwable ignored) { }
    }

    @Override
    protected void onPause() {
        super.onPause();
        try { if (tts != null) tts.stop(); } catch (Throwable ignored) { }
    }

    @Override
    protected void onDestroy() {
        main.removeCallbacksAndMessages(null);
        try { if (tts != null) { tts.stop(); tts.shutdown(); } } catch (Throwable ignored) { }
        tts = null;
        super.onDestroy();
    }
}
