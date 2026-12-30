package com.ridepromax.ui;

import android.Manifest;
import android.app.Dialog;
import android.content.Intent;
import android.graphics.Color;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.GradientDrawable;
import android.net.Uri;
import android.provider.Settings;
import android.view.Gravity;
import android.view.ViewGroup;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import com.ridepromax.R;
import com.ridepromax.assist.PermissionStatus;

/** Popup on Home listing only the permissions that are still missing. It closes itself when everything is allowed. */
final class PermissionPopup {
    private PermissionPopup() {}

    private static boolean later;       // "Later" hides it until the app is opened again
    private static Dialog dlg;

    static void reset() { later = false; }

    static boolean anyMissing(ScreenActivity a) {
        return !PermissionStatus.location(a) || !PermissionStatus.accessibility(a) || !PermissionStatus.notificationAccess(a)
                || !PermissionStatus.appNotifications(a) || !PermissionStatus.batteryUnrestricted(a) || !PermissionStatus.overlay(a);
    }

    static void refresh(ScreenActivity a) {
        if (!a.store.consent("terms_ok")) { Consent.terms(a); return; }
        if (PermissionStatus.accessibility(a) && !a.store.consent("a11y_disclosure")) { Consent.accessibility(a); return; }
        if (dlg != null) { try { dlg.dismiss(); } catch (Exception ignored) { } dlg = null; }
        if (later || a.isFinishing() || a.isDestroyed() || !anyMissing(a)) return;

        LinearLayout box = new LinearLayout(a);
        box.setOrientation(LinearLayout.VERTICAL);
        int pad = Ui.dp(a, 18);
        box.setPadding(pad, pad, pad, pad);
        GradientDrawable bg = new GradientDrawable();
        bg.setColor(Ui.col(a, R.color.card));
        bg.setCornerRadius(Ui.dp(a, 22));
        bg.setStroke(Ui.dp(a, 1), Ui.col(a, R.color.stroke));
        box.setBackground(bg);

        box.addView(Ui.text(a, "Allow these to start", 20, R.color.text, true));
        box.addView(Ui.dim(a, "RidePro needs these permissions to find rides that match your rules and alert you in time."), Ui.lp(a, 6));

        row(a, box, PermissionStatus.location(a), R.drawable.ic_location, "Location", "Shows where you are while you work.",
                    () -> a.requestPermissions(new String[]{Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION}, 4402));
        row(a, box, PermissionStatus.accessibility(a), R.drawable.ic_access, "Accessibility", "Reads ride offers and presses Accept when your rules match.",
                    () -> Consent.accessibility(a));
        row(a, box, PermissionStatus.notificationAccess(a), R.drawable.ic_bell, "Notification access", "Reads notifications of supported driver apps only.",
                    () -> a.startActivity(new Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS)));
        row(a, box, PermissionStatus.appNotifications(a), R.drawable.ic_bell, "Notifications", "Lets RidePro alert you when a ride matches.",
                    () -> {
                        if (android.os.Build.VERSION.SDK_INT >= 33 && a.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != android.content.pm.PackageManager.PERMISSION_GRANTED)
                            a.requestNotificationPermission();
                        else a.startActivity(new Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).putExtra(Settings.EXTRA_APP_PACKAGE, a.getPackageName()));
                    });
        row(a, box, PermissionStatus.batteryUnrestricted(a), R.drawable.ic_battery, "Battery", "Keeps alerts on time when the screen is off.",
                    () -> Consent.battery(a));

        row(a, box, PermissionStatus.overlay(a), R.drawable.ic_access, "Display over other apps", "Shows the floating RidePro icon.",
                    () -> a.startActivity(new Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:" + a.getPackageName()))));
        box.addView(Ui.secondary(a, "Later", () -> { later = true; if (dlg != null) dlg.dismiss(); }), Ui.lp(a, 14));

        ScrollView sv = new ScrollView(a);
        sv.addView(box);
        Dialog d = new Dialog(a);
        d.requestWindowFeature(android.view.Window.FEATURE_NO_TITLE);
        Lang.translate(a, sv);
        d.setContentView(sv);
        d.setCancelable(false);
        if (d.getWindow() != null) {
            d.getWindow().setBackgroundDrawable(new ColorDrawable(Color.TRANSPARENT));
            d.getWindow().setLayout((int) (a.getResources().getDisplayMetrics().widthPixels * 0.92f), ViewGroup.LayoutParams.WRAP_CONTENT);
            d.getWindow().setGravity(Gravity.CENTER);
            d.getWindow().setWindowAnimations(android.R.style.Animation_Dialog);
        }
        dlg = d;
        try { d.show(); } catch (Exception e) { dlg = null; }
    }

    private static void row(ScreenActivity a, LinearLayout box, boolean ok, int icon, String title, String why, Runnable allow) {
        if (ok) return;
        LinearLayout r = new LinearLayout(a);
        r.setOrientation(LinearLayout.HORIZONTAL);
        r.setGravity(Gravity.CENTER_VERTICAL);
        r.addView(Ui.icon(a, icon, 24, R.color.yellow));
        LinearLayout t = new LinearLayout(a);
        t.setOrientation(LinearLayout.VERTICAL);
        t.setPadding(Ui.dp(a, 12), 0, Ui.dp(a, 8), 0);
        t.addView(Ui.text(a, title, 15, R.color.text, true));
        t.addView(Ui.dim(a, why));
        r.addView(t, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        r.addView(Ui.primary(a, ok ? "✓ On" : "Allow", allow), new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, Ui.dp(a, 44)));
        box.addView(r, Ui.lp(a, 14));
    }
}
