package com.ridepromax.ui;

import android.content.Context;
import android.widget.LinearLayout;

import com.ridepromax.R;
import com.ridepromax.data.DemoStore;

/** Group F: payments (simulated), legal and system screens (screens 51-60). */
final class ScreensF {
    private ScreensF() {}

    static void build(ScreenActivity a, int id, LinearLayout root) {
        Context c = a;
        DemoStore s = a.store;
        switch (id) {
            case 51:
                ServerScreens.checkout(a, root);
                break;
            case 52: {
                
                LinearLayout k = Ui.card(c, root);
                k.addView(Ui.text(c, "Payment successful", 22, R.color.green, true));
                k.addView(Ui.dim(c, s.planActive() ? "Your plan " + s.planName() + " is active until " + s.planEnds() + "." : "Your plan is activated once the payment is confirmed."), Ui.lp(c, 8));
                Ui.add(root, Ui.primary(c, "Home", () -> a.reset(10)), 14);
                break;
            }
            case 53: {
                LinearLayout k = Ui.card(c, root);
                k.addView(Ui.text(c, "Payment failed", 22, R.color.red, true));
                k.addView(Ui.dim(c, "Nothing was charged. Your plan is unchanged."), Ui.lp(c, 8));
                Ui.add(root, Ui.primary(c, "Try again", () -> a.finish()), 14);
                Ui.add(root, Ui.secondary(c, "Home", () -> a.reset(10)), 8);
                break;
            }
            case 54: {
                LinearLayout k = Ui.card(c, root);
                k.addView(Ui.text(c, "Your plan has expired (example screen)", 18, R.color.yellow, true));
                k.addView(Ui.dim(c, "Premium features switch off until you renew. Free features keep working."), Ui.lp(c, 8));
                Ui.add(root, Ui.primary(c, "See plans", () -> a.go(39)), 14);
                break;
            }
            case 55: {
                LinearLayout k = Ui.card(c, root);
                Ui.kv(c, k, "Current", s.subscription());
                Ui.kv(c, k, "Renewal", "Shown by the server in production");
                Ui.add(root, Ui.primary(c, "Change plan", () -> a.go(39)), 14);
                Ui.add(root, Ui.danger(c, "Reset simulated plan to Free", () -> { s.setSubscription("FREE"); a.render(); }), 8);
                Ui.add(root, Ui.secondary(c, "Expired-state example", () -> a.go(54)), 8);
                break;
            }
            case 56: {
                LinearLayout k = Ui.card(c, root);
                k.addView(Ui.text(c, "RidePro — Auto Ride Assistant", 18, R.color.text, true));
                k.addView(Ui.text(c, "Ride Smarter. Earn More.", 14, R.color.yellow, true), Ui.lp(c, 4));
                Ui.kv(c, k, "Version", appVersion(a));
                final int[] taps = {0};
                k.setOnClickListener(v -> { if (++taps[0] == 7) ScreensA.serverCard(a, root); });
                Ui.kv(c, k, "Mode", "Auto accept by your rules");
                Ui.kv(c, k, "Ride apps", "Rapido, Porter, Uber, Ola");
                Ui.add(root, Ui.secondary(c, "Terms", () -> a.go(57)), 14);
                Ui.add(root, Ui.secondary(c, "Privacy policy", () -> a.go(58)), 8);
                break;
            }
            case 57:
                legal(c, root, "DRAFT terms — have a lawyer review before publishing.\n\n1. RidePro reads ride offers you permit and alerts you; it never accepts or taps in another app.\n2. You are responsible for following the terms of any ride platform you use.\n3. Plans, prices and rewards are set by the operator and confirmed by the server.\n4. Your mobile number is not verified.");
                break;
            case 58:
                legal(c, root, "DRAFT privacy policy — have a lawyer review before publishing.\n\n• Location: used only to show your position and check distances; never sold.\n• Accessibility (read-only) and Notification access: read ONLY Rapido and Uber driver apps, to compare an offer with your rules. Screen and notification text is not stored or uploaded; only the parsed numbers (fare, distances, category) and the decision are kept. It never taps, clicks or accepts anything.\n• Other apps' notifications are ignored.\n• You can switch each permission off in Android settings at any time.\n• Account data: name, mobile number, device binding and subscription data are stored on the operator's server; you can request deletion from the Delete Account screen.");
                break;
            case 59: {
                LinearLayout k = Ui.card(c, root);
                k.addView(Ui.body(c, "Log out? You will need to log in again with your mobile and email."));
                Ui.add(root, Ui.danger(c, "Logout", () -> AuthFlow.logout(a)), 14);
                Ui.add(root, Ui.secondary(c, "Cancel", () -> a.finish()), 8);
                break;
            }
            case 60: {
                LinearLayout k = Ui.card(c, root);
                k.addView(Ui.body(c, "Request deletion of your account? Support will process the request and you will be logged out on this phone."));
                Ui.add(root, Ui.danger(c, "Request deletion", () -> {
                    com.ridepromax.data.Fb.requestDeletion((ok, err) -> {
                        if (a.isFinishing()) return;
                        Ui.toast(c, err == null ? "Deletion requested. Support will confirm." : err);
                        if (err == null) AuthFlow.logout(a);
                    });
                }), 14);
                Ui.add(root, Ui.secondary(c, "Cancel", () -> a.finish()), 8);
                break;
            }
            default: break;
        }
    }

    private static void legal(Context c, LinearLayout root, String text) {
        LinearLayout k = Ui.card(c, root);
        k.addView(Ui.body(c, text));
    }

    private static String appVersion(android.content.Context c) {
        try { return c.getPackageManager().getPackageInfo(c.getPackageName(), 0).versionName; }
        catch (Exception e) { return "-"; }
    }
}
