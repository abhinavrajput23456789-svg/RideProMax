package com.ridepromax.ui;

import android.content.Context;
import android.text.InputType;
import android.view.ViewGroup;
import android.widget.Button;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.TextView;

import com.ridepromax.R;
import com.ridepromax.data.Fb;
import com.ridepromax.data.Pay;

import org.json.JSONArray;
import org.json.JSONObject;

import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/** Screens that read or write Firebase data: plans, plan request, notifications, tickets, referral history. */
final class ServerScreens {
    private ServerScreens() {}

    private static boolean gone(ScreenActivity a) { return a.isFinishing() || a.isDestroyed(); }

    static String money(double v) { return "₹" + (v == Math.rint(v) ? String.valueOf((long) v) : String.valueOf(v)); }

    static String date(long ms) { return ms <= 0 ? "" : new SimpleDateFormat("dd MMM yyyy", Locale.US).format(new Date(ms)); }

    private static TextView loading(Context c, LinearLayout root) {
        TextView t = Ui.dim(c, "Loading...");
        root.addView(t, Ui.lp(c, 12));
        return t;
    }

    // ------------------------------------------------------------------ plans (screen 39)
    static void plans(ScreenActivity a, LinearLayout root) {
        Context c = a;
        TextView ld = loading(c, root);
        Fb.plans((arr, err) -> {
            if (gone(a)) return;
            root.removeView(ld);
            if (err != null) { Ui.card(c, root).addView(Ui.body(c, err)); return; }
            if (arr.length() == 0) { Ui.card(c, root).addView(Ui.body(c, "No plans are available yet. Please check again soon.")); return; }
            if (a.store.planActive()) {
                LinearLayout k = Ui.card(c, root);
                k.addView(Ui.text(c, "Your active plan", 14, R.color.text_dim, false));
                k.addView(Ui.text(c, a.store.planName(), 18, R.color.green, true), Ui.lp(c, 2));
                k.addView(Ui.dim(c, "Valid until " + a.store.planEnds()), Ui.lp(c, 2));
            }
            int activeDays = 0;
            if (a.store.planActive()) for (int i = 0; i < arr.length(); i++) {
                JSONObject p = arr.optJSONObject(i);
                if (p != null && a.store.planName().equals(p.optString("name"))) activeDays = Math.max(activeDays, p.optInt("duration_days"));
            }
            int bigger = 0;
            for (int i = 0; i < arr.length(); i++) {
                JSONObject p = arr.optJSONObject(i);
                if (p != null && p.optInt("duration_days") > activeDays) bigger++;
            }
            if (a.store.planActive()) Ui.add(root, Ui.text(c, bigger > 0 ? "Upgrade your plan" : "You have our biggest plan", 16, R.color.text, true), 14);
            for (int i = 0; i < arr.length(); i++) {
                JSONObject p = arr.optJSONObject(i);
                if (p == null || p.optInt("duration_days") <= activeDays) continue;
                double price = p.optDouble("price", 0);
                double disc = p.optDouble("discount_percent", 0);
                LinearLayout k = Ui.card(c, root);
                k.addView(Ui.text(c, p.optString("name"), 18, R.color.text, true));
                double eff = disc > 0 ? Math.round(price * (100 - disc)) / 100.0 : price;
                k.addView(Ui.text(c, money(eff) + " / " + p.optInt("duration_days") + " days", 16, R.color.yellow, true), Ui.lp(c, 4));
                if (disc > 0 && price > 0) k.addView(Ui.dim(c, money(price) + " - " + (long) disc + "% off"), Ui.lp(c, 2));
                String promo = p.optString("promo_text", "");
                if (!promo.isEmpty()) k.addView(Ui.dim(c, promo), Ui.lp(c, 2));
                JSONArray fs = p.optJSONArray("features");
                for (int j = 0; fs != null && j < fs.length(); j++) k.addView(Ui.body(c, "- " + fs.optString(j)), Ui.lp(c, 4));
                final String pid = p.optString("id"), pname = p.optString("name");
                final double pe = eff;
                k.addView(Ui.purple(c, "Buy this plan", () -> { a.store.setSelectedPlan(pname, 0, false); a.store.setPendingPlan(pid, pname, pe); a.go(51); }), Ui.lp(c, 10));
            }
        });
    }

    // ------------------------------------------------------------------ buy a plan (screen 51)
    static void checkout(ScreenActivity a, LinearLayout root) {
        Context c = a;
        String pid = a.store.pendingPlanId();
        if (Pay.hasPendingOrder(c)) {
            LinearLayout w = Ui.card(c, root);
            w.addView(Ui.text(c, "Did you just pay?", 16, R.color.yellow, true));
            w.addView(Ui.body(c, "If money was deducted but your plan is not on, press the button. We ask the payment server to check it."), Ui.lp(c, 6));
            TextView wm = Ui.text(c, "", 13, R.color.text_dim, false);
            w.addView(wm, Ui.lp(c, 6));
            w.addView(Ui.secondary(c, "Check my payment", () -> checkLastPayment(a, wm)), Ui.lp(c, 8));
        }
        if (pid.isEmpty()) {
            Ui.card(c, root).addView(Ui.body(c, "Choose a plan first."));
            Ui.add(root, Ui.primary(c, "See plans", () -> a.reset(39)), 14);
            return;
        }
        Pay.warmUp(c);
        JSONObject cfg = a.store.config();
        String info = cfg.optString("payment_info", "");
        final String label = "Pay " + money(a.store.pendingPlanPrice());

        // what the rider is buying
        LinearLayout k = Ui.card(c, root);
        k.addView(Ui.text(c, "You are buying", 13, R.color.text_dim, false));
        k.addView(Ui.text(c, a.store.pendingPlanName(), 22, R.color.text, true), Ui.lp(c, 2));
        k.addView(Ui.text(c, money(a.store.pendingPlanPrice()), 34, R.color.yellow, true), Ui.lp(c, 6));
        final TextView valid = Ui.dim(c, "");
        k.addView(valid, Ui.lp(c, 2));
        final LinearLayout feat = new LinearLayout(c);
        feat.setOrientation(LinearLayout.VERTICAL);
        k.addView(feat, Ui.lp(c, 6));
        Fb.plans((arr, err) -> {                       // validity + features of this plan (quietly skipped if it cannot load)
            if (gone(a) || err != null || arr == null) return;
            for (int i = 0; i < arr.length(); i++) {
                JSONObject p = arr.optJSONObject(i);
                if (p == null || !pid.equals(p.optString("id"))) continue;
                int days = p.optInt("duration_days", 0);
                if (days > 0) valid.setText("Valid for " + days + (days == 1 ? " day" : " days"));
                JSONArray fs = p.optJSONArray("features");
                for (int j = 0; fs != null && j < fs.length(); j++) feat.addView(iconRow(c, R.drawable.ic_check, R.color.green, fs.optString(j)), Ui.lp(c, 6));
                return;
            }
        });

        // why it is safe
        LinearLayout s = Ui.card(c, root);
        s.addView(iconRow(c, R.drawable.ic_shield, R.color.blue, "Secure payment by Razorpay: UPI, cards, net banking, wallets"));
        s.addView(iconRow(c, R.drawable.ic_lock, R.color.blue, "The price is checked by our server, not by your phone"), Ui.lp(c, 8));
        s.addView(iconRow(c, R.drawable.ic_check, R.color.green, "Plan starts the moment the payment is confirmed, even if you close the app"), Ui.lp(c, 8));
        if (!info.isEmpty()) s.addView(Ui.dim(c, info), Ui.lp(c, 10));

        TextView msg = Ui.text(c, "", 13, R.color.red, false);
        root.addView(msg, Ui.lp(c, 10));
        final boolean[] busy = {false};
        final Button[] btn = new Button[1];
        btn[0] = Ui.primary(c, label, () -> {
            if (busy[0]) return;
            busy[0] = true;
            setPay(btn[0], true, label);
            Buy.go(a, pid, () -> startPay(a, pid, msg, busy, btn[0], label),
                    () -> { busy[0] = false; setPay(btn[0], false, label); },
                    m -> finishPaid(a, m));
        });
        Ui.add(root, btn[0], 8);
    }

    private static LinearLayout iconRow(Context c, int iconRes, int colorRes, String text) {
        LinearLayout r = new LinearLayout(c);
        r.setOrientation(LinearLayout.HORIZONTAL);
        r.setGravity(android.view.Gravity.CENTER_VERTICAL);
        r.addView(Ui.icon(c, iconRes, 20, colorRes));
        TextView t = Ui.text(c, text, 14, R.color.text, false);
        t.setPadding(Ui.dp(c, 12), 0, 0, 0);
        r.addView(t, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        return r;
    }

    private static void setPay(Button b, boolean busy, String label) {
        b.setEnabled(!busy);
        b.setAlpha(busy ? 0.6f : 1f);
        b.setText(busy ? "Please wait..." : label);
    }

    private static void say(Context c, TextView msg, String s, boolean bad) {
        msg.setTextColor(Ui.col(c, bad ? R.color.red : R.color.text_dim));
        msg.setText(s);
    }

    private static void startPay(ScreenActivity a, String pid, TextView msg, boolean[] busy, Button btn, String label) {
        Context c = a;
        say(c, msg, "Starting payment...", false);
        Pay.createOrder(c, pid, (o, err) -> {
            if (gone(a)) return;
            if (err != null || o == null) { busy[0] = false; setPay(btn, false, label); say(c, msg, err == null ? "Something went wrong. Please try again." : err, true); return; }
            a.payResult = new ScreenActivity.PayResult() {
                @Override public void ok(String paymentId, String orderId, String signature) {
                    if (gone(a)) return;
                    say(c, msg, "Payment done. Confirming it, please wait...", false);
                    Pay.verify(c, orderId, paymentId, signature, (r, e) -> {
                        if (gone(a)) return;
                        busy[0] = false; setPay(btn, false, label);
                        if (e != null || r == null) { say(c, msg, e == null ? "Please try again." : e, true); return; }
                        finishPaid(a, r.optString("message"));
                    });
                }
                @Override public void fail(int code, String description) {
                    if (gone(a)) return;
                    busy[0] = false; setPay(btn, false, label);
                    say(c, msg, code == 2 ? "Payment cancelled. If money was deducted, open this page again and press Check my payment." : "Payment failed. If money was deducted, your bank returns it automatically.", true);
                }
            };
            try {
                JSONObject opt = new JSONObject();
                opt.put("name", "Ride Pro");
                opt.put("description", o.optString("plan_name") + ("test".equals(o.optString("mode")) ? " (TEST MODE)" : ""));
                opt.put("order_id", o.getString("order_id"));
                opt.put("currency", "INR");
                opt.put("amount", o.getLong("amount"));
                opt.put("theme", new JSONObject().put("color", "#FFC400"));
                JSONObject pre = new JSONObject();
                if (!a.store.email().isEmpty()) pre.put("email", a.store.email());
                if (!a.store.mobile().isEmpty()) pre.put("contact", a.store.mobile());
                opt.put("prefill", pre);
                Gateway.open(a, o.getString("key_id"), opt);
            } catch (Exception ex) {
                busy[0] = false; setPay(btn, false, label);
                say(c, msg, "Could not open the payment screen. Please try again.", true);
            }
        });
    }

    /** The server confirmed the payment: load the new plan, then show the success screen. */
    static void finishPaid(ScreenActivity a, String message) {
        a.store.setPendingPlan("", "", 0);
        Fb.refreshPlan(a, (v, e) -> {
            if (gone(a)) return;
            if (message != null && !message.isEmpty()) Ui.toast(a, message);
            a.reset(52);
        });
    }

    private static void checkLastPayment(ScreenActivity a, TextView msg) {
        Context c = a;
        say(c, msg, "Checking...", false);
        Pay.recover(c, (r, e) -> {
            if (gone(a)) return;
            if (e != null) { say(c, msg, e, true); return; }
            if (r != null && r.optBoolean("activated")) { finishPaid(a, r.optString("message")); return; }
            say(c, msg, r == null ? "Nothing to check." : r.optString("message", "No completed payment found."), false);
        });
    }

    // ------------------------------------------------------------------ my subscription (screen 40)
    static void subscription(ScreenActivity a, LinearLayout root) {
        Context c = a;
        if (Pay.hasPendingOrder(c)) Pay.recover(c, (r, e) -> {
            if (gone(a) || r == null || !r.optBoolean("activated")) return;
            Fb.refreshPlan(c, (v, er) -> { if (!gone(a)) a.render(); });
        });
        LinearLayout k = Ui.card(c, root);
        k.addView(Ui.text(c, "Current plan", 14, R.color.text_dim, false));
        if (a.store.planActive()) {
            k.addView(Ui.text(c, a.store.planName(), 24, R.color.green, true), Ui.lp(c, 2));
            Ui.kv(c, k, "Status", "Active");
            String ends = a.store.planEnds(), nice = ends, left = "";
            try {
                Date d = new SimpleDateFormat("yyyy-MM-dd", Locale.US).parse(ends);
                nice = date(d.getTime());
                long days = Math.max(0, (long) Math.ceil((d.getTime() + 86400000L - System.currentTimeMillis()) / 86400000.0) - 1);
                left = days == 0 ? "Ends today" : days + (days == 1 ? " day" : " days");
            } catch (Exception ignored) { }
            Ui.kv(c, k, "Valid until", nice);
            if (!left.isEmpty()) Ui.kv(c, k, "Time left", left);
            k.addView(Ui.primary(c, "Upgrade plan", () -> a.go(39)), Ui.lp(c, 12));
        } else {
            k.addView(Ui.text(c, "No active plan", 18, R.color.text, true), Ui.lp(c, 2));
            k.addView(Ui.primary(c, "See plans", () -> a.reset(39)), Ui.lp(c, 10));
        }
        final String before = a.store.planName() + a.store.planEnds() + a.store.planActive();
        Fb.refreshPlan(c, (v, er) -> {
            if (!gone(a) && !before.equals(a.store.planName() + a.store.planEnds() + a.store.planActive())) a.render();
        });
        final LinearLayout paid = new LinearLayout(c);
        paid.setOrientation(LinearLayout.VERTICAL);
        root.addView(paid);
        Fb.myPayments((arr, err) -> {
            if (gone(a) || err != null || arr == null || arr.length() == 0) return;
            paid.addView(Ui.text(c, "Payment history", 16, R.color.text, true), Ui.lp(c, 14));
            List<JSONObject> list = new ArrayList<>();
            for (int i = 0; i < arr.length(); i++) list.add(arr.optJSONObject(i));
            list.sort((x, y) -> Long.compare(y.optLong("created_ms"), x.optLong("created_ms")));
            for (JSONObject r : list) {
                LinearLayout q = Ui.card(c, paid);
                q.addView(Ui.text(c, r.optString("plan_name"), 15, R.color.text, true));
                Ui.kv(c, q, "Amount", money(r.optDouble("amount", 0)));
                Ui.kv(c, q, "Paid on", date(r.optLong("created_ms")));
                if ("test".equals(r.optString("mode"))) Ui.kv(c, q, "Mode", "Test");
            }
        });
        TextView ld = loading(c, root);
        Fb.myPlanRequests((arr, err) -> {
            if (gone(a)) return;
            root.removeView(ld);
            if (err != null || arr.length() == 0) return;
            root.addView(Ui.text(c, "My requests", 16, R.color.text, true), Ui.lp(c, 14));
            for (int i = 0; i < arr.length(); i++) {
                JSONObject r = arr.optJSONObject(i);
                LinearLayout q = Ui.card(c, root);
                q.addView(Ui.text(c, r.optString("plan_name"), 15, R.color.text, true));
                Ui.kv(c, q, "Status", r.optString("status"));
                Ui.kv(c, q, "Sent", date(r.optLong("created_at")));
            }
        });
    }

    // ------------------------------------------------------------------ notifications (44)
    static void notifications(ScreenActivity a, LinearLayout root) {
        Context c = a;
        TextView ld = loading(c, root);
        Fb.notifications((db, err) -> {
            if (gone(a)) return;
            root.removeView(ld);
            final org.json.JSONArray arr = db == null ? new org.json.JSONArray() : db;
            com.ridepromax.assist.PushService.addSaved(c, arr);
            if (arr.length() == 0) { Ui.card(c, root).addView(Ui.body(c, "No notifications yet.")); return; }
            for (int i = 0; i < arr.length(); i++) {
                JSONObject n = arr.optJSONObject(i);
                LinearLayout k = Ui.card(c, root);
                k.addView(Ui.text(c, n.optString("title"), 15, R.color.yellow, true));
                k.addView(Ui.body(c, n.optString("body")), Ui.lp(c, 4));
                k.addView(Ui.dim(c, date(n.optLong("created_ms"))), Ui.lp(c, 4));
            }
        });
    }

    // ------------------------------------------------------------------ support tickets (47)
    static void tickets(ScreenActivity a, LinearLayout root) {
        Context c = a;
        TextView ld = loading(c, root);
        Fb.myTickets((arr, err) -> {
            if (gone(a)) return;
            root.removeView(ld);
            if (err != null) { Ui.card(c, root).addView(Ui.body(c, err)); return; }
            if (arr.length() == 0) { Ui.card(c, root).addView(Ui.body(c, "You have no tickets.")); return; }
            for (int i = 0; i < arr.length(); i++) {
                JSONObject t = arr.optJSONObject(i);
                LinearLayout k = Ui.card(c, root);
                k.addView(Ui.text(c, t.optString("subject"), 16, R.color.text, true));
                Ui.kv(c, k, "Status", t.optString("status"));
                k.addView(Ui.body(c, "You: " + t.optString("message")), Ui.lp(c, 6));
                String rep = t.optString("reply", "");
                if (!rep.isEmpty()) k.addView(Ui.body(c, "Support: " + rep), Ui.lp(c, 6));
            }
        });
    }

    // ------------------------------------------------------------------ referrals (34 / 37 / 38)
    static void referralDashboard(ScreenActivity a, LinearLayout root) { ScreensMain.referBody(a, root); }

    static void referralHistory(ScreenActivity a, LinearLayout root) { ScreensMain.referBody(a, root); }

    static void referralRewards(ScreenActivity a, LinearLayout root) { ScreensMain.walletBody(a, root); }
}
