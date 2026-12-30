package com.ridepromax.ui;

import android.content.Context;
import android.text.InputType;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.TextView;

import androidx.appcompat.widget.SwitchCompat;

import com.ridepromax.R;
import com.ridepromax.data.DemoStore;
import com.ridepromax.engine.Decision;
import com.ridepromax.engine.LatencyStats;
import com.ridepromax.engine.OfferGuard;
import com.ridepromax.engine.RideRequest;
import com.ridepromax.engine.RideRules;
import com.ridepromax.engine.RideSimulator;
import com.ridepromax.engine.RuleEngine;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.Calendar;
import java.util.LinkedHashSet;
import java.util.List;

/** Group B: ride assistant core (screens 11-20). */
final class ScreensB {
    private ScreensB() {}
    private static final RideSimulator SIM = new RideSimulator(System.nanoTime());
    private static final OfferGuard GUARD = new OfferGuard(15000);

    static void build(ScreenActivity a, int id, LinearLayout root) {
        Context c = a;
        DemoStore s = a.store;
        switch (id) {
            case 11: {
                boolean acc = com.ridepromax.assist.PermissionStatus.accessibility(c);
                boolean nl = com.ridepromax.assist.PermissionStatus.notificationAccess(c);
                boolean watching = s.consent("monitoring") && s.engineRunning() && (acc || nl);
                Ui.banner(c, root, watching ? "Watching Rapido / Uber for ride offers" : "Not watching — turn on permissions and press Start", watching ? R.color.green : R.color.yellow);
                LinearLayout k = Ui.card(c, root);
                k.addView(Ui.dim(c, "Ride assistance state"));
                k.addView(Ui.text(c, s.engineState(), 22, s.engineRunning() ? R.color.green : R.color.yellow, true));
                k.addView(Ui.dim(c, "Rules: " + s.rules().summary()), Ui.lp(c, 8));
                Ui.kv(c, k, "Notification source", nl ? "Enabled" : "Off");
                Ui.kv(c, k, "Screen source (read-only)", acc ? "Enabled" : "Off");
                Ui.kv(c, k, "Rapido driver app", com.ridepromax.assist.PermissionStatus.installed(c, com.ridepromax.assist.RidePipeline.PKG_RAPIDO) ? "Installed" : "Not installed");
                Ui.kv(c, k, "Uber driver app", com.ridepromax.assist.PermissionStatus.installed(c, com.ridepromax.assist.RidePipeline.PKG_UBER) ? "Installed" : "Not installed");
                Ui.add(root, Ui.primary(c, "Permissions", () -> a.go(5)), 14);
                Ui.add(root, Ui.secondary(c, "Open Rapido", () -> openApp(c, com.ridepromax.assist.RidePipeline.PKG_RAPIDO)), 8);
                Ui.add(root, Ui.secondary(c, "Open Uber Driver", () -> openApp(c, com.ridepromax.assist.RidePipeline.PKG_UBER)), 8);
                Ui.add(root, Ui.secondary(c, "Test with a ride I type in (not real)", () -> a.go(18)), 8);
                Ui.add(root, Ui.secondary(c, "Automation status", () -> a.go(12)), 8);
                if (s.history().length() == 0) Ui.add(root, Ui.dim(c, "Waiting for supported ride information."), 12);
                Ui.add(root, Ui.text(c, "Latest decisions", 16, R.color.text, true), 18);
                historyList(a, root, "All", "All", 5);
                break;
            }
            case 12: {
                LinearLayout k = Ui.card(c, root);
                k.addView(Ui.dim(c, "Current status"));
                k.addView(Ui.text(c, s.engineState(), 24, s.engineRunning() ? R.color.green : R.color.yellow, true));
                Ui.kv(c, k, "Mode", "Auto accept by your rules");
                SwitchCompat fl = Ui.toggle(c, k, "Floating RidePro icon (shows over other apps)", s.floatingOn());
                fl.setOnCheckedChangeListener((bv, on) -> {
                    if (on && !FloatingBubbleService.canDraw(c)) {
                        fl.setChecked(false);
                        Ui.toast(c, "Allow 'Display over other apps' for RidePro, come back and switch this on again.");
                        a.startActivity(new android.content.Intent(android.provider.Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
                                android.net.Uri.parse("package:" + c.getPackageName())));
                        return;
                    }
                    s.setFloating(on);
                    if (on) FloatingBubbleService.start(c); else FloatingBubbleService.stop(c);
                });
                Ui.add(root, Ui.secondary(c, "Permissions & consent", () -> a.go(5)), 14);
                Ui.add(root, Ui.success(c, "Start", () -> { if (!Gate.issues(c).isEmpty()) { Ui.toast(c, "Allow all permissions first."); a.go(10); return; } s.setEngineState(DemoStore.ENGINE_RUNNING); FloatingBubbleService.refresh(c); a.render(); }), 8);
                Ui.add(root, Ui.secondary(c, "Pause", () -> { s.setEngineState(DemoStore.ENGINE_PAUSED); FloatingBubbleService.refresh(c); a.render(); }), 8);
                Ui.add(root, Ui.secondary(c, "Stop", () -> { s.setEngineState(DemoStore.ENGINE_STOPPED); FloatingBubbleService.refresh(c); a.render(); }), 8);
                Ui.add(root, Ui.danger(c, "Emergency Stop", () -> { s.setEngineState(DemoStore.ENGINE_EMERGENCY); FloatingBubbleService.refresh(c); a.go(13); }), 8);
                break;
            }
            case 13: {
                boolean stopped = DemoStore.ENGINE_EMERGENCY.equals(s.engineState());
                LinearLayout k = Ui.card(c, root);
                k.addView(Ui.text(c, stopped ? "Everything is stopped" : "Automation is not in emergency stop", 20, stopped ? R.color.red : R.color.text, true));
                k.addView(Ui.dim(c, "Emergency Stop halts all rule evaluation immediately. Nothing is evaluated until you resume."), Ui.lp(c, 8));
                if (!stopped) Ui.add(root, Ui.danger(c, "EMERGENCY STOP", () -> { s.setEngineState(DemoStore.ENGINE_EMERGENCY); a.render(); }), 16);
                else Ui.add(root, Ui.primary(c, "Resume (set to Stopped)", () -> { s.setEngineState(DemoStore.ENGINE_STOPPED); a.render(); }), 16);
                Ui.add(root, Ui.secondary(c, "Back to Home", () -> a.reset(10)), 8);
                break;
            }
            case 14: rulesScreen(a, root); break;
            case 15: filtersScreen(a, root); break;
            case 16: {
                RideRules r = s.rules();
                LinearLayout k = Ui.card(c, root);
                SwitchCompat rap = Ui.toggle(c, k, "Rapido", r.rapidoEnabled);
                SwitchCompat ub = Ui.toggle(c, k, "Uber", r.uberEnabled);
                SwitchCompat ola = Ui.toggle(c, k, "Ola (no reader yet)", r.olaEnabled);
                SwitchCompat por = Ui.toggle(c, k, "Porter (no reader yet)", r.porterEnabled);
                k.addView(Ui.dim(c, "Rules only use data the ride app actually shows. If a value is missing (for example rating), that rule says not provided and the ride is not matched."), Ui.lp(c, 10));
                Ui.add(root, Ui.primary(c, "Save", () -> {
                    r.rapidoEnabled = rap.isChecked();
                    r.uberEnabled = ub.isChecked();
                    r.olaEnabled = ola.isChecked();
                    r.porterEnabled = por.isChecked();
                    s.saveRules(r);
                    Ui.toast(c, "Saved");
                    a.finish();
                }), 16);
                break;
            }
            case 17: {
                RideRules r = s.rules();
                LinearLayout k = Ui.card(c, root);
                SwitchCompat on = Ui.toggle(c, k, "Only evaluate rides during these hours", r.hoursOn);
                EditText st = Ui.numberField(c, k, "Start hour (0-23, inclusive)", r.startHour);
                EditText en = Ui.numberField(c, k, "End hour (0-24, exclusive)", r.endHour);
                k.addView(Ui.dim(c, "A window like 20 → 4 crosses midnight."), Ui.lp(c, 8));
                TextView msg = Ui.text(c, "", 13, R.color.red, false);
                k.addView(msg, Ui.lp(c, 8));
                Ui.add(root, Ui.primary(c, "Save schedule", () -> {
                    r.hoursOn = on.isChecked();
                    r.startHour = (int) Ui.num(st, r.startHour);
                    r.endHour = (int) Ui.num(en, r.endHour);
                    List<String> err = r.validate();
                    if (!err.isEmpty()) { msg.setText(err.get(0)); return; }
                    s.saveRules(r);
                    Ui.toast(c, "Saved");
                    a.finish();
                }), 16);
                break;
            }
            case 18: {
                Ui.banner(c, root, "RULE TESTER — you enter the numbers; this is not a real ride offer", R.color.yellow);
                RideRequest cur = s.lastRide();
                LinearLayout k = Ui.card(c, root);
                k.addView(Ui.dim(c, "Type the details of a ride offer you saw and check whether your rules would take it."));
                EditText plat = Ui.field(c, k, "Platform (Rapido, Uber, Ola, Porter)", "Rapido", InputType.TYPE_CLASS_TEXT, "Rapido");
                EditText cat = Ui.field(c, k, "Category (Bike, Auto, Cab, Parcel)", "Bike", InputType.TYPE_CLASS_TEXT, "Bike");
                EditText fare = Ui.numberField(c, k, "Fare (₹)", 80);
                EditText pk = Ui.numberField(c, k, "Pickup distance (km)", 1);
                EditText pm = Ui.numberField(c, k, "Pickup time (min)", 4);
                EditText tk = Ui.numberField(c, k, "Trip distance (km)", 5);
                TextView msg = Ui.text(c, "", 13, R.color.red, false);
                k.addView(msg, Ui.lp(c, 8));
                Ui.add(root, Ui.primary(c, "Check against my rules", () -> {
                    String pl = plat.getText().toString().trim(), ct = cat.getText().toString().trim();
                    java.util.List<String> okP = java.util.Arrays.asList("Rapido", "Uber", "Ola", "Porter");
                    java.util.List<String> okC = java.util.Arrays.asList("Bike", "Auto", "Cab", "Parcel");
                    String plN = null, ctN = null;
                    for (String x : okP) if (x.equalsIgnoreCase(pl)) plN = x;
                    for (String x : okC) if (x.equalsIgnoreCase(ct)) ctN = x;
                    double f = Ui.num(fare, Double.NaN), a1 = Ui.num(pk, Double.NaN), a2 = Ui.num(pm, Double.NaN), a3 = Ui.num(tk, Double.NaN);
                    if (plN == null) { msg.setText("Platform must be Rapido, Uber, Ola or Porter."); return; }
                    if (ctN == null) { msg.setText("Category must be Bike, Auto, Cab or Parcel."); return; }
                    if (Double.isNaN(f) || f <= 0 || Double.isNaN(a1) || a1 < 0 || Double.isNaN(a2) || a2 < 0 || Double.isNaN(a3) || a3 <= 0) { msg.setText("Enter valid positive numbers."); return; }
                    RideRequest r = new RideRequest("T" + System.currentTimeMillis(), plN, ctN, f, a1, a2, a3, Double.NaN,
                            Calendar.getInstance().get(Calendar.HOUR_OF_DAY), true);
                    s.setLastRide(r);
                    a.go(19);
                }), 14);
                if (cur != null) Ui.add(root, Ui.secondary(c, "Last tested ride", () -> a.go(19)), 8);
                break;
            }
            case 19: {
                RideRequest r = s.lastRide();
                if (r == null) { empty(c, root, "No simulated ride yet. Generate one first."); Ui.add(root, Ui.primary(c, "Go generate", () -> a.go(18)), 14); break; }
                Ui.banner(c, root, "RULE TEST — numbers you entered", R.color.yellow);
                LinearLayout k = Ui.card(c, root);
                rideCard(c, k, r);
                Ui.kv(c, k, "Rider rating", fmt(r.riderRating));
                Ui.kv(c, k, "Fare per km", fmt(r.farePerKm()));
                Ui.kv(c, k, "Integration", "Simulation only");
                Ui.add(root, Ui.primary(c, "Evaluate against my rules", () -> {
                    if (GUARD.admit(r.id, System.currentTimeMillis(), System.currentTimeMillis()) == OfferGuard.Verdict.DUPLICATE) {
                        Ui.toast(c, "This ride was already evaluated. Generate a new one.");
                        a.go(20);
                        return;
                    }
                    Decision d = RuleEngine.evaluate(r, s.rules(), s.engineRunning());
                    s.evaluateAndRecord(r, d);
                    if (d.outcome == Decision.Outcome.MATCHED && s.consent("alerts")) MatchAlert.fire(a, r);
                    a.go(20);
                }), 14);
                Ui.add(root, Ui.secondary(c, "Route sketch", () -> a.go(27)), 8);
                break;
            }
            case 20: {
                JSONObject d = s.lastDecision();
                if (d == null) { empty(c, root, "Nothing evaluated yet. Open ride details and tap Evaluate."); break; }
                String oc = d.optString("outcome");
                int colr = oc.equals("MATCHED") ? R.color.green : oc.equals("REJECTED") ? R.color.red : R.color.yellow;
                String label = oc.equals("MATCHED") ? "MATCH — alert sent (you accept in the ride app)" : oc.equals("REJECTED") ? "REJECTED" : "SKIPPED";
                LinearLayout k = Ui.card(c, root);
                k.addView(Ui.text(c, label, 22, colr, true));
                Ui.kv(c, k, "Ride", d.optString("id"));
                Ui.kv(c, k, "Platform", d.optString("platform") + " · " + d.optString("category"));
                Ui.kv(c, k, "Reason", d.optString("reason"));
                Ui.kv(c, k, "Evaluation time", (d.optLong("nanos") / 1000) + " µs (measured)");
                Ui.kv(c, k, "Sent to a real platform", "No — simulation");
                long[] ns = new long[s.history().length()];
                for (int i = 0; i < ns.length; i++) ns[i] = s.history().optJSONObject(i).optLong("nanos");
                LatencyStats st = LatencyStats.of(ns);
                if (st != null) {
                    LinearLayout pk = Ui.card(c, root);
                    pk.addView(Ui.title(c, "Rule-check speed (this phone, " + st.count + " rides)"));
                    Ui.kv(c, pk, "Median", (st.medianNanos / 1000) + " µs");
                    Ui.kv(c, pk, "p95", (st.p95Nanos / 1000) + " µs");
                    Ui.kv(c, pk, "p99", (st.p99Nanos / 1000) + " µs");
                    pk.addView(Ui.dim(c, "Measures only the local rule check. Platform confirmation time is not measured because no real platform is connected."), Ui.lp(c, 6));
                }
                Ui.add(root, Ui.secondary(c, "Open this list", () -> a.go(oc.equals("MATCHED") ? 21 : oc.equals("REJECTED") ? 22 : 23)), 14);
                Ui.add(root, Ui.primary(c, "Simulate another ride", () -> a.go(18)), 8);
                break;
            }
            default: break;
        }
    }

    // ---------- screen 14 ----------
    private static void rulesScreen(ScreenActivity a, LinearLayout root) {
        Context c = a;
        DemoStore s = a.store;
        RideRules r = s.rules();
        LinearLayout k = Ui.card(c, root);
        SwitchCompat t1 = Ui.toggle(c, k, "Minimum fare (₹)", r.minFareOn);
        EditText f1 = Ui.numberField(c, k, "Minimum fare", r.minFare);
        SwitchCompat t2 = Ui.toggle(c, k, "Maximum pickup distance (km)", r.maxPickupKmOn);
        EditText f2 = Ui.numberField(c, k, "Maximum pickup distance", r.maxPickupKm);
        SwitchCompat t3 = Ui.toggle(c, k, "Maximum pickup time (min)", r.maxPickupMinOn);
        EditText f3 = Ui.numberField(c, k, "Maximum pickup time", r.maxPickupMin);
        SwitchCompat t4 = Ui.toggle(c, k, "Minimum fare per km (₹/km)", r.minFarePerKmOn);
        EditText f4 = Ui.numberField(c, k, "Minimum fare per km", r.minFarePerKm);
        SwitchCompat t5 = Ui.toggle(c, k, "Maximum fare (₹)", r.maxFareOn);
        EditText f5 = Ui.numberField(c, k, "Maximum fare", r.maxFare);
        SwitchCompat t6 = Ui.toggle(c, k, "Minimum trip distance (km)", r.minTripKmOn);
        EditText f6 = Ui.numberField(c, k, "Minimum trip distance", r.minTripKm);
        SwitchCompat t7 = Ui.toggle(c, k, "Maximum trip distance (km)", r.maxTripKmOn);
        EditText f7 = Ui.numberField(c, k, "Maximum trip distance", r.maxTripKm);
        TextView msg = Ui.text(c, "", 13, R.color.red, false);
        k.addView(msg, Ui.lp(c, 10));
        TextView sum = Ui.dim(c, "Active: " + r.summary());
        Ui.add(root, sum, 10);
        Ui.add(root, Ui.primary(c, "Save rules", () -> {
            r.minFareOn = t1.isChecked(); r.minFare = Ui.num(f1, -1);
            r.maxPickupKmOn = t2.isChecked(); r.maxPickupKm = Ui.num(f2, -1);
            r.maxPickupMinOn = t3.isChecked(); r.maxPickupMin = Ui.num(f3, -1);
            r.minFarePerKmOn = t4.isChecked(); r.minFarePerKm = Ui.num(f4, -1);
            r.maxFareOn = t5.isChecked(); r.maxFare = Ui.num(f5, -1);
            r.minTripKmOn = t6.isChecked(); r.minTripKm = Ui.num(f6, -1);
            r.maxTripKmOn = t7.isChecked(); r.maxTripKm = Ui.num(f7, -1);
            List<String> err = r.validate();
            if (!err.isEmpty()) { msg.setText(err.get(0)); return; }
            msg.setText("");
            s.saveRules(r);
            sum.setText("Active: " + r.summary());
            Ui.toast(c, "Rules saved");
        }), 14);
        Ui.add(root, Ui.secondary(c, "Restore default rules", () -> { s.saveRules(RideRules.defaults()); a.render(); }), 8);
        Ui.add(root, Ui.secondary(c, "Advanced smart filters", () -> a.go(15)), 8);
        Ui.add(root, Ui.secondary(c, "Operating schedule", () -> a.go(17)), 8);
    }

    // ---------- screen 15 ----------
    private static void filtersScreen(ScreenActivity a, LinearLayout root) {
        Context c = a;
        DemoStore s = a.store;
        RideRules r = s.rules();
        LinearLayout k = Ui.card(c, root);
        SwitchCompat cat = Ui.toggle(c, k, "Only allow selected ride types", r.categoriesOn);
        SwitchCompat bike = Ui.toggle(c, k, "Bike", r.categories.contains("Bike"));
        SwitchCompat auto = Ui.toggle(c, k, "Auto", r.categories.contains("Auto"));
        SwitchCompat cab = Ui.toggle(c, k, "Cab", r.categories.contains("Cab"));
        SwitchCompat parcel = Ui.toggle(c, k, "Parcel", r.categories.contains("Parcel"));
        SwitchCompat rate = Ui.toggle(c, k, "Minimum rider rating", r.ratingOn);
        EditText rt = Ui.numberField(c, k, "Rating threshold (1-5)", r.minRating);
        k.addView(Ui.dim(c, "Rating only works when the offer includes it; otherwise the ride is rejected with 'not provided'."), Ui.lp(c, 8));
        TextView msg = Ui.text(c, "", 13, R.color.red, false);
        k.addView(msg, Ui.lp(c, 8));
        Ui.add(root, Ui.primary(c, "Apply filters", () -> {
            r.categoriesOn = cat.isChecked();
            r.categories = new LinkedHashSet<>();
            if (bike.isChecked()) r.categories.add("Bike");
            if (auto.isChecked()) r.categories.add("Auto");
            if (cab.isChecked()) r.categories.add("Cab");
            if (parcel.isChecked()) r.categories.add("Parcel");
            r.ratingOn = rate.isChecked();
            r.minRating = Ui.num(rt, -1);
            List<String> err = r.validate();
            if (!err.isEmpty()) { msg.setText(err.get(0)); return; }
            s.saveRules(r);
            Ui.toast(c, "Filters saved");
            a.finish();
        }), 14);
    }

    // ---------- shared helpers (used by other groups too) ----------
    static void rideCard(Context c, LinearLayout k, RideRequest r) {
        k.addView(Ui.text(c, r.platform + " · " + r.category, 18, R.color.text, true));
        Ui.kv(c, k, "Ride ID", r.id);
        Ui.kv(c, k, "Fare", "₹" + fmt(r.fare));
        Ui.kv(c, k, "Pickup", fmt(r.pickupKm) + " km · " + fmt(r.pickupMin) + " min");
        Ui.kv(c, k, "Trip", fmt(r.tripKm) + " km");
    }

    static String fmt(double v) {
        if (Double.isNaN(v)) return "not provided";
        return v == Math.rint(v) ? String.valueOf((long) v) : String.format(java.util.Locale.US, "%.1f", v);
    }

    static void empty(Context c, LinearLayout root, String msg) {
        LinearLayout k = Ui.card(c, root);
        k.addView(Ui.dim(c, msg));
    }

    /** Lists history entries filtered by platform ("All" or name) and result ("All" or outcome name). */
    static int historyList(ScreenActivity a, LinearLayout root, String platform, String result, int limit) {
        Context c = a;
        JSONArray h = a.store.history();
        int shown = 0;
        for (int i = 0; i < h.length() && shown < limit; i++) {
            JSONObject o = h.optJSONObject(i);
            if (!platform.equals("All") && !o.optString("platform").equals(platform)) continue;
            if (!result.equals("All") && !o.optString("outcome").equals(result)) continue;
            String oc = o.optString("outcome");
            int colr = oc.equals("MATCHED") ? R.color.green : oc.equals("REJECTED") ? R.color.red : R.color.yellow;
            LinearLayout k = Ui.card(c, root);
            k.addView(Ui.text(c, (oc.equals("MATCHED") ? (o.optBoolean("simulated", true) ? "MATCH (test ride)" : (o.optBoolean("pressed") ? "MATCHED — Accept tapped, check ride app" : "MATCHED — Accept not pressed")) : oc) + " · " + o.optString("platform") + " " + o.optString("category"), 15, colr, true));
            k.addView(Ui.dim(c, "₹" + fmt(o.optDouble("fare", Double.NaN)) + " · pickup " + fmt(o.optDouble("pickupKm", Double.NaN)) + " km · trip " + fmt(o.optDouble("tripKm", Double.NaN)) + " km"), Ui.lp(c, 4));
            if (!o.optString("pickup").isEmpty()) k.addView(Ui.dim(c, "From: " + o.optString("pickup")), Ui.lp(c, 4));
            if (!o.optString("drop").isEmpty()) k.addView(Ui.dim(c, "To: " + o.optString("drop")), Ui.lp(c, 4));
            double perKm = o.optDouble("fare", Double.NaN) / o.optDouble("tripKm", Double.NaN);
            if (!Double.isNaN(perKm) && !Double.isInfinite(perKm)) k.addView(Ui.dim(c, String.format(java.util.Locale.US, "Rs %.1f per trip km", perKm)), Ui.lp(c, 4));
            k.addView(Ui.dim(c, o.optString("reason")), Ui.lp(c, 4));
            k.addView(Ui.dim(c, o.optString("id") + (o.optBoolean("simulated", true) ? " · TEST" : " · " + o.optString("source") + (o.has("event_to_alert_micros") ? " · " + (o.optLong("event_to_alert_micros") / 1000.0) + " ms event→alert" : "")) + " · " + new java.text.SimpleDateFormat("dd MMM HH:mm:ss", java.util.Locale.US).format(new java.util.Date(o.optLong("ts")))), Ui.lp(c, 4));
            shown++;
        }
        if (shown == 0) empty(c, root, "Nothing here yet. Simulate a ride and evaluate it.");
        return shown;
    }

    private static void openApp(android.content.Context c, String pkg) {
        android.content.Intent i = c.getPackageManager().getLaunchIntentForPackage(pkg);
        if (i == null) { Ui.toast(c, "That app is not installed on this phone."); return; }
        c.startActivity(i);
    }
}
