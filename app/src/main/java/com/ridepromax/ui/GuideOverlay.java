package com.ridepromax.ui;

import android.app.Dialog;
import android.graphics.Color;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.GradientDrawable;
import android.view.Gravity;
import android.view.ViewGroup;
import android.widget.LinearLayout;
import android.widget.TextView;

import com.ridepromax.R;

/** 10-step walkthrough shown once, right after a NEW account is created. Login never shows it. */
final class GuideOverlay {
    private GuideOverlay() {}

    // icon, title, text, highlighted bottom tab (-1 none) : 0 Home 1 Refer 2 Wallet 3 Rules 4 Profile
    private static final Object[][] STEPS = {
        {R.drawable.ic_check, "Welcome to RidePro", "Your account is ready. This quick tour shows how to use the app.", -1},
        {R.drawable.ic_home, "Home", "Your main screen. It shows your plan and the engine switch.", 0},
        {R.drawable.ic_star, "Buy a plan", "Choose a plan in the Plans tab at the top. The engine switch appears once your plan is active.", 0},
        {R.drawable.ic_shield, "Permissions", "Allow Location, Accessibility, Notification access and Notifications when asked. Without them rides cannot be read.", 0},
        {R.drawable.ic_power, "Engine ON / OFF", "Switch the engine ON and RidePro starts reading ride offers. Switch it OFF and it stops reading.", 0},
        {R.drawable.ic_rules, "Rules", "Pick your vehicle, ride or parcel, pickup and drop distance and the earning you want.", 3},
        {R.drawable.ic_location, "Places", "Add places you never want to go to, and places you prefer. Rides to avoided places will not alert you.", 3},
        {R.drawable.ic_bell, "Ride alerts", "When a ride matches your rules you get an alert. Tap it to open the ride app and accept the ride yourself.", 0},
        {R.drawable.ic_gift, "Refer and earn", "Share your code. When a friend gets enough matched rides you earn a reward. See it in Refer and Wallet.", 1},
        {R.drawable.ic_person, "Profile and help", "Edit your details, read the policies, contact support or log out from Profile.", 4},
    };
    private static final int[] TAB_ICONS = {R.drawable.ic_home, R.drawable.ic_gift, R.drawable.ic_wallet, R.drawable.ic_rules, R.drawable.ic_person};
    private static final String[] TAB_NAMES = {"Home", "Refer", "Wallet", "Rules", "Profile"};

    static void show(ScreenActivity a) {
        Dialog d = new Dialog(a, android.R.style.Theme_Black_NoTitleBar_Fullscreen);
        d.setCancelable(false);
        if (d.getWindow() != null) d.getWindow().setBackgroundDrawable(new ColorDrawable(Color.argb(225, 5, 8, 20)));
        render(a, d, 0);
        try { d.show(); } catch (Exception ignored) { a.store.setGuidePending(false); }
    }

    private static void render(ScreenActivity a, Dialog d, int step) {
        Object[] s = STEPS[step];
        LinearLayout page = new LinearLayout(a);
        page.setOrientation(LinearLayout.VERTICAL);
        page.setGravity(Gravity.CENTER_HORIZONTAL);
        int pad = Ui.dp(a, 20);
        page.setPadding(pad, Ui.dp(a, 60), pad, pad);

        LinearLayout spacer = new LinearLayout(a);
        page.addView(spacer, new LinearLayout.LayoutParams(1, 0, 1f));

        LinearLayout card = new LinearLayout(a);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setGravity(Gravity.CENTER_HORIZONTAL);
        card.setPadding(pad, pad, pad, pad);
        GradientDrawable bg = new GradientDrawable();
        bg.setColor(Ui.col(a, R.color.card)); bg.setCornerRadius(Ui.dp(a, 24)); bg.setStroke(Ui.dp(a, 1), Ui.col(a, R.color.stroke));
        card.setBackground(bg);
        card.addView(Ui.icon(a, (Integer) s[0], 48, R.color.yellow));
        TextView t = Ui.text(a, (String) s[1], 22, R.color.text, true);
        t.setGravity(Gravity.CENTER);
        card.addView(t, Ui.lp(a, 14));
        TextView body = Ui.text(a, (String) s[2], 15, R.color.text_dim, false);
        body.setGravity(Gravity.CENTER);
        card.addView(body, Ui.lp(a, 8));
        card.addView(Ui.dim(a, "Step " + (step + 1) + " of " + STEPS.length), Ui.lp(a, 14));

        LinearLayout btns = new LinearLayout(a);
        btns.setOrientation(LinearLayout.HORIZONTAL);
        boolean last = step == STEPS.length - 1;
        if (!last) btns.addView(Ui.secondary(a, "Skip", () -> finish(a, d)), new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        android.widget.Button next = Ui.primary(a, last ? "Start using RidePro" : "Next", () -> { if (last) finish(a, d); else render(a, d, step + 1); });
        LinearLayout.LayoutParams nl = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, last ? 1f : 1.4f);
        if (!last) nl.setMargins(Ui.dp(a, 10), 0, 0, 0);
        btns.addView(next, nl);
        card.addView(btns, Ui.lp(a, 16));
        page.addView(card, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        // replica of the bottom navigation with the relevant tab lit up
        LinearLayout nav = new LinearLayout(a);
        nav.setOrientation(LinearLayout.HORIZONTAL);
        nav.setPadding(0, Ui.dp(a, 10), 0, Ui.dp(a, 10));
        int hi = (Integer) s[3];
        for (int i = 0; i < TAB_ICONS.length; i++) {
            LinearLayout cell = new LinearLayout(a);
            cell.setOrientation(LinearLayout.VERTICAL);
            cell.setGravity(Gravity.CENTER);
            int col = i == hi ? R.color.yellow : R.color.text_dim;
            cell.addView(Ui.icon(a, TAB_ICONS[i], i == hi ? 30 : 22, col));
            TextView lb = Ui.text(a, TAB_NAMES[i], 11, col, i == hi);
            lb.setGravity(Gravity.CENTER);
            cell.addView(lb);
            if (i == hi) { cell.animate().scaleX(1.12f).scaleY(1.12f).setDuration(500).withEndAction(() -> cell.animate().scaleX(1f).scaleY(1f).setDuration(500).start()).start(); }
            nav.addView(cell, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        }
        page.addView(nav, Ui.lp(a, 18));

        card.setAlpha(0f); card.setTranslationY(Ui.dp(a, 24));
        card.animate().alpha(1f).translationY(0f).setDuration(260).start();
        d.setContentView(page);
    }

    private static void finish(ScreenActivity a, Dialog d) {
        a.store.setGuidePending(false);
        try { d.dismiss(); } catch (Exception ignored) { }
        PermissionPopup.refresh(a);   // after the tour, ask for the permissions that are still missing
    }
}
