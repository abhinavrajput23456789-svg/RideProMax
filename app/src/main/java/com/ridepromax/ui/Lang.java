package com.ridepromax.ui;

import android.app.Activity;
import android.content.Context;
import android.view.View;
import android.view.ViewGroup;
import android.widget.EditText;
import android.widget.TextView;

import com.ridepromax.engine.RideTextParser;

import java.io.BufferedReader;
import java.io.InputStreamReader;
import java.util.ArrayList;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.HashMap;
import java.util.Map;

/** Rider's language for the accepted-ride popup and voice. Empty = not chosen yet. */
final class Lang {
    private Lang() {}
    private static final String[] CODES = {"en", "hi"};
    private static final String[] NAMES = {"English", "हिन्दी"};
    private static final int WITH_WORDS = 2;
    // ride accepted, pickup, drop, rupees
    private static final String[][] WORDS = {
            {"Ride accepted", "Pickup", "Drop", "rupees"},
            {"राइड स्वीकार हो गई", "पिकअप", "ड्रॉप", "रुपये"},
            {"রাইড গ্রহণ করা হয়েছে", "পিকআপ", "ড্রপ", "টাকা"},
            {"राइड स्वीकारली", "पिकअप", "ड्रॉप", "रुपये"},
            {"రైడ్ అంగీకరించబడింది", "పికప్", "డ్రాప్", "రూపాయలు"},
            {"சவாரி ஏற்கப்பட்டது", "பிக்அப்", "இறக்கம்", "ரூபாய்"},
            {"રાઇડ સ્વીકારાઈ", "પિકઅપ", "ડ્રોપ", "રૂપિયા"},
            {"ರೈಡ್ ಸ್ವೀಕರಿಸಲಾಗಿದೆ", "ಪಿಕಪ್", "ಡ್ರಾಪ್", "ರೂಪಾಯಿ"},
            {"റൈഡ് സ്വീകരിച്ചു", "പിക്കപ്പ്", "ഡ്രോപ്പ്", "രൂപ"},
            {"ਰਾਈਡ ਸਵੀਕਾਰ ਹੋ ਗਈ", "ਪਿਕਅੱਪ", "ਡ੍ਰੌਪ", "ਰੁਪਏ"},
            {"ରାଇଡ୍ ଗ୍ରହଣ ହେଲା", "ପିକଅପ୍", "ଡ୍ରପ୍", "ଟଙ୍କା"}};

    static String get(Context c) { String code = c.getSharedPreferences("lang", Context.MODE_PRIVATE).getString("code", "");
        return code.isEmpty() || code.equals("hi") ? code : "en"; }

    static String word(String code, int n) {
        for (int i = 0; i < WITH_WORDS; i++) if (CODES[i].equals(code)) return WORDS[i][n];
        return WORDS[0][n];
    }

    static String speech(String code, RideTextParser.ParsedRide r) {
        String s = word(code, 0) + ". " + Math.round(r.fare) + " " + word(code, 3) + ".";
        if (r.pickupArea != null && !r.pickupArea.isEmpty()) s += " " + word(code, 1) + ", " + r.pickupArea + ".";
        if (r.dropArea != null && !r.dropArea.isEmpty()) s += " " + word(code, 2) + ", " + r.dropArea + ".";
        return s;
    }

    static void choose(Activity a) {
        android.app.Dialog d = new android.app.Dialog(a);
        d.requestWindowFeature(android.view.Window.FEATURE_NO_TITLE);
        d.setCancelable(!get(a).isEmpty());
        android.widget.LinearLayout root = new android.widget.LinearLayout(a);
        root.setOrientation(android.widget.LinearLayout.VERTICAL);
        android.widget.LinearLayout card = Ui.card(a, root);
        card.addView(Ui.text(a, "Choose your language / भाषा चुनें", 18, com.ridepromax.R.color.text, true));
        for (int i = 0; i < NAMES.length; i++) {
            final String code = CODES[i];
            Runnable pick = () -> {
                a.getSharedPreferences("lang", Context.MODE_PRIVATE).edit().putString("code", code).apply();
                d.dismiss();
                a.recreate();
            };
            Ui.add(card, code.equals(get(a)) ? Ui.primary(a, NAMES[i], pick) : Ui.secondary(a, NAMES[i], pick), 10);
        }
        d.setContentView(root);
        if (d.getWindow() != null) d.getWindow().setBackgroundDrawable(new android.graphics.drawable.ColorDrawable(0));
        d.show();
        if (d.getWindow() != null) d.getWindow().setLayout((int) (a.getResources().getDisplayMetrics().widthPixels * 0.9f), ViewGroup.LayoutParams.WRAP_CONTENT);
    }

    static void chooseOnce(Activity a) { if (get(a).isEmpty()) choose(a); }

    /** Screen texts come from assets/lang/<code>.txt ("English|translation"). Missing lines stay in English. */
    static void translate(Context c, View root) {
        String code = get(c);
        Map<String, String> words = new HashMap<>();
        try (BufferedReader in = new BufferedReader(new InputStreamReader(c.getAssets().open("lang/" + code + ".txt"), "UTF-8"))) {
            for (String line; (line = in.readLine()) != null; ) {
                int bar = line.indexOf('|');
                if (bar > 0) words.put(line.substring(0, bar), line.substring(bar + 1));
            }
        } catch (Exception none) { return; }
        List<String[]> shapes = new ArrayList<>();   // lines with {} stand for numbers or names
        for (Map.Entry<String, String> e : words.entrySet()) if (e.getKey().contains("{}")) shapes.add(new String[]{e.getKey(), e.getValue()});
        shapes.sort((x, y) -> y[0].length() - x[0].length());   // most specific first
        walk(root, words, shapes);
        root.getViewTreeObserver().addOnGlobalLayoutListener(() -> walk(root, words, shapes));   // cards that load later
    }

    private static void walk(View v, Map<String, String> words, List<String[]> shapes) {
        if (v instanceof ViewGroup) {
            ViewGroup g = (ViewGroup) v;
            for (int i = 0; i < g.getChildCount(); i++) walk(g.getChildAt(i), words, shapes);
        } else if (v instanceof TextView) {
            TextView t = (TextView) v;
            if (t.getHint() != null) {
                String h = words.get(t.getHint().toString());
                if (h != null) t.setHint(h);
            }
            if (t instanceof EditText) return;   // never change what the rider typed
            String shown = t.getText().toString(), s = words.get(shown);
            for (int i = 0; s == null && i < shapes.size(); i++) s = fill(shown, shapes.get(i));
            if (s != null) t.setText(s);
        }
    }

    private static String fill(String text, String[] shape) {
        String[] parts = shape[0].split("\\{\\}", -1);
        StringBuilder regex = new StringBuilder(Pattern.quote(parts[0]));
        for (int i = 1; i < parts.length; i++) regex.append("(.+?)").append(Pattern.quote(parts[i]));
        Matcher m = Pattern.compile(regex.toString(), Pattern.DOTALL).matcher(text);
        if (!m.matches()) return null;
        String[] out = shape[1].split("\\{\\}", -1);
        StringBuilder r = new StringBuilder(out[0]);
        for (int i = 1; i < out.length; i++) r.append(i <= m.groupCount() ? m.group(i) : "").append(out[i]);
        return r.toString();
    }
}
