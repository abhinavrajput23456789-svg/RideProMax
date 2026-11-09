package com.ridepromax.ui;

import android.content.Context;
import android.text.InputType;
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
            for (int i = 0; i < arr.length(); i++) {
                JSONObject p = arr.optJSONObject(i);
                if (p == null) continue;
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
        JSONObject cfg = a.store.config();
        String info = cfg.optString("payment_info", "");
        LinearLayout k = Ui.card(c, root);
        k.addView(Ui.text(c, a.store.pendingPlanName(), 20, R.color.text, true));
        k.addView(Ui.text(c, money(a.store.pendingPlanPrice()), 18, R.color.yellow, true), Ui.lp(c, 4));
        k.addView(Ui.body(c, "Pay safely with Razorpay: UPI, cards, net banking or wallets. Your plan starts as soon as the payment is confirmed. The price is checked by our server, not by your phone."), Ui.lp(c, 10));
        if (!info.isEmpty()) k.addView(Ui.dim(c, info), Ui.lp(c, 8));
        TextView msg = Ui.text(c, "", 13, R.color.red, false);
        k.addView(msg, Ui.lp(c, 8));
        final boolean[] busy = {false};
        Ui.add(root, Ui.primary(c, "Pay " + money(a.store.pendingPlanPrice()), () -> {
            if (busy[0]) return;
            busy[0] = true;
            startPay(a, pid, msg, busy);
        }), 14);
    }

    private static void say(Context c, TextView msg, String s, boolean bad) {
        msg.setTextColor(Ui.col(c, bad ? R.color.red : R.color.text_dim));
        msg.setText(s);
    }

    private static void startPay(ScreenActivity a, String pid, TextView msg, boolean[] busy) {
        Context c = a;
        say(c, msg, "Starting payment...", false);
        Pay.createOrder(c, pid, (o, err) -> {
            if (gone(a)) return;
            if (err != null || o == null) { busy[0] = false; say(c, msg, err == null ? "Something went wrong. Please try again." : err, true); return; }
            a.payResult = new ScreenActivity.PayResult() {
                @Override public void ok(String paymentId, String orderId, String signature) {
                    if (gone(a)) return;
                    say(c, msg, "Payment done. Confirming it, please wait...", false);
                    Pay.verify(c, orderId, paymentId, signature, (r, e) -> {
                        if (gone(a)) return;
                        busy[0] = false;
                        if (e != null || r == null) { say(c, msg, e == null ? "Please try again." : e, true); return; }
                        finishPaid(a, r.optString("message"));
                    });
                }
                @Override public void fail(int code, String description) {
                    if (gone(a)) return;
                    busy[0] = false;
                    Pay.forgetOrder(c);
                    say(c, msg, code == 2 ? "Payment cancelled. Nothing was charged." : "Payment failed. If money was deducted, your bank returns it automatically.", true);
                }
            };
            try {
                com.razorpay.Checkout co = new com.razorpay.Checkout();
                co.setKeyID(o.getString("key_id"));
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
                co.open(a, opt);
            } catch (Exception ex) {
                busy[0] = false;
                say(c, msg, "Could not open the payment screen. Please try again.", true);
            }
        });
    }

    /** The server confirmed the payment: load the new plan, then show the success screen. */
    private static void finishPaid(ScreenActivity a, String message) {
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
            k.addView(Ui.text(c, a.store.planName(), 20, R.color.green, true), Ui.lp(c, 2));
            Ui.kv(c, k, "Valid until", a.store.planEnds());
        } else {
            k.addView(Ui.text(c, "No active plan", 18, R.color.text, true), Ui.lp(c, 2));
            k.addView(Ui.primary(c, "See plans", () -> a.reset(39)), Ui.lp(c, 10));
        }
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
        Fb.notifications((arr, err) -> {
            if (gone(a)) return;
            root.removeView(ld);
            if (err != null) { Ui.card(c, root).addView(Ui.body(c, err)); return; }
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
