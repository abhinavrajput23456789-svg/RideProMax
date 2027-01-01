package com.ridepromax.ui;

import android.content.Context;
import android.os.Handler;
import android.os.Looper;
import android.text.InputType;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.EditText;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

import androidx.appcompat.widget.SwitchCompat;

import com.ridepromax.R;
import com.ridepromax.data.DemoStore;
import android.content.Intent;
import com.ridepromax.data.FreeRides;
import com.ridepromax.data.RideStats;
import com.ridepromax.data.StateReporter;
import com.ridepromax.data.TripMode;
import com.ridepromax.engine.RideRules;
import com.ridepromax.data.Fb;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

/** The RidePro customer screens: splash, welcome, login, register, home, rules, wallet, refer, plans, profile, legal. */
final class ScreensMain {
    private ScreensMain() {}

    static final int[] MAIN = {10, 14, 32, 34, 39, 48};

    static boolean handles(int id) {
        return id == 1 || id == 2 || id == 6 || id == 7 || id == 8 || id == 10 || id == 14 || id == 32 || id == 34
                || id == 39 || id == 40 || id == 48 || id == 57 || id == 58;
    }

    static void build(ScreenActivity a, int id, LinearLayout root) {
        switch (id) {
            case 1: splash(a, root); break;
            case 2: welcome(a, root); break;
            case 6: auth(a, root); break;
            case 7: register(a, root); break;
            case 8: login(a, root); break;
            case 10: home(a, root); break;
            case 14: rules(a, root); break;
            case 32: wallet(a, root); break;
            case 34: refer(a, root); break;
            case 39: ServerScreens.plans(a, root); break;
            case 40: ServerScreens.subscription(a, root); break;
            case 48: profile(a, root); break;
            case 57: legal(a, root, "terms"); break;
            case 58: legal(a, root, "privacy"); break;
            default: break;
        }
    }

    private static String fmt(double v) { return v == Math.rint(v) ? String.valueOf((long) v) : String.valueOf(v); }

    // ------------------------------------------------------------------ launch
    private static void splash(ScreenActivity a, LinearLayout root) {
        Context c = a;
        DemoStore s = a.store;
        root.setGravity(Gravity.CENTER);
        Season season = Season.today();
        SeasonDrawable sky = new SeasonDrawable(season, c.getResources().getDisplayMetrics().density);
        root.setBackground(sky);
        ImageView logo = new ImageView(c);
        logo.setImageResource(R.drawable.ridepro_logo);
        logo.setAdjustViewBounds(true);
        root.addView(logo, new LinearLayout.LayoutParams(Ui.dp(c, 240), Ui.dp(c, 170)));
        TextView n = Ui.text(c, "RidePro", 32, R.color.text, true);
        n.setGravity(Gravity.CENTER);
        n.setTextColor(0xFFFFFFFF);
        Ui.add(root, n, 24);
        TextView hello = Ui.text(c, season.greeting, 20, R.color.yellow, true);
        hello.setTextColor(season.accent);
        hello.setGravity(Gravity.CENTER);
        Ui.add(root, hello, 8);
        if (Motion.enabled(c)) {
            sky.start();
            // the bike rides in from the left, then the name and greeting rise
            logo.setTranslationX(-c.getResources().getDisplayMetrics().widthPixels);
            logo.setRotation(-10f);
            logo.animate().translationX(0f).rotation(0f).setDuration(1000)
                    .setInterpolator(new android.view.animation.OvershootInterpolator(1.1f)).start();
            n.setAlpha(0f); n.setTranslationY(Ui.dp(c, 30));
            n.animate().alpha(1f).translationY(0f).setStartDelay(800).setDuration(500).start();
            hello.setAlpha(0f); hello.setScaleX(0.5f); hello.setScaleY(0.5f);
            hello.animate().alpha(1f).scaleX(1f).scaleY(1f).setStartDelay(1200).setDuration(600).start();
        }
        int hr = java.time.LocalTime.now().getHour();
        TextView wish = Ui.text(c, hr >= 5 && hr < 12 ? "Good morning. Ride safe."
                : hr >= 12 && hr < 17 ? "Good afternoon. Ride safe."
                : hr >= 17 && hr < 22 ? "Good evening. Ride safe."
                : "Night shift. Ride safe.", 14, R.color.text, false);
        wish.setTextColor(0xCCFFFFFF);
        wish.setGravity(Gravity.CENTER);
        Ui.add(root, wish, 8);
        if (Motion.enabled(c)) {
            wish.setAlpha(0f);
            wish.animate().alpha(1f).setStartDelay(1700).setDuration(500).start();
            android.animation.ValueAnimator spread = android.animation.ValueAnimator.ofFloat(0.5f, 0.06f);
            spread.addUpdateListener(v -> n.setLetterSpacing((float) v.getAnimatedValue()));
            spread.setStartDelay(800);
            spread.setDuration(900);
            spread.start();
        }
        if (s.loggedIn() && !Fb.signedIn()) s.logout();   // Firebase session is gone: ask for login again
        Fb.fetchConfig(c, null);
        FloatingBubbleService.startIfEnabled(a);
        new Handler(Looper.getMainLooper()).postDelayed(() -> {
            if (a.isFinishing() || a.isDestroyed()) return;
            a.reset(s.loggedIn() ? 10 : s.onboarded() ? 8 : 2);
        }, 3600);
    }

    private static void welcome(ScreenActivity a, LinearLayout root) {
        Context c = a;
        root.setGravity(Gravity.CENTER_HORIZONTAL);
        ImageView logo = new ImageView(c);
        logo.setImageResource(R.drawable.ridepro_logo);
        logo.setAdjustViewBounds(true);
        Ui.add(root, logo, 30);
        logo.setLayoutParams(new LinearLayout.LayoutParams(Ui.dp(c, 220), Ui.dp(c, 150)));
        TextView t = Ui.text(c, "Welcome to RidePro", 26, R.color.text, true);
        t.setGravity(Gravity.CENTER);
        Ui.add(root, t, 24);
        TextView b = Ui.text(c, "Set your rules once. RidePro watches the ride offers and alerts you when one matches, so you only take rides that are worth it.", 15, R.color.text_dim, false);
        b.setGravity(Gravity.CENTER);
        Ui.add(root, b, 12);
        String[][] pts = {{"Your rules", "Vehicle, distance, earning and places."}, {"Instant alerts", "You accept the ride yourself in the ride app."}, {"Refer and earn", "Rewards when your friends ride."}};
        int[] ic = {R.drawable.ic_rules, R.drawable.ic_bell, R.drawable.ic_gift};
        for (int i = 0; i < pts.length; i++) {
            LinearLayout k = Ui.card(c, root);
            k.setOrientation(LinearLayout.HORIZONTAL);
            k.setGravity(Gravity.CENTER_VERTICAL);
            k.addView(Ui.icon(c, ic[i], 28, R.color.yellow));
            LinearLayout tx = new LinearLayout(c);
            tx.setOrientation(LinearLayout.VERTICAL);
            tx.setPadding(Ui.dp(c, 14), 0, 0, 0);
            tx.addView(Ui.text(c, pts[i][0], 16, R.color.text, true));
            tx.addView(Ui.dim(c, pts[i][1]));
            k.addView(tx);
        }
        Ui.add(root, Ui.primary(c, "Continue", () -> { a.store.setOnboarded(true); a.reset(6); }), 22);
        Motion.enter(root);
    }

    private static void auth(ScreenActivity a, LinearLayout root) {
        Context c = a;
        root.setGravity(Gravity.CENTER_HORIZONTAL);
        ImageView logo = new ImageView(c);
        logo.setImageResource(R.drawable.ridepro_logo);
        logo.setAdjustViewBounds(true);
        root.addView(logo, new LinearLayout.LayoutParams(Ui.dp(c, 200), Ui.dp(c, 140)));
        TextView t = Ui.text(c, "Get started", 24, R.color.text, true);
        t.setGravity(Gravity.CENTER);
        Ui.add(root, t, 20);
        Ui.add(root, Ui.primary(c, "Login", () -> a.go(8)), 24);
        Ui.add(root, Ui.secondary(c, "Create account", () -> a.go(7)), 10);
    }

    private static void emailRow(ScreenActivity a, LinearLayout k, EditText mail) {
        mail.setFocusable(false);
        mail.setClickable(false);
        k.addView(Ui.secondary(a, "Choose Google account", () -> a.pickEmail(mail::setText)), Ui.lp(a, 8));
    }

    private static void register(ScreenActivity a, LinearLayout root) {
        Context c = a;
        DemoStore s = a.store;
        LinearLayout k = Ui.card(c, root);
        k.addView(Ui.title(c, "Create account"));
        LinearLayout form = new LinearLayout(c);
        form.setOrientation(LinearLayout.VERTICAL);
        k.addView(form);
        EditText name = Ui.field(c, form, "Name", "Your name", InputType.TYPE_TEXT_FLAG_CAP_WORDS, "");
        EditText mob = Ui.field(c, form, "Mobile number", "10-digit number", InputType.TYPE_CLASS_PHONE, "");
        EditText mail = Ui.field(c, form, "Email", "Choose from this phone", InputType.TYPE_TEXT_VARIATION_EMAIL_ADDRESS, "");
        emailRow(a, form, mail);
        EditText ref = Ui.field(c, form, "Referral code (optional)", "If you have one", InputType.TYPE_TEXT_FLAG_CAP_CHARACTERS, "");
        // a friend's invite link copies the code; fill it in once the screen is in front (Android only lets the visible app read the clipboard)
        ref.postDelayed(() -> {
            try {
                android.content.ClipboardManager cm = (android.content.ClipboardManager) c.getSystemService(Context.CLIPBOARD_SERVICE);
                if (cm == null || !cm.hasPrimaryClip() || cm.getPrimaryClip() == null || cm.getPrimaryClip().getItemCount() == 0) return;
                CharSequence t = cm.getPrimaryClip().getItemAt(0).getText();
                String code = t == null ? "" : t.toString().trim().toUpperCase(java.util.Locale.ROOT);
                if (ref.getText().length() == 0 && code.matches("RP[A-Z2-9]{6}")) ref.setText(code);
            } catch (Exception ignored) { }
        }, 700);
        TextView msg = Ui.text(c, "", 13, R.color.red, false);
        form.addView(msg, Ui.lp(c, 10));
        Ui.add(form, Ui.primary(c, "Create account", () -> {
            String nm = name.getText().toString().trim();
            String m = DemoStore.normalizeMobile(mob.getText().toString());
            String em = DemoStore.normalizeEmail(mail.getText().toString());
            if (nm.length() < 2) { msg.setText("Enter your name."); return; }
            if (m == null) { msg.setText("Enter a valid 10-digit mobile number."); return; }
            if (em == null) { msg.setText("Choose your email with the Google account button."); return; }
            AuthFlow.register(a, nm, mob.getText().toString().trim(), em, ref.getText().toString().trim(), msg);
        }), 14);
        TextView ex = Ui.text(c, "", 14, R.color.text, false);
        k.addView(ex, Ui.lp(c, 6));
        // a phone that already has an account must log in
        AuthFlow.deviceCheck(a, d -> {
            if (d == null || !d.optBoolean("registered")) return;
            form.setVisibility(View.GONE);
            ex.setText("This phone is already registered.\nMobile: " + d.optString("mobile_hint") + "\nEmail: " + d.optString("email_hint") + "\n\nPlease log in.");
        });
        Ui.add(root, Ui.secondary(c, "I already have an account? Login", () -> a.go(8)), 10);
    }

    private static void login(ScreenActivity a, LinearLayout root) {
        Context c = a;
        LinearLayout k = Ui.card(c, root);
        k.addView(Ui.title(c, "Login"));
        k.addView(Ui.dim(c, "Use the mobile number and email you registered with."), Ui.lp(c, 4));
        EditText mob = Ui.field(c, k, "Mobile number", "10-digit number", InputType.TYPE_CLASS_PHONE, "");
        EditText mail = Ui.field(c, k, "Email", "Choose from this phone", InputType.TYPE_TEXT_VARIATION_EMAIL_ADDRESS, "");
        emailRow(a, k, mail);
        TextView msg = Ui.text(c, "", 13, R.color.red, false);
        k.addView(msg, Ui.lp(c, 10));
        Ui.add(root, Ui.primary(c, "Login", () -> {
            String m = DemoStore.normalizeMobile(mob.getText().toString());
            String em = DemoStore.normalizeEmail(mail.getText().toString());
            if (m == null) { msg.setText("Enter a valid 10-digit mobile number."); return; }
            if (em == null) { msg.setText("Choose your email with the Google account button."); return; }
            AuthFlow.login(a, mob.getText().toString().trim(), em, msg);
        }), 16);
        Ui.add(root, Ui.secondary(c, "I don't have an account", () -> a.go(7)), 8);
        TextView rec = Ui.text(c, "Changed phone? Request account recovery", 13, R.color.blue, false);
        rec.setGravity(Gravity.CENTER);
        rec.setOnClickListener(v -> a.go(43));
        Ui.add(root, rec, 16);
    }

    // ------------------------------------------------------------------ home
    static void setEngine(ScreenActivity a, boolean on) {
        DemoStore s = a.store;
        if (on) {
            if (!FreeRides.canRun(a, s)) { Ui.toast(a, "Buy a plan to turn the engine on."); a.go(39); return; }
            s.setConsent("monitoring", true);
            s.setConsent("alerts", true);
            s.setConsent("notifications", true);
            s.setEngineState(DemoStore.ENGINE_RUNNING);
            PermissionPopup.reset();
            // engine ON brings the floating icon back, even if it was hidden with the red X while OFF
            try { FloatingBubbleService.startIfEnabled(a); } catch (Throwable ignored) { }
        } else {
            s.setEngineState(DemoStore.ENGINE_STOPPED);
        }
    }

    private static void refreshPlan(ScreenActivity a) {
        DemoStore s = a.store;
        if (!s.loggedIn()) return;
        Fb.touch();
        Lang.chooseOnce(a);
        com.ridepromax.assist.PushService.sync();
        // paid but the app was closed before it could confirm: ask the server now, then reload the plan
        if (com.ridepromax.data.Pay.hasPendingOrder(a)) com.ridepromax.data.Pay.recover(a, (r, e) -> {
            if (r != null && r.optBoolean("activated") && !a.isFinishing() && !a.isDestroyed()) refreshPlan(a);
        });
        Fb.refreshPlan(a, (ok, err) -> {
            if (err != null || a.isFinishing() || a.isDestroyed()) return;
            if (Boolean.FALSE.equals(ok)) { AuthFlow.logout(a); return; }
            boolean active = s.planActive();
            if (!active && s.engineRunning() && s.engineRequiresPlan() && !FreeRides.hasLeft(a)) s.setEngineState(DemoStore.ENGINE_STOPPED);
            String sig = active + s.planName() + s.planEnds();
            if (!sig.equals(lastPlanSig) && a.screenId == 10) { lastPlanSig = sig; a.render(); }
            lastPlanSig = sig;
        });
    }

    private static String lastPlanSig = "";

    private static android.content.SharedPreferences.OnSharedPreferenceChangeListener tripListener;
    private static ScreenActivity tripOwner;

    private static void watchTrip(ScreenActivity a) {
        if (tripOwner == a && tripListener != null) return;
        final android.content.SharedPreferences sp = a.getApplicationContext().getSharedPreferences("ridepro_trip", Context.MODE_PRIVATE);
        if (tripListener != null) sp.unregisterOnSharedPreferenceChangeListener(tripListener);
        tripOwner = a;
        tripListener = (p, key) -> {
            ScreenActivity o = tripOwner;
            if (o != null && !o.isFinishing() && !o.isDestroyed() && o.screenId == 10) o.runOnUiThread(o::render);
        };
        sp.registerOnSharedPreferenceChangeListener(tripListener);
        a.getLifecycle().addObserver((androidx.lifecycle.LifecycleEventObserver) (src, ev) -> {
            if (ev == androidx.lifecycle.Lifecycle.Event.ON_DESTROY && tripOwner == a) {
                sp.unregisterOnSharedPreferenceChangeListener(tripListener);
                tripListener = null;
                tripOwner = null;
            }
        });
    }

    private static void home(ScreenActivity a, LinearLayout root) {
        Context c = a;
        DemoStore s = a.store;
        refreshPlan(a);
        Ui.add(root, Ui.text(c, "Hi, " + (s.name().isEmpty() ? "Rider" : s.name()), 20, R.color.text, true), 6);
        UpdateManager.addCard(a, root);

        watchTrip(a);
        FreeRides.sync(c);
        StateReporter.report(c);
        if (!com.ridepromax.assist.PermissionStatus.accessibility(c)) {
            LinearLayout w = Ui.card(c, root);
            w.addView(Ui.text(c, "Accessibility is OFF", 16, R.color.red, true));
            w.addView(Ui.dim(c, "RidePro cannot read or accept rides until it is ON. Phones sometimes switch it off by themselves."), Ui.lp(c, 4));
            w.addView(Ui.primary(c, "Turn it ON", () -> {
                try { c.startActivity(new Intent(android.provider.Settings.ACTION_ACCESSIBILITY_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)); }
                catch (Exception e) { Ui.toast(c, "Open Settings > Accessibility."); }
            }), Ui.lp(c, 10));
        }
        if (TripMode.isActive(c)) {
            LinearLayout k = Ui.card(c, root);
            k.setGravity(Gravity.CENTER_HORIZONTAL);
            ImageView pw = Ui.icon(c, R.drawable.ic_power, 72, R.color.yellow);
            pw.setColorFilter(0xFFFF8A00);
            k.addView(pw);
            TextView st = Ui.text(c, "Trip mode", 22, R.color.yellow, true);
            st.setTextColor(0xFFFF8A00);
            st.setGravity(Gravity.CENTER);
            k.addView(st, Ui.lp(c, 8));
            TextView d = Ui.dim(c, "A trip is running, so RidePro is not picking new rides. Tap End trip when the trip is finished.");
            d.setGravity(Gravity.CENTER);
            k.addView(d, Ui.lp(c, 4));
            k.addView(Ui.primary(c, "End trip", () -> { TripMode.end(c); a.render(); }), Ui.lp(c, 14));
        } else if (!FreeRides.canRun(c, s)) {
            LinearLayout k = Ui.card(c, root);
            k.setGravity(Gravity.CENTER_HORIZONTAL);
            k.addView(Ui.icon(c, R.drawable.ic_star, 44, R.color.yellow));
            TextView t = Ui.text(c, "Buy a plan", 22, R.color.text, true);
            t.setGravity(Gravity.CENTER);
            k.addView(t, Ui.lp(c, 10));
            TextView d = Ui.dim(c, "Choose a plan to start finding rides that match your rules.");
            d.setGravity(Gravity.CENTER);
            k.addView(d, Ui.lp(c, 6));
            k.addView(Ui.primary(c, "See plans", () -> a.reset(39)), Ui.lp(c, 14));
        } else {
            boolean on = s.engineRunning();
            LinearLayout k = Ui.card(c, root);
            k.setGravity(Gravity.CENTER_HORIZONTAL);
            ImageView pw = Ui.icon(c, R.drawable.ic_power, 72, on ? R.color.green : R.color.text_dim);
            k.addView(pw);
            TextView st = Ui.text(c, on ? "Engine ON" : "Engine OFF", 22, on ? R.color.green : R.color.text, true);
            st.setGravity(Gravity.CENTER);
            k.addView(st, Ui.lp(c, 8));
            TextView d = Ui.dim(c, on ? "Reading ride offers and alerting you on a match." : "Switch on to start reading ride offers.");
            d.setGravity(Gravity.CENTER);
            k.addView(d, Ui.lp(c, 4));
            SwitchCompat sw = new SwitchCompat(c);
            sw.setChecked(on);
            sw.setScaleX(1.5f); sw.setScaleY(1.5f);
            sw.setOnCheckedChangeListener((bv, v) -> { if (v == s.engineRunning()) return; setEngine(a, v); a.render(); });
            LinearLayout.LayoutParams sl = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            sl.topMargin = Ui.dp(c, 16); sl.bottomMargin = Ui.dp(c, 6);
            k.addView(sw, sl);
            if (!s.planName().isEmpty()) k.addView(Ui.dim(c, "Plan: " + s.planName() + (s.planEnds().isEmpty() ? "" : " · until " + s.planEnds().split(" ")[0])), Ui.lp(c, 10));
            if (!s.planActive() && FreeRides.left(c) > 0) k.addView(Ui.dim(c, "Free rides left: " + FreeRides.left(c)), Ui.lp(c, 6));
            if (on) k.addView(Ui.secondary(c, "Start trip mode", () -> { TripMode.start(c); a.render(); }), Ui.lp(c, 10));
        }

        int matched = 0, total = 0;
        JSONArray h = s.history();
        for (int i = 0; i < h.length(); i++) { total++; if ("MATCHED".equals(h.optJSONObject(i).optString("outcome"))) matched++; }
        LinearLayout st = Ui.card(c, root);
        Ui.kv(c, st, "Rides checked", String.valueOf(total));
        Ui.kv(c, st, "Matched your rules", String.valueOf(matched));
        Ui.kv(c, st, "Rules", s.rules().summary());

        addTodayAndGuides(a, root);
        addLiveLog(a, root);
        SetupCheck.addCard(a, root);

        Ui.menuRow(c, root, R.drawable.ic_rules, "Edit my rules", () -> a.reset(14));
        Ui.menuRow(c, root, R.drawable.ic_history, "Ride history", () -> a.go(25));
        Ui.menuRow(c, root, R.drawable.ic_gift, "Refer and earn", () -> a.reset(34));

        if (s.guidePending()) new Handler(Looper.getMainLooper()).post(() -> { if (!a.isFinishing()) GuideOverlay.show(a); });
        else new Handler(Looper.getMainLooper()).post(() -> { if (!a.isFinishing()) PermissionPopup.refresh(a); });
    }


    /** Live service log on Home. Refreshes twice a second while visible; tap it to clear. */
    /** Today's numbers (kept on the phone) and the guide video (only when the admin has added a link). */
    private static void addTodayAndGuides(ScreenActivity a, LinearLayout root) {
        Context c = a;
        RideStats t = RideStats.today(c);
        LinearLayout k = Ui.card(c, root);
        k.addView(Ui.text(c, "Today", 16, R.color.text, true));
        Ui.kv(c, k, "Rides checked", String.valueOf(t.checked));
        Ui.kv(c, k, "Accepted", String.valueOf(t.accepted));
        Ui.kv(c, k, "Rejected", String.valueOf(t.rejected));
        if (t.accepted > 0) Ui.kv(c, k, "Fare of accepted rides (estimate)", "₹" + Math.round(t.earned));
        LinearLayout an = Ui.card(c, root);
        an.addView(Ui.text(c, "After a ride is accepted", 16, R.color.text, true));
        SwitchCompat popSw = Ui.toggle(c, an, "Show ride details popup", RideAnnouncer.popupOn(c));
        popSw.setOnCheckedChangeListener((v, on) -> RideAnnouncer.setPopup(c, on));
        SwitchCompat voiceSw = Ui.toggle(c, an, "Speak pickup, drop and fare", RideAnnouncer.voiceOn(c));
        voiceSw.setOnCheckedChangeListener((v, on) -> RideAnnouncer.setVoice(c, on));
        SwitchCompat tripSw = Ui.toggle(c, an, "Go to Trip mode after accepting", TripMode.autoOn(c));
        tripSw.setOnCheckedChangeListener((v, on) -> TripMode.setAuto(c, on));
        an.addView(Ui.secondary(c, "Test voice", () -> RideAnnouncer.testVoice(c)), Ui.lp(c, 8));
        // guide videos have their own screen; the row appears only when the admin has added at least one video
        HomeVideo.refreshConfig(c, () -> { if (!a.isFinishing() && !a.isDestroyed()) a.render(); });
        if (HomeVideo.hasVideos(c)) Ui.menuRow(c, root, R.drawable.ic_star, "Guide videos", () -> a.startActivity(new Intent(a, VideosActivity.class)));
    }

    private static void addLiveLog(ScreenActivity a, LinearLayout root) {
        Context c = a;
        LinearLayout card = Ui.card(c, root);
        card.addView(Ui.text(c, "Live log", 15, R.color.text, true));
        card.addView(Ui.dim(c, "Newest first. Tap to clear."), Ui.lp(c, 2));

        TextView log = Ui.text(c, com.ridepromax.assist.LiveLog.snapshot(), 11, R.color.text_dim, false);
        log.setTypeface(android.graphics.Typeface.MONOSPACE);
        log.setMaxLines(14);
        log.setEllipsize(android.text.TextUtils.TruncateAt.END);
        card.addView(log, Ui.lp(c, 8));
        log.setOnClickListener(v -> { com.ridepromax.assist.LiveLog.clear(); log.setText(com.ridepromax.assist.LiveLog.snapshot()); });

        final Handler h = new Handler(Looper.getMainLooper());
        final long[] seen = {-1L};
        final Runnable[] tick = new Runnable[1];
        tick[0] = () -> {
            long v = com.ridepromax.assist.LiveLog.version();
            if (v != seen[0]) { seen[0] = v; log.setText(com.ridepromax.assist.LiveLog.snapshot()); }
            h.postDelayed(tick[0], 500);
        };
        log.addOnAttachStateChangeListener(new View.OnAttachStateChangeListener() {
            @Override public void onViewAttachedToWindow(View v) { h.removeCallbacks(tick[0]); h.post(tick[0]); }
            @Override public void onViewDetachedFromWindow(View v) { h.removeCallbacks(tick[0]); }
        });
    }

    // ------------------------------------------------------------------ rules
    private static LinearLayout chipRow(Context c, LinearLayout parent) {
        LinearLayout r = new LinearLayout(c);
        r.setOrientation(LinearLayout.HORIZONTAL);
        parent.addView(r, Ui.lp(c, 8));
        return r;
    }

    private static void addChip(Context c, LinearLayout row, String label, Set<String> set) {
        TextView ch = Ui.chip(c, label, set.contains(label), on -> { if (on) set.add(label); else set.remove(label); });
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.setMargins(0, 0, Ui.dp(c, 8), 0);
        row.addView(ch, lp);
    }

    private static double val(EditText e) {
        String t = e.getText().toString().trim();
        if (t.isEmpty()) return Double.NaN;
        try { return Double.parseDouble(t); } catch (Exception x) { return Double.NaN; }
    }

    private static boolean bad(EditText e) {
        return !e.getText().toString().trim().isEmpty() && Double.isNaN(val(e));
    }

    private static SwitchCompat placeList(ScreenActivity a, LinearLayout parent, String title, String hint,
                                          Set<String> on, Set<String> off, boolean listOn) {
        Context c = a;
        LinearLayout k = Ui.card(c, parent);
        SwitchCompat sw = Ui.toggle(c, k, title, listOn);
        sw.setTextSize(16f);
        k.addView(Ui.dim(c, hint), Ui.lp(c, 2));
        LinearLayout body = new LinearLayout(c);
        body.setOrientation(LinearLayout.VERTICAL);
        k.addView(body);
        LinearLayout list = new LinearLayout(c);
        list.setOrientation(LinearLayout.VERTICAL);
        body.addView(list);
        for (String w : new LinkedHashSet<>(on)) addPlaceRow(c, list, on, off, w, true);
        for (String w : new LinkedHashSet<>(off)) addPlaceRow(c, list, on, off, w, false);
        EditText in = Ui.field(c, body, "", "Type a place name", InputType.TYPE_TEXT_FLAG_CAP_WORDS, "");
        body.addView(Ui.secondary(c, "Add place", () -> {
            String w = in.getText().toString().trim();
            if (w.length() < 2) { Ui.toast(c, "Enter a place name."); return; }
            if (on.contains(w) || off.contains(w)) { Ui.toast(c, "Already added."); return; }
            on.add(w);
            addPlaceRow(c, list, on, off, w, true);
            in.setText("");
        }), Ui.lp(c, 8));
        // Whole list OFF: every place in it is ignored, nothing is deleted.
        body.setAlpha(listOn ? 1f : 0.45f);
        sw.setOnCheckedChangeListener((v, checked) -> body.setAlpha(checked ? 1f : 0.45f));
        return sw;
    }

    /** One place with its own ON/OFF switch and a delete cross. */
    private static void addPlaceRow(Context c, LinearLayout list, Set<String> on, Set<String> off, String w, boolean enabled) {
        LinearLayout r = new LinearLayout(c);
        r.setOrientation(LinearLayout.HORIZONTAL);
        r.setGravity(Gravity.CENTER_VERTICAL);
        r.setPadding(0, Ui.dp(c, 4), 0, Ui.dp(c, 4));
        r.addView(Ui.icon(c, R.drawable.ic_pin, 20, R.color.yellow));
        TextView t = Ui.text(c, w, 15, R.color.text, false);
        t.setPadding(Ui.dp(c, 10), 0, 0, 0);
        t.setAlpha(enabled ? 1f : 0.45f);
        r.addView(t, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        SwitchCompat ps = new SwitchCompat(c);
        ps.setChecked(enabled);
        ps.setOnCheckedChangeListener((v, checked) -> {
            if (checked) { off.remove(w); on.add(w); } else { on.remove(w); off.add(w); }
            t.setAlpha(checked ? 1f : 0.45f);
        });
        r.addView(ps);
        ImageView x = Ui.icon(c, R.drawable.ic_close, 22, R.color.text_dim);
        x.setPadding(Ui.dp(c, 10), Ui.dp(c, 6), Ui.dp(c, 6), Ui.dp(c, 6));
        x.setOnClickListener(v -> { on.remove(w); off.remove(w); list.removeView(r); });
        r.addView(x);
        list.addView(r);
    }

    /** Volume-style slider linked to a km box. The rider can slide or tap the box and type. */
    private static void kmSlider(Context c, LinearLayout parent, EditText box, int maxKm) {
        android.widget.SeekBar bar = new android.widget.SeekBar(c);
        bar.setMax(maxKm * 10);
        double start = val(box);
        if (!Double.isNaN(start)) bar.setProgress((int) Math.round(start * 10));
        bar.setOnSeekBarChangeListener(new android.widget.SeekBar.OnSeekBarChangeListener() {
            @Override public void onProgressChanged(android.widget.SeekBar b, int p, boolean fromUser) {
                if (fromUser) box.setText(p == 0 ? "" : (p % 10 == 0 ? String.valueOf(p / 10) : String.valueOf(p / 10.0)));
            }
            @Override public void onStartTrackingTouch(android.widget.SeekBar b) {}
            @Override public void onStopTrackingTouch(android.widget.SeekBar b) {}
        });
        box.addTextChangedListener(new android.text.TextWatcher() {
            @Override public void beforeTextChanged(CharSequence t, int i, int n, int m) {}
            @Override public void onTextChanged(CharSequence t, int i, int n, int m) {}
            @Override public void afterTextChanged(android.text.Editable t) {
                double v = val(box);
                bar.setProgress(Double.isNaN(v) ? 0 : (int) Math.round(v * 10));
            }
        });
        parent.addView(bar, Ui.lp(c, 6));
    }

    private static void rules(ScreenActivity a, LinearLayout root) {
        Context c = a;
        DemoStore s = a.store;
        RideRules r = s.rules();
        Set<String> veh = new LinkedHashSet<>(r.vehicleOn ? r.vehicles : new LinkedHashSet<String>());
        // Places switched OFF one by one are kept here (the rule engine only ever sees the ON ones).
        final android.content.SharedPreferences placePrefs = c.getSharedPreferences("ridepro_places", Context.MODE_PRIVATE);
        Set<String> avoid = new LinkedHashSet<>(r.avoidWords);
        Set<String> prefer = new LinkedHashSet<>(r.destinationWords);
        Set<String> avoidOff = new LinkedHashSet<>(placePrefs.getStringSet("avoid_off", new java.util.HashSet<String>()));
        Set<String> preferOff = new LinkedHashSet<>(placePrefs.getStringSet("prefer_off", new java.util.HashSet<String>()));
        avoidOff.removeAll(avoid);
        preferOff.removeAll(prefer);

        LinearLayout k = Ui.card(c, root);
        k.addView(Ui.text(c, "Vehicle", 16, R.color.text, true));
        k.addView(Ui.dim(c, "Leave all off to accept any vehicle."), Ui.lp(c, 2));
        LinearLayout vr = chipRow(c, k);
        for (String v : new String[]{"Bike", "Auto", "Cab"}) addChip(c, vr, v, veh);
        LinearLayout d = Ui.card(c, root);
        d.addView(Ui.text(c, "Distance", 16, R.color.text, true));
        d.addView(Ui.dim(c, "Leave a box empty to switch that limit off."), Ui.lp(c, 2));
        EditText pMax = Ui.field(c, d, "Pickup distance, maximum (km)", "e.g. 2", InputType.TYPE_CLASS_NUMBER | InputType.TYPE_NUMBER_FLAG_DECIMAL, r.maxPickupKmOn ? fmt(r.maxPickupKm) : "");
        kmSlider(c, d, pMax, 10);
        SwitchCompat noPick = Ui.toggle(c, d, "Accept if pickup distance is not shown", r.allowNoPickup);
        EditText dMin = Ui.field(c, d, "Drop distance, minimum (km)", "e.g. 3", InputType.TYPE_CLASS_NUMBER | InputType.TYPE_NUMBER_FLAG_DECIMAL, r.minTripKmOn ? fmt(r.minTripKm) : "");
        kmSlider(c, d, dMin, 100);
        EditText dMax = Ui.field(c, d, "Drop distance, maximum (km)", "e.g. 15", InputType.TYPE_CLASS_NUMBER | InputType.TYPE_NUMBER_FLAG_DECIMAL, r.maxTripKmOn ? fmt(r.maxTripKm) : "");

        kmSlider(c, d, dMax, 100);
        SwitchCompat noDrop = Ui.toggle(c, d, "Accept if drop distance is not shown", r.allowNoDrop);

        LinearLayout e = Ui.card(c, root);
        SwitchCompat earn = Ui.toggle(c, e, "Only rides in my earning range", r.minFareOn || r.maxFareOn);
        e.addView(Ui.dim(c, "Set the lowest and highest fare (₹) you want."), Ui.lp(c, 2));
        EditText fMin = Ui.field(c, e, "Minimum earning (₹)", "e.g. 80", InputType.TYPE_CLASS_NUMBER | InputType.TYPE_NUMBER_FLAG_DECIMAL, r.minFareOn ? fmt(r.minFare) : "");
        EditText fMax = Ui.field(c, e, "Maximum earning (₹)", "e.g. 500", InputType.TYPE_CLASS_NUMBER | InputType.TYPE_NUMBER_FLAG_DECIMAL, r.maxFareOn ? fmt(r.maxFare) : "");

        SwitchCompat avoidSw = placeList(a, root, "Places to avoid", "Rides going to these places are skipped. Works when the ride app shows the drop place. Each place has its own switch.", avoid, avoidOff, r.avoidOn);
        SwitchCompat preferSw = placeList(a, root, "Places I prefer", "Only rides going to these places match. Each place has its own switch.", prefer, preferOff, r.destinationOn);

        TextView msg = Ui.text(c, "", 13, R.color.red, false);
        Ui.add(root, msg, 10);
        Ui.add(root, Ui.primary(c, "Save rules", () -> {
            if (bad(pMax) || bad(dMin) || bad(dMax) || bad(fMin) || bad(fMax)) { msg.setText("Enter numbers only."); return; }
            RideRules n = s.rules();
            n.vehicleOn = !veh.isEmpty(); n.vehicles = new LinkedHashSet<>(veh.isEmpty() ? java.util.Arrays.asList("Bike", "Auto", "Cab") : veh);
            n.serviceOn = false; n.minPickupKmOn = false;
            n.allowNoPickup = noPick.isChecked(); n.allowNoDrop = noDrop.isChecked();
            n.maxPickupKmOn = !Double.isNaN(val(pMax)); if (n.maxPickupKmOn) n.maxPickupKm = val(pMax);
            n.minTripKmOn = !Double.isNaN(val(dMin)); if (n.minTripKmOn) n.minTripKm = val(dMin);
            n.maxTripKmOn = !Double.isNaN(val(dMax)); if (n.maxTripKmOn) n.maxTripKm = val(dMax);
            boolean eo = earn.isChecked();
            n.minFareOn = eo && !Double.isNaN(val(fMin)); if (n.minFareOn) n.minFare = val(fMin);
            n.maxFareOn = eo && !Double.isNaN(val(fMax)); if (n.maxFareOn) n.maxFare = val(fMax);
            n.avoidWords = new LinkedHashSet<>(avoid); n.avoidOn = avoidSw.isChecked() && !avoid.isEmpty();
            n.destinationWords = new LinkedHashSet<>(prefer); n.destinationOn = preferSw.isChecked() && !prefer.isEmpty();
            List<String> errs = n.validate();
            if (!errs.isEmpty()) { msg.setText(errs.get(0)); return; }
            msg.setText("");
            placePrefs.edit()
                    .putStringSet("avoid_off", new java.util.HashSet<>(avoidOff))
                    .putStringSet("prefer_off", new java.util.HashSet<>(preferOff))
                    .apply();
            s.saveRules(n);
            Ui.toast(c, "Rules saved");
        }), 6);
        Ui.add(root, Ui.secondary(c, "More filters", () -> a.go(15)), 8);
    }

    // ------------------------------------------------------------------ wallet / refer
    private static void wallet(ScreenActivity a, LinearLayout root) { walletBody(a, root); }

    static void walletBody(ScreenActivity a, LinearLayout root) {
        Context c = a;
        DemoStore s = a.store;
        LinearLayout p = Ui.card(c, root);
        p.addView(Ui.text(c, "My plan", 16, R.color.text, true));
        if (s.planActive()) {
            Ui.kv(c, p, "Plan", s.planName());
            Ui.kv(c, p, "Valid until", s.planEnds());
        } else {
            p.addView(Ui.dim(c, "No active plan."), Ui.lp(c, 4));
            p.addView(Ui.primary(c, "Buy a plan", () -> a.reset(39)), Ui.lp(c, 10));
        }
        LinearLayout k = Ui.card(c, root);
        k.addView(Ui.text(c, "Referral rewards", 16, R.color.text, true));
        TextView ld = Ui.dim(c, "Loading...");
        k.addView(ld, Ui.lp(c, 6));
        Fb.myReferrals((arr, err) -> {
            if (a.isFinishing() || a.isDestroyed()) return;
            k.removeView(ld);
            if (err != null) { k.addView(Ui.dim(c, err)); return; }
            double pending = 0, paid = 0;
            for (int i = 0; i < arr.length(); i++) {
                JSONObject r = arr.optJSONObject(i);
                if ("qualified".equals(r.optString("status"))) pending += r.optDouble("reward_amount", 0);
                else if ("paid".equals(r.optString("status"))) paid += r.optDouble("reward_amount", 0);
            }
            Ui.kv(c, k, "Waiting for payment", ServerScreens.money(pending));
            Ui.kv(c, k, "Paid to you", ServerScreens.money(paid));
        });
    }

    private static void refer(ScreenActivity a, LinearLayout root) { referBody(a, root); }

    static void referBody(ScreenActivity a, LinearLayout root) {
        Context c = a;
        DemoStore s = a.store;
        JSONObject rf = s.config().optJSONObject("referral");
        int need = rf == null ? 10 : rf.optInt("rides_required", 10);
        double reward = rf == null ? 0 : rf.optDouble("reward_amount", 0);
        String base = rf == null ? "" : rf.optString("link_base", "");
        String code = s.myCode();
        String link = InviteShare.link(base, code);
        LinearLayout k = Ui.card(c, root);
        k.addView(Ui.dim(c, "Your referral code"));
        k.addView(Ui.text(c, code, 28, R.color.yellow, true), Ui.lp(c, 4));
        k.addView(Ui.dim(c, "When a friend you refer gets " + need + " matched rides, you earn " + ServerScreens.money(reward) + "."), Ui.lp(c, 8));
        k.addView(Ui.dim(c, link), Ui.lp(c, 6));
        k.addView(Ui.primary(c, "Share invite", () -> InviteShare.share(a, code, base)), Ui.lp(c, 12));
        k.addView(Ui.secondary(c, "Copy code", () -> {
            android.content.ClipboardManager cm = (android.content.ClipboardManager) a.getSystemService(Context.CLIPBOARD_SERVICE);
            if (cm != null) cm.setPrimaryClip(android.content.ClipData.newPlainText("code", code));
            Ui.toast(c, "Copied");
        }), Ui.lp(c, 8));
        TextView ld = Ui.dim(c, "Loading...");
        root.addView(ld, Ui.lp(c, 12));
        Fb.myReferrals((arr, err) -> {
            if (a.isFinishing() || a.isDestroyed()) return;
            root.removeView(ld);
            if (err != null) { Ui.card(c, root).addView(Ui.body(c, err)); return; }
            int rewarded = 0;
            for (int i = 0; i < arr.length(); i++) { String st = arr.optJSONObject(i).optString("status"); if (st.equals("qualified") || st.equals("paid")) rewarded++; }
            LinearLayout st = Ui.card(c, root);
            Ui.kv(c, st, "Friends joined", String.valueOf(arr.length()));
            Ui.kv(c, st, "Rewards earned", String.valueOf(rewarded));
            if (arr.length() == 0) return;
            root.addView(Ui.text(c, "People who joined", 16, R.color.text, true), Ui.lp(c, 14));
            for (int i = 0; i < arr.length(); i++) {
                JSONObject x = arr.optJSONObject(i);
                String nm = x.optString("referred_name");
                LinearLayout row = Ui.card(c, root);
                row.addView(Ui.text(c, nm.isEmpty() ? "Friend" : nm, 15, R.color.text, true));
                Ui.kv(c, row, "Joined", ServerScreens.date(x.optLong("created_at")));
                Ui.kv(c, row, "Matched rides", x.optInt("matched_count") + " of " + need);
                Ui.kv(c, row, "Status", x.optString("status"));
            }
        });
    }

    // ------------------------------------------------------------------ profile / legal
    private static void profile(ScreenActivity a, LinearLayout root) {
        Context c = a;
        DemoStore s = a.store;
        LinearLayout k = Ui.card(c, root);
        k.addView(Ui.text(c, s.name().isEmpty() ? "Rider" : s.name(), 20, R.color.text, true));
        Ui.kv(c, k, "Mobile", s.mobile());
        Ui.kv(c, k, "Email", s.email());
        Ui.menuRow(c, root, R.drawable.ic_person, "Edit profile", () -> a.go(41));
        Ui.menuRow(c, root, R.drawable.ic_shield, "Permissions", () -> a.go(5));
        Ui.menuRow(c, root, R.drawable.ic_star, "Language / भाषा", () -> Lang.choose(a));
        Ui.menuRow(c, root, R.drawable.ic_star, "My subscription", () -> a.go(40));
        Ui.menuRow(c, root, R.drawable.ic_bell, "Notifications", () -> a.go(44));
        Ui.menuRow(c, root, R.drawable.ic_history, "Ride history", () -> a.go(25));
        Ui.menuRow(c, root, R.drawable.ic_access, "Help and support", () -> a.go(45));
        Ui.menuRow(c, root, R.drawable.ic_shield, "Terms and conditions", () -> a.go(57));
        Ui.menuRow(c, root, R.drawable.ic_lock, "Privacy policy", () -> a.go(58));
        Ui.menuRow(c, root, R.drawable.ic_check, "Refund policy", () -> ScreenActivity.open(a, 57, "refund"));
        Ui.menuRow(c, root, R.drawable.ic_pin, "About", () -> a.go(56));
        Ui.menuRow(c, root, R.drawable.ic_logout, "Logout", () -> a.go(59));
        Ui.add(root, Ui.secondary(c, "Delete account", () -> a.go(60)), 10);
    }

    private static void legal(ScreenActivity a, LinearLayout root, String which) {
        Context c = a;
        if ("terms".equals(which) && "refund".equals(a.arg)) which = "refund";
        JSONObject l = a.store.config().optJSONObject("legal");
        String text = l == null ? "" : l.optString(which, "");
        if (text.isEmpty()) {
            if ("privacy".equals(which)) text = "Last updated: December 2026.\n\nWhat we collect: your name, mobile number, email, device details, plan and payment records, referral details and basic app status (such as permissions and engine on or off).\n\nAccessibility permission: RidePro reads the text of ride offers in supported ride apps, checks it against your rules and can press or swipe Accept for you. This happens on your phone. You can turn the permission off at any time in phone settings.\n\nServices we use: Google Firebase (account, database, notifications), Razorpay (payments). We do not see or store your UPI PIN or card details.\n\nSupport: messages and screenshots sent to our WhatsApp support may be answered by an automated assistant that uses Google Gemini or Groq. Do not send OTPs, PINs or passwords.\n\nWe do not sell your personal data. To correct or delete your account, use Profile > Delete account or contact support. Records we must keep by law may be retained.";
            else if ("refund".equals(which)) text = "Last updated: December 2026.\n\nIf money was deducted but your plan did not start, we will activate the plan or refund the amount after checking the payment.\n\nA duplicate payment for the same plan is refunded.\n\nUsed or active plans are generally not refunded. Contact support with the payment date, amount and screenshot. Approved refunds go to the original payment method through Razorpay.";
            else text = "Last updated: December 2026.\n\nRidePro is an independent app. It is not affiliated with Rapido, Uber, Ola or Porter.\n\nRidePro can filter ride offers and accept matching ones according to your rules. Ride apps may not allow automatic accepting. Using it can lead to a warning, suspension or block of your driver account, and you use it at your own risk.\n\nWe do not guarantee that every ride will be read or accepted, or any level of earnings. Check each accepted ride and follow traffic laws. Do not use your phone unsafely while driving.\n\nOne account is for one person. Plans are valid for the period shown when you buy them. Referral rewards follow the offer shown in the app. We may suspend accounts that misuse the service.";
        }
        LinearLayout k = Ui.card(c, root);
        k.addView(Ui.text(c, "refund".equals(which) ? "Refund policy" : "privacy".equals(which) ? "Privacy policy" : "Terms and conditions", 18, R.color.text, true));
        k.addView(Ui.body(c, text), Ui.lp(c, 10));
        Ui.add(root, Ui.primary(c, "WhatsApp support", () -> Wa.open(a)), 14);
    }
}
