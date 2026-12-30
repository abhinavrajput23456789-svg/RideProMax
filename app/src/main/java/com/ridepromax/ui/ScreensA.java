package com.ridepromax.ui;

import android.content.Context;
import android.os.Handler;
import android.os.Looper;
import android.text.InputType;
import android.view.Gravity;
import android.widget.Button;
import android.widget.EditText;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.TextView;

import androidx.appcompat.widget.SwitchCompat;

import com.ridepromax.R;
import com.ridepromax.data.DemoStore;
import com.ridepromax.engine.RideRules;

import org.json.JSONObject;

/** Group A: first launch, registration, login, home (screens 1-10). */
final class ScreensA {
    private ScreensA() {}

    static void build(ScreenActivity a, int id, LinearLayout root) {
        Context c = a;
        DemoStore s = a.store;
        switch (id) {
            case 3: {
                String[][] f = {{"Ride rules", "Switch each rule on or off."}, {"Fare filtering", "Minimum fare and fare per km."},
                        {"Pickup distance filtering", "Skip pickups that are too far or too slow."}, {"Ride history", "Every ride with the reason it matched or not."},
                        {"Ride statistics", "See how many rides matched your rules."}, {"Premium plans", "Unlock all filters and full history."}};
                for (String[] r : f) {
                    LinearLayout k = Ui.card(c, root);
                    k.addView(Ui.text(c, r[0], 16, R.color.text, true));
                    k.addView(Ui.dim(c, r[1]), Ui.lp(c, 4));
                }
                Ui.add(root, Ui.primary(c, "Continue", () -> a.go(4)), 18);
                break;
            }
            case 4: {
                for (String p : new String[]{"Rapido", "Uber"}) {
                    LinearLayout k = Ui.card(c, root);
                    k.addView(Ui.text(c, p, 18, R.color.text, true));
                    Ui.kv(c, k, "Instant ride alerts", "Yes");
                    Ui.kv(c, k, "Accepting the ride", "You tap Accept in the app");
                }
                Ui.add(root, Ui.body(c, "RidePro alerts you the moment a ride matches your rules. You then open the ride app and accept it yourself."), 14);
                Ui.add(root, Ui.primary(c, "Continue", () -> a.go(5)), 18);
                break;
            }
            case 5: {
                permissionDashboard(a, c, s, root);
                break;
            }
            case 9: {
                LinearLayout k = Ui.card(c, root);
                k.addView(Ui.title(c, "Account created"));
                Ui.kv(c, k, "Name", s.name());
                Ui.kv(c, k, "Mobile", s.mobile());
                Ui.kv(c, k, "Email", s.email());
                                Ui.kv(c, k, "Account status", "Active");
                Ui.kv(c, k, "Device binding", "This phone");
                Ui.kv(c, k, "Your referral code", s.myCode());
                Ui.add(root, Ui.primary(c, "Continue to Home", () -> a.reset(10)), 18);
                break;
            }
            default: break;
        }
    }

    private static void addRowBtn(Context c, LinearLayout row, Button b) {
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f);
        lp.setMargins(row.getChildCount() == 0 ? 0 : Ui.dp(c, 6), 0, 0, 0);
        row.addView(b, lp);
    }

    private static android.graphics.drawable.GradientDrawable cardBg(Context c) {
        android.graphics.drawable.GradientDrawable g = new android.graphics.drawable.GradientDrawable();
        g.setColor(Ui.col(c, R.color.card));
        g.setCornerRadius(Ui.dp(c, 16));
        g.setStroke(Ui.dp(c, 1), Ui.col(c, R.color.stroke));
        return g;
    }

    // ---------------------------------------------------------------- permission dashboard (screen 5)
    private static void permRow(ScreenActivity act, Context c, LinearLayout root, String title, String why,
                                boolean ok, String actionLabel, Runnable action) {
        LinearLayout k = Ui.card(c, root);
        k.addView(Ui.text(c, (ok ? "Allowed: " : "Not allowed: ") + title, 16, ok ? R.color.green : R.color.red, true));
        k.addView(Ui.dim(c, why), Ui.lp(c, 4));
        Ui.kv(c, k, "Status", ok ? "Enabled" : "Not enabled");
        if (!ok) k.addView(Ui.primary(c, actionLabel, action), Ui.lp(c, 8));
        else k.addView(Ui.secondary(c, "Open settings", action), Ui.lp(c, 8));
    }

    private static void permissionDashboard(ScreenActivity a, Context c, DemoStore s, LinearLayout root) {
        LinearLayout h = Ui.card(c, root);
        h.addView(Ui.title(c, "Permissions & ride assistance"));
        h.addView(Ui.body(c, "RidePro alerts you when a ride matches your rules. You open the ride app and press Accept yourself. Turn on each permission below; nothing is switched on without you."), Ui.lp(c, 6));
        h.addView(Ui.dim(c, "Using this is your own choice. Check the terms of the ride apps you use."), Ui.lp(c, 6));

        android.content.Intent appSettings = new android.content.Intent(android.provider.Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                android.net.Uri.parse("package:" + c.getPackageName()));

        permRow(a, c, root, "Location", "Real GPS so ride distances can be checked against your location.",
                com.ridepromax.assist.PermissionStatus.location(c), "Allow location",
                () -> {
                    if (com.ridepromax.assist.PermissionStatus.location(c)) a.startActivity(appSettings);
                    else a.requestPermissions(new String[]{android.Manifest.permission.ACCESS_FINE_LOCATION,
                            android.Manifest.permission.ACCESS_COARSE_LOCATION}, 4402);
                });
        if (com.ridepromax.assist.PermissionStatus.location(c)) {
            android.location.Location l = com.ridepromax.assist.PermissionStatus.lastLocation(c);
            LinearLayout k = Ui.card(c, root);
            Ui.kv(c, k, "GPS switch", com.ridepromax.assist.PermissionStatus.gpsOn(c) ? "On" : "Off — turn on Location in phone settings");
            if (com.ridepromax.assist.LocationMonitor.hasFix()) {
                long age = com.ridepromax.assist.LocationMonitor.ageSeconds(System.currentTimeMillis());
                Ui.kv(c, k, "Live fix", String.format(java.util.Locale.US, "%.5f, %.5f (±%d m), %d s ago%s", com.ridepromax.assist.LocationMonitor.lat, com.ridepromax.assist.LocationMonitor.lon, Math.round(com.ridepromax.assist.LocationMonitor.accuracyM), age, age > 60 ? " — stale" : ""));
            } else Ui.kv(c, k, "Live updates", com.ridepromax.assist.LocationMonitor.isRunning() ? "Waiting for first fix" : "Off (start monitoring)");
            if (com.ridepromax.assist.LocationMonitor.failure != null) Ui.kv(c, k, "Location problem", com.ridepromax.assist.LocationMonitor.failure);
            Ui.kv(c, k, "Last position", l == null ? "No fix yet" : String.format(java.util.Locale.US, "%.5f, %.5f (±%d m)", l.getLatitude(), l.getLongitude(), Math.round(l.getAccuracy())));
        }
        permRow(a, c, root, "Accessibility", "Reads ride offers in Rapido, Uber, Ola and Porter driver apps and presses Accept when your rules match.",
                com.ridepromax.assist.PermissionStatus.accessibility(c), "Open Accessibility settings",
                () -> Consent.accessibility(a));
        permRow(a, c, root, "Notification access", "Lets RidePro read notifications of supported driver apps only. Other apps' notifications are ignored.",
                com.ridepromax.assist.PermissionStatus.notificationAccess(c), "Open Notification access",
                () -> a.startActivity(new android.content.Intent(android.provider.Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS)));
        permRow(a, c, root, "Display over other apps", "Needed only for the optional floating RidePro icon.",
                com.ridepromax.assist.PermissionStatus.overlay(c), "Allow display over apps",
                () -> a.startActivity(new android.content.Intent(android.provider.Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
                        android.net.Uri.parse("package:" + c.getPackageName()))));
        permRow(a, c, root, "Battery", "Keeps RidePro working when the screen is off.",
                com.ridepromax.assist.PermissionStatus.batteryUnrestricted(c), "Battery settings", () -> Consent.battery(a));
        permRow(a, c, root, "App notifications", "Ride-match alerts, plan and payment updates.",
                com.ridepromax.assist.PermissionStatus.appNotifications(c), "Allow notifications",
                () -> {
                    if (android.os.Build.VERSION.SDK_INT >= 33 && c.checkSelfPermission(android.Manifest.permission.POST_NOTIFICATIONS) != android.content.pm.PackageManager.PERMISSION_GRANTED)
                        a.requestNotificationPermission();
                    else a.startActivity(new android.content.Intent(android.provider.Settings.ACTION_APP_NOTIFICATION_SETTINGS)
                            .putExtra(android.provider.Settings.EXTRA_APP_PACKAGE, c.getPackageName()));
                });

        LinearLayout k = Ui.card(c, root);
        k.addView(Ui.text(c, "Your consent", 16, R.color.text, true));
        SwitchCompat mon = Ui.toggle(c, k, "Watch ride apps for offers", s.consent("monitoring"));
        SwitchCompat al = Ui.toggle(c, k, "Ride match alerts — sound and vibration", s.consent("alerts"));
        SwitchCompat n = Ui.toggle(c, k, "Account notifications — plan, payment and support", s.consent("notifications"));
        SwitchCompat ov = Ui.toggle(c, k, "Floating icon", s.floatingOn() && s.consent("overlay"));
        mon.setOnCheckedChangeListener((bv, on) -> s.setConsent("monitoring", on));
        al.setOnCheckedChangeListener((bv, on) -> { s.setConsent("alerts", on); if (on) a.requestNotificationPermission(); });
        n.setOnCheckedChangeListener((bv, on) -> { s.setConsent("notifications", on); if (on) a.requestNotificationPermission(); });
        ov.setOnCheckedChangeListener((bv, on) -> {
            if (on && !FloatingBubbleService.canDraw(c)) {
                ov.setChecked(false);
                Ui.toast(c, "Allow 'Display over other apps' above first.");
                return;
            }
            s.setConsent("overlay", on);
            s.setFloating(on);
            if (on) FloatingBubbleService.start(c); else FloatingBubbleService.stop(c);
        });
        Ui.add(root, Ui.secondary(c, "Recheck permissions", () -> a.render()), 12);
        Ui.add(root, Ui.primary(c, "Done", () -> { if (s.loggedIn()) a.reset(10); else a.go(6); }), 8);
    }

    static void serverCard(ScreenActivity a, LinearLayout root) {
        Ui.toast(a, "Developer setup is not available in this build.");
    }
}
