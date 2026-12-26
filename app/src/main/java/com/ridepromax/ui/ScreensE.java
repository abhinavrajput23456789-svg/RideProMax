package com.ridepromax.ui;

import android.content.Context;
import android.text.InputType;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.TextView;

import androidx.appcompat.app.AppCompatDelegate;
import androidx.core.os.LocaleListCompat;

import com.ridepromax.R;
import com.ridepromax.data.DemoStore;

/** Group E: account and support (screens 41-50). Nothing here claims to reach a server. */
final class ScreensE {
    private ScreensE() {}

    static void build(ScreenActivity a, int id, LinearLayout root) {
        Context c = a;
        DemoStore s = a.store;
        switch (id) {
            case 41: {
                LinearLayout k = Ui.card(c, root);
                EditText nm = Ui.field(c, k, "Display name", "Your name", InputType.TYPE_TEXT_FLAG_CAP_WORDS, s.name());
                Ui.kv(c, k, "Mobile (read-only)", s.mobile());
                k.addView(Ui.dim(c, "Your mobile number is your account ID and cannot be edited here."), Ui.lp(c, 10));
                TextView msg = Ui.text(c, "", 13, R.color.red, false);
                k.addView(msg, Ui.lp(c, 8));
                Ui.add(root, Ui.primary(c, "Save", () -> {
                    String n = nm.getText().toString().trim();
                    if (n.length() < 2) { msg.setText("Name is too short."); return; }
                    s.setName(n);
                    com.ridepromax.data.Fb.updateName(n);
                    Ui.toast(c, "Saved");
                    a.finish();
                }), 14);
                break;
            }
            case 42: {
                LinearLayout k = Ui.card(c, root);
                Ui.kv(c, k, "This phone", android.os.Build.MODEL);
                Ui.kv(c, k, "Status", "Your account is linked to this phone");
                k.addView(Ui.dim(c, "Changed your phone? Log in with your mobile number and email on the new phone."), Ui.lp(c, 10));
                Ui.add(root, Ui.secondary(c, "How to move to a new phone", () -> a.go(43)), 14);
                break;
            }
            case 43: {
                LinearLayout k = Ui.card(c, root);
                k.addView(Ui.body(c, "New phone? Just log in with your registered mobile number and email. Your account moves to this phone."));
                Ui.add(root, Ui.primary(c, "Go to Login", () -> a.reset(8)), 14);
                break;
            }
            case 44:
                ServerScreens.notifications(a, root);
                break;
            case 45: {
                String[][] f = {{"How does auto-accept work?", "RidePro reads ride offers, checks your rules and can accept matching rides. Ride apps may not allow this, so your driver account can be warned or blocked."},
                        {"Is my mobile number verified?", "Your number is used only as your account ID."},
                        {"I changed my phone", "Log in with your mobile number and email on the new phone."},
                        {"When do I get referral rewards?", "After your friend gets the required number of matched rides."},
                        {"Why are prices not shown?", "Plan prices are shown in the Plans tab."}};
                for (String[] r : f) {
                    LinearLayout k = Ui.card(c, root);
                    k.addView(Ui.text(c, r[0], 15, R.color.text, true));
                    k.addView(Ui.dim(c, r[1]), Ui.lp(c, 6));
                }
                Ui.add(root, Ui.primary(c, "Contact support", () -> a.go(46)), 14);
                Ui.add(root, Ui.primary(c, "WhatsApp support", () -> Wa.open(a)), 10);
                break;
            }
            case 46: {
                Ui.add(root, Ui.primary(c, "WhatsApp support", () -> Wa.open(a)), 0);
                LinearLayout k = Ui.card(c, root);
                EditText sub = Ui.field(c, k, "Subject", "Short summary", InputType.TYPE_CLASS_TEXT, "");
                EditText body = Ui.field(c, k, "Message", "Describe the problem", InputType.TYPE_TEXT_FLAG_MULTI_LINE, "");
                body.setSingleLine(false);
                body.setMinLines(4);
                TextView msg = Ui.text(c, "", 13, R.color.red, false);
                k.addView(msg, Ui.lp(c, 8));
                Ui.add(root, Ui.primary(c, "Send", () -> {
                    if (sub.getText().toString().trim().isEmpty() || body.getText().toString().trim().length() < 5) { msg.setText("Add a subject and a message."); return; }
                    msg.setTextColor(Ui.col(c, R.color.text_dim));
                    msg.setText("Sending...");
                    com.ridepromax.data.Fb.createTicket(sub.getText().toString().trim(), body.getText().toString().trim(), (ok, err) -> {
                        if (a.isFinishing()) return;
                        if (err == null) { Ui.toast(c, "Ticket sent"); a.go(47); }
                        else { msg.setTextColor(Ui.col(c, R.color.red)); msg.setText(err); }
                    });
                }), 14);
                Ui.add(root, Ui.secondary(c, "My tickets", () -> a.go(47)), 8);
                break;
            }
            case 47:
                ServerScreens.tickets(a, root);
                break;
            case 48: {
                LinearLayout k = Ui.card(c, root);
                k.addView(Ui.text(c, s.name().isEmpty() ? "Rider" : s.name(), 20, R.color.text, true));
                Ui.kv(c, k, "Mobile", s.mobile());
                Ui.kv(c, k, "Email", s.email());
                Ui.kv(c, k, "Plan", s.subscription());
                String[][] m = {{"Edit profile", "41"}, {"Permissions", "5"}, {"Subscription", "39"}, {"Notifications", "44"},
                        {"Help & support", "45"}, {"Language", "49"}, {"Theme", "50"}, {"My device", "42"},
                        {"Privacy policy", "58"}, {"Terms & conditions", "57"}, {"About", "56"}};
                for (String[] r : m) {
                    final int t = Integer.parseInt(r[1]);
                    Ui.add(root, Ui.secondary(c, r[0], () -> a.go(t)), 8);
                }
                Ui.add(root, Ui.danger(c, "Logout", () -> a.go(59)), 16);
                Ui.add(root, Ui.secondary(c, "Delete account", () -> a.go(60)), 8);
                break;
            }
            case 49: {
                String cur = s.language();
                LinearLayout k = Ui.card(c, root);
                Ui.add(k, cur.equals("en") ? Ui.purple(c, "English (selected)", () -> {}) : Ui.secondary(c, "English", () -> setLang(s, "en")), 4);
                Ui.add(k, cur.equals("hi") ? Ui.purple(c, "हिन्दी (selected)", () -> {}) : Ui.secondary(c, "हिन्दी", () -> setLang(s, "hi")), 8);
                k.addView(Ui.dim(c, "Your choice is saved."), Ui.lp(c, 10));
                break;
            }
            case 50: {
                String cur = s.theme();
                LinearLayout k = Ui.card(c, root);
                String[][] t = {{"System default", "system"}, {"Light", "light"}, {"Dark", "dark"}};
                for (String[] r : t) {
                    Ui.add(k, cur.equals(r[1]) ? Ui.purple(c, r[0] + " (selected)", () -> {}) : Ui.secondary(c, r[0], () -> { s.setTheme(r[1]); ScreenActivity.applyTheme(r[1]); }), 8);
                }
                break;
            }
            default: break;
        }
    }

    private static void setLang(DemoStore s, String l) {
        s.setLanguage(l);
        AppCompatDelegate.setApplicationLocales(LocaleListCompat.forLanguageTags(l));
    }
}
