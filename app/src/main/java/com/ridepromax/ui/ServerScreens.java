package com.ridepromax.ui;

import android.content.Context;
import android.widget.LinearLayout;
import android.widget.TextView;

import com.ridepromax.R;
import com.ridepromax.net.ApiClient;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.List;

/** Screens whose content comes from the PHP server: plans, subscription, checkout, notifications. */
final class ServerScreens {
    private ServerScreens() {}

    interface OnOk { void run(ApiClient.Result r, LinearLayout holder); }

    private static boolean gone(ScreenActivity a) { return a.isFinishing() || a.isDestroyed(); }

    /** Adds a holder with "Loading…", runs the request, then fills the holder or shows an error with Retry. */
    static void fetch(ScreenActivity a, LinearLayout root, String method, String path, JSONObject body, boolean auth, OnOk ok) {
        Context c = a;
        LinearLayout holder = new LinearLayout(c);
        holder.setOrientation(LinearLayout.VERTICAL);
        holder.addView(Ui.dim(c, "Loading…"));
        root.addView(holder, Ui.lp(c, 8));
        ApiClient.call(a, method, path, body, auth, r -> {
            if (gone(a)) return;
            holder.removeAllViews();
            if (!r.ok) {
                if (auth && r.status == 401) { a.store.logout(); Ui.toast(c, "Session ended. Please log in."); a.reset(8); return; }
                LinearLayout k = Ui.card(c, holder);
                k.addView(Ui.text(c, r.message.isEmpty() ? "Something went wrong" : r.message, 15, R.color.red, true));
                if (!"not_configured".equals(r.code)) k.addView(Ui.secondary(c, "Retry", a::render), Ui.lp(c, 10));
                return;
            }
            ok.run(r, holder);
        });
    }

    private static String money(double v) {
        return "₹" + (v == Math.rint(v) ? String.valueOf((long) v) : String.valueOf(v));
    }

    private static List<String> features(JSONObject p) {
        List<String> out = new ArrayList<>();
        try {
            Object f = p.opt("features");
            JSONArray arr = f instanceof JSONArray ? (JSONArray) f : f instanceof String ? new JSONArray((String) f) : new JSONArray();
            for (int i = 0; i < arr.length(); i++) out.add(arr.getString(i));
        } catch (Exception ignored) { }
        return out;
    }

    static void plans(ScreenActivity a, LinearLayout root) {
        Context c = a;
        fetch(a, root, "GET", "subscription-plans", null, false, (r, h) -> {
            JSONArray arr = r.arr();
            if (arr.length() == 0) { Ui.card(c, h).addView(Ui.body(c, "No plans have been published yet.")); return; }
            for (int i = 0; i < arr.length(); i++) {
                JSONObject p = arr.optJSONObject(i);
                if (p == null) continue;
                double price = p.optDouble("price", 0);
                double disc = p.optDouble("discount_percent", 0);
                LinearLayout k = Ui.card(c, h);
                k.addView(Ui.text(c, p.optString("name"), 18, R.color.text, true));
                String line = price <= 0 ? "Free" : money(disc > 0 ? Math.round(price * (100 - disc)) / 100.0 : price) + " / " + p.optInt("duration_days") + " days";
                k.addView(Ui.text(c, line, 16, R.color.yellow, true), Ui.lp(c, 4));
                if (disc > 0 && price > 0) k.addView(Ui.dim(c, money(price) + " — " + disc + "% off"), Ui.lp(c, 2));
                String promo = p.optString("promo_text", "");
                if (!promo.isEmpty() && !"null".equals(promo)) k.addView(Ui.dim(c, promo), Ui.lp(c, 2));
                for (String f : features(p)) k.addView(Ui.body(c, "• " + f), Ui.lp(c, 4));
                final int pid = p.optInt("id");
                final String pname = p.optString("name");
                final boolean free = price <= 0;
                k.addView(Ui.purple(c, free ? "Details" : "Select", () -> { a.store.setSelectedPlan(pname, pid, free); a.go(40); }), Ui.lp(c, 10));
            }
        });
    }

    static void subscription(ScreenActivity a, LinearLayout root) {
        Context c = a;
        LinearLayout k = Ui.card(c, root);
        if (a.store.selectedPlanId() == 0) {
            k.addView(Ui.body(c, "Choose a plan first."));
            Ui.add(root, Ui.primary(c, "See plans", () -> a.go(39)), 14);
            return;
        }
        k.addView(Ui.text(c, a.store.selectedPlan(), 20, R.color.text, true));
        if (!a.store.apiSession()) {
            k.addView(Ui.dim(c, "Log in with a server account to see or buy a subscription."), Ui.lp(c, 8));
            return;
        }
        fetch(a, root, "GET", "subscription", null, true, (r, h) -> {
            JSONObject s = r.obj();
            LinearLayout b = Ui.card(c, h);
            if ("active".equals(s.optString("status"))) {
                Ui.kv(c, b, "Your plan", s.optString("plan_name"));
                Ui.kv(c, b, "Valid until (UTC)", s.optString("ends_at"));
            } else Ui.kv(c, b, "Your plan", "Free");
        });
        if (!a.store.selectedPlanFree()) Ui.add(root, Ui.primary(c, "Go to checkout", () -> a.go(51)), 14);
    }

    private static boolean busy;

    static void checkout(ScreenActivity a, LinearLayout root) {
        Context c = a;
        if (a.store.selectedPlanId() == 0 || a.store.selectedPlanFree()) {
            Ui.card(c, root).addView(Ui.body(c, "Choose a paid plan first."));
            Ui.add(root, Ui.primary(c, "See plans", () -> a.go(39)), 14);
            return;
        }
        if (!a.store.apiSession()) {
            Ui.card(c, root).addView(Ui.body(c, "Log in with a server account to buy a plan."));
            return;
        }
        LinearLayout k = Ui.card(c, root);
        Ui.kv(c, k, "Plan", a.store.selectedPlan());
        TextView status = Ui.text(c, "", 14, R.color.red, true);
        root.addView(status, Ui.lp(c, 10));
        fetch(a, root, "GET", "payment-gateways", null, false, (r, h) -> {
            JSONArray gs = r.obj().optJSONArray("gateways");
            boolean choice = r.obj().optBoolean("allow_choice", true);
            int shown = 0;
            for (int i = 0; gs != null && i < gs.length(); i++) {
                JSONObject g = gs.optJSONObject(i);
                if (g == null || !g.optBoolean("enabled")) continue;
                if (!choice && !g.optBoolean("is_default")) continue;
                shown++;
                final String code = g.optString("code");
                h.addView(Ui.primary(c, "Pay with " + g.optString("name"), () -> pay(a, status, code)), Ui.lp(c, 10));
            }
            if (shown == 0) status.setText("Online payment is switched off right now. Please try later.");
        });
    }

    private static void pay(ScreenActivity a, TextView status, String gateway) {
        if (busy) return;
        busy = true;
        status.setTextColor(Ui.col(a, R.color.text_dim));
        status.setText("Contacting the payment server…");
        try {
            JSONObject b = new JSONObject().put("plan_id", a.store.selectedPlanId()).put("gateway", gateway);
            ApiClient.call(a, "POST", "subscription/checkout", b, true, r -> {
                busy = false;
                if (gone(a)) return;
                if (!r.ok) {
                    status.setTextColor(Ui.col(a, R.color.red));
                    status.setText(r.message.isEmpty() ? "Payment could not be started." : r.message);
                    return;
                }
                status.setTextColor(Ui.col(a, R.color.yellow));
                if ("razorpay".equals(gateway)) {
                    status.setText("Opening Razorpay…");
                    a.startRazorpay(r.obj(), status);
                } else if ("cashfree".equals(gateway)) {
                    status.setText("Opening Cashfree…");
                    a.startCashfree(r.obj(), status);
                } else {
                    status.setText("Unknown payment gateway. Nothing was charged.");
                }
            });
        } catch (Exception e) {
            busy = false;
            status.setText("Payment could not be started.");
        }
    }

    static void notifications(ScreenActivity a, LinearLayout root) {
        Context c = a;
        if (!a.store.apiSession()) {
            Ui.card(c, root).addView(Ui.body(c, "Log in with a server account to see your notifications."));
            return;
        }
        fetch(a, root, "GET", "notifications", null, true, (r, h) -> {
            JSONArray arr = r.arr();
            if (arr.length() == 0) { Ui.card(c, h).addView(Ui.body(c, "No notifications yet.")); return; }
            for (int i = 0; i < arr.length(); i++) {
                JSONObject n = arr.optJSONObject(i);
                if (n == null) continue;
                boolean unread = n.isNull("read_at");
                LinearLayout k = Ui.card(c, h);
                k.addView(Ui.text(c, (unread ? "New: " : "") + n.optString("title"), 15, unread ? R.color.yellow : R.color.blue, true));
                k.addView(Ui.body(c, n.optString("body")), Ui.lp(c, 4));
                k.addView(Ui.dim(c, n.optString("created_at") + " UTC"), Ui.lp(c, 4));
                if (unread) ApiClient.call(a, "POST", "notifications/" + n.optInt("id") + "/read", new JSONObject(), true, x -> { });
            }
        });
    }

    static void tickets(ScreenActivity a, LinearLayout root) {
        Context c = a;
        if (!a.store.apiSession()) { Ui.card(c, root).addView(Ui.body(c, "Log in with a server account to see your tickets.")); return; }
        fetch(a, root, "GET", "support-tickets", null, true, (r, h) -> {
            JSONArray arr = r.arr();
            if (arr.length() == 0) { Ui.card(c, h).addView(Ui.body(c, "You have no tickets.")); return; }
            for (int i = 0; i < arr.length(); i++) {
                JSONObject t = arr.optJSONObject(i);
                if (t == null) continue;
                LinearLayout k = Ui.card(c, h);
                k.addView(Ui.text(c, "#" + t.optInt("id") + " · " + t.optString("subject"), 16, R.color.text, true));
                Ui.kv(c, k, "Status", t.optString("status"));
                JSONArray ms = t.optJSONArray("messages");
                for (int j = 0; ms != null && j < ms.length(); j++) {
                    JSONObject m = ms.optJSONObject(j);
                    if (m != null) k.addView(Ui.body(c, ("admin".equals(m.optString("sender")) ? "Support: " : "You: ") + m.optString("body")), Ui.lp(c, 6));
                }
            }
        });
    }

    private static boolean needServer(ScreenActivity a, LinearLayout root) {
        if (a.store.apiSession()) return false;
        Ui.card(a, root).addView(Ui.body(a, "Log in with your account to use referrals."));
        return true;
    }

    static void referralDashboard(ScreenActivity a, LinearLayout root) {
        Context c = a;
        if (needServer(a, root)) return;
        fetch(a, root, "GET", "referrals/me", null, true, (r, h) -> {
            JSONObject d = r.obj(), rw = d.optJSONObject("rewards");
            LinearLayout k = Ui.card(c, h);
            Ui.kv(c, k, "Your code", d.optString("referral_code"));
            Ui.kv(c, k, "Total referrals", String.valueOf(d.optInt("total")));
            Ui.kv(c, k, "Qualified referrals", String.valueOf(d.optInt("qualified")));
            if (rw != null) {
                Ui.kv(c, k, "Rewards pending (₹)", rw.optString("pending", "0"));
                Ui.kv(c, k, "Rewards approved (₹)", rw.optString("approved", "0"));
                Ui.kv(c, k, "Rewards paid (₹)", rw.optString("paid", "0"));
            }
            k.addView(Ui.dim(c, "Reward per qualified referral: ₹" + d.optString("reward_per_referral", "0") + ". A referral qualifies on: "
                    + ("registration".equals(d.optString("qualifies_on")) ? "sign-up" : "the friend's first paid plan") + ". Rewards are approved by the admin."), Ui.lp(c, 8));
            Ui.add(h, Ui.primary(c, "My referral code", () -> a.go(35)), 14);
            Ui.add(h, Ui.secondary(c, "Referral history", () -> a.go(37)), 8);
            Ui.add(h, Ui.secondary(c, "Rewards", () -> a.go(38)), 8);
        });
    }

    static void referralHistory(ScreenActivity a, LinearLayout root) {
        Context c = a;
        if (needServer(a, root)) return;
        fetch(a, root, "GET", "referrals/history", null, true, (r, h) -> {
            JSONArray arr = r.arr();
            if (arr.length() == 0) { Ui.card(c, h).addView(Ui.body(c, "Nobody has used your code yet.")); return; }
            for (int i = 0; i < arr.length(); i++) {
                JSONObject x = arr.optJSONObject(i);
                if (x == null) continue;
                LinearLayout k = Ui.card(c, h);
                k.addView(Ui.text(c, "Friend " + x.optString("initial") + "…", 15, R.color.text, true));
                Ui.kv(c, k, "Status", x.optString("status"));
                Ui.kv(c, k, "Joined (UTC)", x.optString("created_at"));
                String rs = x.optString("reward_status", "");
                if (!rs.isEmpty() && !"null".equals(rs)) Ui.kv(c, k, "Reward", "₹" + x.optString("reward_amount") + " · " + rs);
            }
        });
    }

    static void referralRewards(ScreenActivity a, LinearLayout root) {
        Context c = a;
        if (needServer(a, root)) return;
        fetch(a, root, "GET", "referrals/me", null, true, (r, h) -> {
            JSONObject rw = r.obj().optJSONObject("rewards");
            LinearLayout k = Ui.card(c, h);
            k.addView(Ui.body(c, "A reward shows as paid only after the admin confirms it."));
            if (rw != null) {
                Ui.kv(c, k, "Pending (₹)", rw.optString("pending", "0"));
                Ui.kv(c, k, "Approved (₹)", rw.optString("approved", "0"));
                Ui.kv(c, k, "Paid (₹)", rw.optString("paid", "0"));
            }
        });
    }
}
