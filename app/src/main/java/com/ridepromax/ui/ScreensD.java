package com.ridepromax.ui;

import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Context;
import android.content.Intent;
import android.widget.LinearLayout;

import com.ridepromax.R;
import com.ridepromax.data.DemoStore;

/** Group D: earnings detail, wallet, referrals, subscription plans (screens 31-40). */
final class ScreensD {
    private ScreensD() {}

    /** Demo plans. In production these come from GET /api/v1/subscription-plans (admin-editable). */
    static final String[][] DEMO_PLANS = {
            {"Free", "₹0", "Basic alerts, limited history"},
            {"Monthly Premium", "See plans", "All filters, full history, priority support"},
            {"Annual Premium", "See plans", "Everything in Monthly, billed yearly"}
    };

    static void build(ScreenActivity a, int id, LinearLayout root) {
        Context c = a;
        DemoStore s = a.store;
        switch (id) {
            case 31: {
                Ui.demoBanner(c, root);
                LinearLayout k = Ui.card(c, root);
                k.addView(Ui.text(c, "Platform-wise (matched fares)", 15, R.color.text, true));
                Ui.kv(c, k, "Rapido", "₹" + Math.round(ScreensC.eligibleFare(s, "Rapido")));
                Ui.kv(c, k, "Uber", "₹" + Math.round(ScreensC.eligibleFare(s, "Uber")));
                Ui.kv(c, k, "Total", "₹" + Math.round(ScreensC.eligibleFare(s)));
                k.addView(Ui.dim(c, "These are rides that matched your rules. They are not earnings."), Ui.lp(c, 10));
                break;
            }
            case 32: {
                Ui.demoBanner(c, root);
                String[][] w = {{"Referral rewards", "Rewards credited for friends who join and subscribe."}, {"Subscription", "Your current plan: " + s.subscription()}};
                for (String[] r : w) {
                    LinearLayout k = Ui.card(c, root);
                    k.addView(Ui.text(c, r[0], 15, R.color.text, true));
                    k.addView(Ui.dim(c, r[1]), Ui.lp(c, 4));
                }
                Ui.add(root, Ui.dim(c, "Referral rewards are credited after your friend's first paid plan."), 12);
                Ui.add(root, Ui.secondary(c, "Transactions", () -> a.go(33)), 12);
                break;
            }
            case 33:
                ScreensB.empty(c, root, "No transactions yet.");
                break;
            case 34:
                ServerScreens.referralDashboard(a, root);
                break;
            case 35: {
                LinearLayout k = Ui.card(c, root);
                k.addView(Ui.dim(c, "Your referral code"));
                k.addView(Ui.text(c, s.myCode(), 30, R.color.yellow, true));
                Ui.add(root, Ui.primary(c, "Copy code", () -> {
                    ClipboardManager cm = (ClipboardManager) c.getSystemService(Context.CLIPBOARD_SERVICE);
                    cm.setPrimaryClip(ClipData.newPlainText("referral", s.myCode()));
                    Ui.toast(c, "Copied");
                }), 14);
                Ui.add(root, Ui.secondary(c, "Share invite", () -> a.go(36)), 8);
                Ui.add(root, Ui.dim(c, "A referral code only identifies who invited someone. It is not a password."), 12);
                break;
            }
            case 36: {
                org.json.JSONObject rf = s.config().optJSONObject("referral");
                final String base = rf == null ? "" : rf.optString("link_base", "");
                String msg = "Try RidePro — Ride Smarter. Earn More. Use my referral code " + s.myCode() + " when you sign up.\n" + InviteShare.link(base, s.myCode());
                LinearLayout k = Ui.card(c, root);
                k.addView(Ui.body(c, msg));
                Ui.add(root, Ui.primary(c, "Share via…", () -> InviteShare.share(a, s.myCode(), base)), 14);
                break;
            }
            case 37:
                ServerScreens.referralHistory(a, root);
                break;
            case 38:
                ServerScreens.referralRewards(a, root);
                break;
            default: break;
        }
    }
}
