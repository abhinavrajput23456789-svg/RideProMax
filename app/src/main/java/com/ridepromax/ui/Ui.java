package com.ridepromax.ui;

import android.content.Context;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.text.InputType;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.Button;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

import androidx.appcompat.widget.SwitchCompat;
import androidx.core.content.ContextCompat;

import com.ridepromax.R;

/** Shared UI building blocks. Every screen is assembled from these, so styling lives in one place. */
public final class Ui {
    private Ui() {}

    public static int dp(Context c, int v) {
        return Math.round(v * c.getResources().getDisplayMetrics().density);
    }

    public static int col(Context c, int res) {
        if (res == R.color.yellow) return Season.today().accent;
        return ContextCompat.getColor(c, res);
    }

    private static GradientDrawable box(Context c, int fill, int stroke, int radiusDp) {
        GradientDrawable g = new GradientDrawable();
        g.setColor(col(c, fill));
        g.setCornerRadius(dp(c, radiusDp));
        if (stroke != 0) g.setStroke(dp(c, 1), col(c, stroke));
        return g;
    }

    public static LinearLayout.LayoutParams lp(Context c, int topDp) {
        LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT);
        p.topMargin = dp(c, topDp);
        return p;
    }

    public static TextView text(Context c, String s, int sp, int colorRes, boolean bold) {
        TextView t = new TextView(c);
        t.setText(s);
        t.setTextSize(sp);
        t.setTextColor(col(c, colorRes));
        if (bold) t.setTypeface(Typeface.DEFAULT_BOLD);
        return t;
    }

    public static TextView title(Context c, String s) { return text(c, s, 22, R.color.text, true); }
    public static TextView body(Context c, String s) { return text(c, s, 15, R.color.text, false); }
    public static TextView dim(Context c, String s) { return text(c, s, 13, R.color.text_dim, false); }

    public static LinearLayout card(Context c, LinearLayout parent) {
        LinearLayout l = new LinearLayout(c);
        l.setOrientation(LinearLayout.VERTICAL);
        l.setPadding(dp(c, 16), dp(c, 14), dp(c, 16), dp(c, 14));
        l.setBackground(box(c, R.color.card, R.color.stroke, 16));
        parent.addView(l, lp(c, 12));
        return l;
    }

    public static void add(LinearLayout parent, View v, int topDp) {
        parent.addView(v, lp(parent.getContext(), topDp));
    }

    /** A coloured pill-shaped notice, used for DEMO DATA and "not connected" labels. */
    public static TextView banner(Context c, LinearLayout parent, String s, int colorRes) {
        TextView t = text(c, s, 12, R.color.on_yellow, true);
        t.setPadding(dp(c, 12), dp(c, 8), dp(c, 12), dp(c, 8));
        GradientDrawable g = new GradientDrawable();
        g.setColor(col(c, colorRes));
        g.setCornerRadius(dp(c, 10));
        t.setBackground(g);
        parent.addView(t, lp(c, 10));
        return t;
    }

    public static void demoBanner(Context c, LinearLayout parent) {
        // intentionally empty: real rides are labelled per row; no blanket "demo" banner
    }

    private static Button button(Context c, String s, int fill, int textColor, int stroke, Runnable r) {
        Button b = new Button(c);
        b.setText(s);
        b.setAllCaps(false);
        b.setTextSize(15);
        b.setTypeface(Typeface.DEFAULT_BOLD);
        b.setTextColor(col(c, textColor));
        b.setBackground(box(c, fill, stroke, 14));
        b.setMinHeight(dp(c, 48));
        b.setOnClickListener(v -> r.run());
        Motion.pressFeedback(b);
        return b;
    }

    public static Button primary(Context c, String s, Runnable r) { return button(c, s, R.color.yellow, R.color.on_yellow, 0, r); }
    public static Button secondary(Context c, String s, Runnable r) { return button(c, s, R.color.card_alt, R.color.text, R.color.stroke, r); }
    public static Button purple(Context c, String s, Runnable r) { return button(c, s, R.color.purple, android.R.color.white, 0, r); }
    public static Button danger(Context c, String s, Runnable r) { return button(c, s, R.color.red, android.R.color.white, 0, r); }
    public static Button success(Context c, String s, Runnable r) { return button(c, s, R.color.green, android.R.color.white, 0, r); }

    public static void kv(Context c, LinearLayout parent, String k, String v) {
        LinearLayout row = new LinearLayout(c);
        row.setOrientation(LinearLayout.HORIZONTAL);
        TextView a = dim(c, k);
        TextView b = text(c, v, 14, R.color.text, true);
        b.setGravity(Gravity.END);
        row.addView(a, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        row.addView(b, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1.4f));
        parent.addView(row, lp(c, 8));
    }

    public static EditText field(Context c, LinearLayout parent, String label, String hint, int inputType, String initial) {
        parent.addView(dim(c, label), lp(c, 12));
        EditText e = new EditText(c);
        e.setHint(hint);
        if ((inputType & InputType.TYPE_MASK_CLASS) == 0) inputType |= InputType.TYPE_CLASS_TEXT;
        e.setInputType(inputType);
        e.setSingleLine(true);
        e.setText(initial == null ? "" : initial);
        e.setTextColor(col(c, R.color.text));
        e.setHintTextColor(col(c, R.color.text_dim));
        e.setPadding(dp(c, 14), dp(c, 12), dp(c, 14), dp(c, 12));
        e.setBackground(box(c, R.color.card_alt, R.color.stroke, 12));
        parent.addView(e, lp(c, 4));
        return e;
    }

    public static EditText numberField(Context c, LinearLayout parent, String label, double initial) {
        String s = initial == Math.rint(initial) ? String.valueOf((long) initial) : String.valueOf(initial);
        return field(c, parent, label, "", InputType.TYPE_CLASS_NUMBER | InputType.TYPE_NUMBER_FLAG_DECIMAL, s);
    }

    public static SwitchCompat toggle(Context c, LinearLayout parent, String label, boolean on) {
        SwitchCompat s = new SwitchCompat(c);
        s.setText(label);
        s.setTextColor(col(c, R.color.text));
        s.setChecked(on);
        s.setPadding(0, dp(c, 8), 0, dp(c, 8));
        parent.addView(s, lp(c, 6));
        return s;
    }

    public static double num(EditText e, double fallback) {
        try {
            return Double.parseDouble(e.getText().toString().trim());
        } catch (NumberFormatException ex) {
            return fallback;
        }
    }

    public static void toast(Context c, String s) {
        Toast.makeText(c, s, Toast.LENGTH_SHORT).show();
    }

    // ---- vector icons, chips, menu rows (no emoji anywhere) ----
    public static android.widget.ImageView icon(Context c, int res, int sizeDp, int colorRes) {
        android.widget.ImageView v = new android.widget.ImageView(c);
        v.setImageResource(res);
        v.setColorFilter(col(c, colorRes));
        v.setLayoutParams(new LinearLayout.LayoutParams(dp(c, sizeDp), dp(c, sizeDp)));
        return v;
    }

    public static void styleChip(TextView t, boolean on) {
        Context c = t.getContext();
        android.graphics.drawable.GradientDrawable d = new android.graphics.drawable.GradientDrawable();
        d.setCornerRadius(dp(c, 20));
        d.setColor(col(c, on ? R.color.yellow : R.color.card_alt));
        d.setStroke(dp(c, 1), col(c, on ? R.color.yellow : R.color.stroke));
        t.setBackground(d);
        t.setTextColor(col(c, on ? R.color.on_yellow : R.color.text));
    }

    /** Toggle chip. The caller's runnable runs after the chip has flipped; state() tells whether it is now on. */
    public static TextView chip(Context c, String label, boolean on, java.util.function.Consumer<Boolean> onChange) {
        TextView t = text(c, label, 14, R.color.text, true);
        t.setPadding(dp(c, 16), dp(c, 8), dp(c, 16), dp(c, 8));
        t.setTag(on);
        styleChip(t, on);
        t.setOnClickListener(v -> {
            boolean now = !Boolean.TRUE.equals(t.getTag());
            t.setTag(now);
            styleChip(t, now);
            v.performHapticFeedback(android.view.HapticFeedbackConstants.VIRTUAL_KEY);
            onChange.accept(now);
        });
        return t;
    }

    public static LinearLayout menuRow(Context c, LinearLayout parent, int iconRes, String label, Runnable r) {
        LinearLayout row = new LinearLayout(c);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(android.view.Gravity.CENTER_VERTICAL);
        row.setPadding(dp(c, 14), dp(c, 14), dp(c, 14), dp(c, 14));
        android.graphics.drawable.GradientDrawable d = new android.graphics.drawable.GradientDrawable();
        d.setCornerRadius(dp(c, 14)); d.setColor(col(c, R.color.card)); d.setStroke(dp(c, 1), col(c, R.color.stroke));
        row.setBackground(d);
        row.addView(icon(c, iconRes, 22, R.color.yellow));
        TextView t = text(c, label, 16, R.color.text, false);
        t.setPadding(dp(c, 14), 0, 0, 0);
        row.addView(t, new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));
        row.addView(icon(c, R.drawable.ic_chevron, 20, R.color.text_dim));
        row.setOnClickListener(v -> { v.performHapticFeedback(android.view.HapticFeedbackConstants.VIRTUAL_KEY); r.run(); });
        add(parent, row, 8);
        return row;
    }
}
