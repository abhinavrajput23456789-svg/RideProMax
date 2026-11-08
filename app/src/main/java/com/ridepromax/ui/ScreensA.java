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
            case 1: {
                root.setGravity(Gravity.CENTER_HORIZONTAL);
                ImageView logo = new ImageView(c);
                logo.setImageResource(R.drawable.ridepro_logo);
                logo.setAdjustViewBounds(true);
                root.addView(logo, new LinearLayout.LayoutParams(Ui.dp(c, 240), Ui.dp(c, 170)));
                TextView n = Ui.text(c, "RidePro", 32, R.color.text, true);
                n.setGravity(Gravity.CENTER);
                Ui.add(root, n, 30);
                TextView sub = Ui.text(c, "Auto Ride Assistant", 16, R.color.blue, true);
                sub.setGravity(Gravity.CENTER);
                Ui.add(root, sub, 4);
                TextView tag = Ui.text(c, "Ride Smarter. Earn More.", 16, R.color.yellow, true);
                tag.setGravity(Gravity.CENTER);
                Ui.add(root, tag, 18);
                Ui.add(root, new ProgressBar(c), 36);
                FloatingBubbleService.startIfEnabled(a);
                new Handler(Looper.getMainLooper()).postDelayed(() -> {
                    if (a.isFinishing()) return;
                    a.reset(s.loggedIn() ? 10 : s.onboarded() ? 6 : 2);
                }, 1500);
                break;
            }
            case 2: {
                LinearLayout k = Ui.card(c, root);
                k.addView(Ui.title(c, "Welcome to RidePro"));
                k.addView(Ui.body(c, "Set your own rules for fare, pickup distance and ride type. RidePro checks each ride offer against them and records why it was taken or left."), Ui.lp(c, 10));
                k.addView(Ui.dim(c, "RidePro alerts you the moment a ride matches your rules. You always accept the ride yourself in the ride app."), Ui.lp(c, 10));
                Ui.add(root, Ui.primary(c, "Continue", () -> a.go(3)), 18);
                Ui.add(root, Ui.secondary(c, "Skip", () -> { s.setOnboarded(true); a.reset(6); }), 8);
                break;
            }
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
            case 6: {
                Ui.demoBanner(c, root);
                LinearLayout k = Ui.card(c, root);
                k.addView(Ui.title(c, "Get started"));
                k.addView(Ui.body(c, "• One account per mobile number.\n• Your account stays on this phone until you log out.\n• A referral code is optional."), Ui.lp(c, 10));
                Ui.add(root, Ui.primary(c, "Create Account", () -> { s.setOnboarded(true); a.go(7); }), 18);
                Ui.add(root, Ui.secondary(c, "Login", () -> { s.setOnboarded(true); a.go(8); }), 8);
                break;
            }
            case 7: {
                boolean cfg = com.ridepromax.net.ApiClient.configured(c);
                Ui.banner(c, root, cfg ? "Connected" : "Service is being set up. Please try again later.", cfg ? R.color.green : R.color.yellow);
                LinearLayout k = Ui.card(c, root);
                EditText name = Ui.field(c, k, "Full name", "Your name", InputType.TYPE_TEXT_FLAG_CAP_WORDS, "");
                EditText mob = Ui.field(c, k, "Mobile number", "10-digit number", InputType.TYPE_CLASS_PHONE, "");
                EditText mail = Ui.field(c, k, "Email (choose from this phone)", "Tap the button below", InputType.TYPE_TEXT_VARIATION_EMAIL_ADDRESS, "");
                mail.setFocusable(false);
                mail.setClickable(false);
                k.addView(Ui.secondary(c, "Choose Google account", () -> a.pickEmail(mail::setText)), Ui.lp(c, 8));
                EditText ref = Ui.field(c, k, "Referral code (optional)", "Enter code if you have one", InputType.TYPE_TEXT_FLAG_CAP_CHARACTERS, "");
                TextView msg = Ui.text(c, "", 13, R.color.red, false);
                k.addView(msg, Ui.lp(c, 10));
                k.addView(Ui.dim(c, "Name, mobile and email are required. Referral code is optional."), Ui.lp(c, 6));
                Ui.add(root, Ui.primary(c, "Create account", () -> {
                    String nm = name.getText().toString().trim();
                    String m = DemoStore.normalizeMobile(mob.getText().toString());
                    String em = DemoStore.normalizeEmail(mail.getText().toString());
                    if (nm.length() < 2) { msg.setText("Enter your full name."); return; }
                    if (m == null) { msg.setText("Enter a valid 10-digit Indian mobile number."); return; }
                    if (em == null) { msg.setText("Choose your email using the Google account button."); return; }
                    AuthFlow.register(a, nm, mob.getText().toString().trim(), em, ref.getText().toString().trim(), msg);
                }), 16);
                Ui.add(root, Ui.secondary(c, "I already have an account", () -> a.go(8)), 8);
                break;
            }
            case 8: {
                boolean cfg = com.ridepromax.net.ApiClient.configured(c);
                Ui.banner(c, root, cfg ? "Connected" : "Service is being set up. Please try again later.", cfg ? R.color.green : R.color.yellow);
                LinearLayout k = Ui.card(c, root);
                k.addView(Ui.dim(c, "Log in with your mobile number and email, on the phone you registered with. You stay logged in until you log out yourself."));
                EditText mob = Ui.field(c, k, "Mobile number", "10-digit number", InputType.TYPE_CLASS_PHONE, "");
                EditText mail = Ui.field(c, k, "Email (choose from this phone)", "Tap the button below", InputType.TYPE_TEXT_VARIATION_EMAIL_ADDRESS, "");
                mail.setFocusable(false);
                mail.setClickable(false);
                k.addView(Ui.secondary(c, "Choose Google account", () -> a.pickEmail(mail::setText)), Ui.lp(c, 8));
                TextView msg = Ui.text(c, "", 13, R.color.red, false);
                k.addView(msg, Ui.lp(c, 10));
                Ui.add(root, Ui.primary(c, "Login", () -> {
                    String m = DemoStore.normalizeMobile(mob.getText().toString());
                    String em = DemoStore.normalizeEmail(mail.getText().toString());
                    if (m == null) { msg.setText("Enter a valid 10-digit Indian mobile number."); return; }
                    if (em == null) { msg.setText("Choose your email using the Google account button."); return; }
                    AuthFlow.login(a, mob.getText().toString().trim(), em, msg);
                }), 16);
                Ui.add(root, Ui.secondary(c, "Changed phone? Request account recovery", () -> a.go(43)), 8);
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
            case 10: home(a, root); break;
            default: break;
        }
    }

    private static void home(ScreenActivity a, LinearLayout root) {
        Context c = a;
        DemoStore s = a.store;

        LinearLayout head = new LinearLayout(c);
        head.setOrientation(LinearLayout.HORIZONTAL);
        head.setGravity(Gravity.CENTER_VERTICAL);
        ImageView logo = new ImageView(c);
        logo.setImageResource(R.drawable.ridepro_logo);
        head.addView(logo, new LinearLayout.LayoutParams(Ui.dp(c, 64), Ui.dp(c, 44)));
        TextView t = Ui.text(c, "RidePro", 18, R.color.text, true);
        t.setPadding(Ui.dp(c, 8), 0, 0, 0);
        head.addView(t, new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));
        TextView bell = Ui.text(c, "Alerts", 22, R.color.text, false);
        bell.setOnClickListener(v -> a.go(44));
        head.addView(bell);
        TextView gear = Ui.text(c, "  Settings", 24, R.color.text, false);
        gear.setOnClickListener(v -> a.go(48));
        head.addView(gear);
        Ui.add(root, head, 4);

        Ui.demoBanner(c, root);

        LinearLayout u = Ui.card(c, root);
        u.addView(Ui.text(c, "Hi, " + s.name(), 18, R.color.text, true));
        Ui.kv(c, u, "Account", "Active");
        Ui.kv(c, u, "Subscription", s.subscription());
        Ui.kv(c, u, "Device binding", "This phone");

        RideRules rules = s.rules();
        LinearLayout pl = new LinearLayout(c);
        pl.setOrientation(LinearLayout.HORIZONTAL);
        for (String p : new String[]{"Rapido", "Uber"}) {
            LinearLayout k = new LinearLayout(c);
            k.setOrientation(LinearLayout.VERTICAL);
            k.setPadding(Ui.dp(c, 12), Ui.dp(c, 12), Ui.dp(c, 12), Ui.dp(c, 12));
            k.setBackground(cardBg(c));
            k.addView(Ui.text(c, p, 16, R.color.text, true));
            boolean on = p.equals("Rapido") ? rules.rapidoEnabled : rules.uberEnabled;
            String pk = com.ridepromax.assist.RidePipeline.packageOf(p);
            boolean inst = com.ridepromax.assist.PermissionStatus.installed(c, pk);
            k.addView(Ui.text(c, on ? "Alerts ON" : "Alerts OFF", 12, on ? R.color.green : R.color.text_dim, true));
            k.addView(Ui.dim(c, inst ? "Driver app installed" : "Driver app not found"), Ui.lp(c, 4));
            k.setOnClickListener(v -> a.go(16));
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f);
            lp.setMargins(p.equals("Uber") ? Ui.dp(c, 8) : 0, 0, 0, 0);
            pl.addView(k, lp);
        }
        Ui.add(root, pl, 12);

        int total = 0, acc = 0, rej = 0, skip = 0;
        double est = 0;
        org.json.JSONArray h = s.history();
        for (int i = 0; i < h.length(); i++) {
            JSONObject o = h.optJSONObject(i);
            total++;
            String oc = o.optString("outcome");
            if (oc.equals("MATCHED")) { acc++; est += o.optDouble("fare", 0); }
            else if (oc.equals("REJECTED")) rej++;
            else skip++;
        }
        LinearLayout st = Ui.card(c, root);
        st.addView(Ui.text(c, "Ride statistics", 16, R.color.text, true));
        Ui.kv(c, st, "Evaluated rides", String.valueOf(total));
        Ui.kv(c, st, "Matched your rules", String.valueOf(acc));
        Ui.kv(c, st, "Rejected by rules", String.valueOf(rej));
        Ui.kv(c, st, "Skipped", String.valueOf(skip));
        Ui.kv(c, st, "Total fare of matched rides", "₹" + Math.round(est));
        Ui.kv(c, st, "Actual earnings", "No verified data");

        LinearLayout au = Ui.card(c, root);
        au.addView(Ui.text(c, "Automation", 16, R.color.text, true));
        TextView state = Ui.text(c, s.engineState(), 20, s.engineRunning() ? R.color.green
                : DemoStore.ENGINE_EMERGENCY.equals(s.engineState()) ? R.color.red : R.color.yellow, true);
        au.addView(state, Ui.lp(c, 6));
        org.json.JSONArray ev = s.events();
        au.addView(Ui.dim(c, "Last event: " + (ev.length() > 0 ? ev.optJSONObject(0).optString("text") : "none")), Ui.lp(c, 4));
        au.addView(Ui.dim(c, "Rules: " + rules.summary()), Ui.lp(c, 6));
        LinearLayout row = new LinearLayout(c);
        row.setOrientation(LinearLayout.HORIZONTAL);
        addRowBtn(c, row, Ui.success(c, "Start", () -> { s.setEngineState(DemoStore.ENGINE_RUNNING); a.render(); }));
        addRowBtn(c, row, Ui.secondary(c, "Pause", () -> { s.setEngineState(DemoStore.ENGINE_PAUSED); a.render(); }));
        addRowBtn(c, row, Ui.secondary(c, "Stop", () -> { s.setEngineState(DemoStore.ENGINE_STOPPED); a.render(); }));
        au.addView(row, Ui.lp(c, 10));
        au.addView(Ui.danger(c, "EMERGENCY STOP", () -> { s.setEngineState(DemoStore.ENGINE_EMERGENCY); a.go(13); }), Ui.lp(c, 8));

        Ui.add(root, Ui.text(c, "Quick actions", 16, R.color.text, true), 18);
        String[][] q = {{"Ride Rules", "14"}, {"Smart Filters", "15"}, {"Ride History", "25"}, {"Earnings", "30"},
                {"Referrals", "34"}, {"Subscription", "39"}, {"Ride Monitor", "11"}, {"Rule tester", "18"},
                {"Wallet", "32"}, {"Help & FAQ", "45"}, {"Settings (Theme)", "50"}, {"Language", "49"}, {"About", "56"}, {"Logout", "59"}};
        LinearLayout rowQ = null;
        for (int i = 0; i < q.length; i++) {
            if (i % 2 == 0) {
                rowQ = new LinearLayout(c);
                rowQ.setOrientation(LinearLayout.HORIZONTAL);
                root.addView(rowQ, Ui.lp(c, 8));
            }
            final int target = Integer.parseInt(q[i][1]);
            Button b = Ui.secondary(c, q[i][0], () -> a.go(target));
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f);
            if (i % 2 == 1) lp.setMargins(Ui.dp(c, 8), 0, 0, 0);
            rowQ.addView(b, lp);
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

    // ---------------------------------------------------------------- server address
    static void serverCard(ScreenActivity a, LinearLayout root) {
        Context c = a;
        boolean cfg = com.ridepromax.net.ApiClient.configured(c);
        LinearLayout k = Ui.card(c, root);
        k.addView(Ui.text(c, "Server", 16, R.color.text, true));
        k.addView(Ui.dim(c, cfg ? "Connected address: " + com.ridepromax.net.ApiClient.base(c)
                : "Login and registration need your RidePro server. Enter its address (must start with https:// and end with /api/v1)."), Ui.lp(c, 4));
        EditText f = Ui.field(c, k, "Server address", "https://api.yourdomain.com/api/v1", InputType.TYPE_TEXT_VARIATION_URI, com.ridepromax.net.ApiClient.base(c));
        TextView msg = Ui.text(c, "", 13, R.color.red, false);
        k.addView(msg, Ui.lp(c, 6));
        k.addView(Ui.secondary(c, "Save & test connection", () -> {
            String err = com.ridepromax.net.ApiClient.setBase(c, f.getText().toString());
            if (err != null) { msg.setTextColor(Ui.col(c, R.color.red)); msg.setText(err); return; }
            msg.setTextColor(Ui.col(c, R.color.text_dim)); msg.setText("Testing…");
            com.ridepromax.net.ApiClient.call(c, "GET", "app-config", null, false, r -> {
                if (a.isFinishing() || a.isDestroyed()) return;
                msg.setTextColor(Ui.col(c, r.ok ? R.color.green : R.color.red));
                msg.setText(r.ok ? "Server reachable. You can register / log in now." : "Cannot reach the server: " + r.message);
            });
        }), Ui.lp(c, 6));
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
        permRow(a, c, root, "Accessibility (read-only)", "Lets RidePro read the visible text of Rapido and Uber driver apps ONLY, to compare an offer with your rules. It cannot and does not click anything.",
                com.ridepromax.assist.PermissionStatus.accessibility(c), "Open Accessibility settings",
                () -> a.startActivity(new android.content.Intent(android.provider.Settings.ACTION_ACCESSIBILITY_SETTINGS)));
        permRow(a, c, root, "Notification access", "Lets RidePro read notifications of Rapido and Uber driver apps only. Other apps' notifications are ignored.",
                com.ridepromax.assist.PermissionStatus.notificationAccess(c), "Open Notification access",
                () -> a.startActivity(new android.content.Intent(android.provider.Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS)));
        permRow(a, c, root, "Display over other apps", "Needed only for the optional floating RidePro icon.",
                com.ridepromax.assist.PermissionStatus.overlay(c), "Allow display over apps",
                () -> a.startActivity(new android.content.Intent(android.provider.Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
                        android.net.Uri.parse("package:" + c.getPackageName()))));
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
        SwitchCompat mon = Ui.toggle(c, k, "Watch Rapido / Uber for ride offers", s.consent("monitoring"));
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
}
