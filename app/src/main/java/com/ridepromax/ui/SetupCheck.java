package com.ridepromax.ui;

import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Context;
import android.content.pm.PackageInfo;
import android.os.Build;
import android.widget.LinearLayout;
import android.widget.TextView;

import androidx.core.content.pm.PackageInfoCompat;

import com.ridepromax.R;
import com.ridepromax.assist.Diag;
import com.ridepromax.assist.PermissionStatus;
import com.ridepromax.data.DemoStore;
import com.ridepromax.data.TripMode;

/**
 * "Setup check" card on Home: shows in one place why RidePro may not be reading or accepting rides on a phone
 * (permissions, engine, ride apps installed, whether the service really sees them) and copies a plain-text
 * report that can be sent on WhatsApp. The report holds no ride or customer data.
 */
final class SetupCheck {
    private SetupCheck() {}

    private static final String[][] APPS = {
            {"Rapido", "com.rapido.rider"},
            {"Porter", "com.theporter.android.driverapp"},
            {"Ola", "com.olacabs.oladriver"},
            {"Uber", "com.ubercab.driver"},
    };

    static void addCard(ScreenActivity a, LinearLayout root) {
        Context c = a;
        DemoStore s = new DemoStore(c);
        StringBuilder rep = new StringBuilder("RidePro setup report\n");
        rep.append("Phone: ").append(Build.MANUFACTURER).append(' ').append(Build.MODEL)
                .append(", Android ").append(Build.VERSION.RELEASE).append(" (API ").append(Build.VERSION.SDK_INT).append(")\n");
        try {
            PackageInfo me = c.getPackageManager().getPackageInfo(c.getPackageName(), 0);
            rep.append("RidePro: ").append(me.versionName).append(" (").append(PackageInfoCompat.getLongVersionCode(me)).append(")\n");
        } catch (Throwable ignored) { }

        LinearLayout k = Ui.card(c, root);
        k.addView(Ui.text(c, "Setup check", 16, R.color.text, true));
        k.addView(Ui.dim(c, "If RidePro does not accept rides on a phone, send the report below."), Ui.lp(c, 2));

        row(c, k, rep, "Accessibility", safe(() -> PermissionStatus.accessibility(c)), "must be ON");
        row(c, k, rep, "Engine", s.engineRunning(), TripMode.isActive(c) ? "OFF (Trip mode)" : "must be ON");
        row(c, k, rep, "Monitoring permission", s.consent("monitoring"), "turn Engine OFF then ON");
        row(c, k, rep, "Display over other apps", safe(() -> PermissionStatus.overlay(c)), "for the floating icon");
        row(c, k, rep, "Battery: unrestricted", safe(() -> PermissionStatus.batteryUnrestricted(c)), "phone may stop RidePro");
        row(c, k, rep, "Notification access", safe(() -> PermissionStatus.notificationAccess(c)), "optional");

        String svc = Diag.connectedAt > 0 ? "connected " + Diag.ago(Diag.connectedAt) : "not connected since the app started";
        k.addView(Ui.dim(c, "Service: " + svc), Ui.lp(c, 8));
        rep.append("Service: ").append(svc).append('\n');

        for (String[] app : APPS) {
            String ver = null;
            try { ver = c.getPackageManager().getPackageInfo(app[1], 0).versionName; } catch (Throwable ignored) { }
            String line;
            if (ver == null) {
                line = app[0] + ": not installed";
            } else {
                long ev = Diag.lastEvent(app[1]);
                long sc = Diag.lastScan(app[1]);
                long len = Diag.lastTextLen(app[1]);
                line = app[0] + " " + ver + " - screen seen " + Diag.ago(ev)
                        + (sc > 0 ? ", text read " + len + " chars " + Diag.ago(sc) : "");
            }
            k.addView(Ui.dim(c, line), Ui.lp(c, 4));
            rep.append(line).append('\n');
        }
        String last = "Last offer read: " + Diag.ago(Diag.lastOfferAt) + ", last Accept press: " + Diag.ago(Diag.lastPressAt);
        k.addView(Ui.dim(c, last), Ui.lp(c, 6));
        rep.append(last).append('\n');

        String dec = Diag.lastDecisionAt > 0 ? "Last decision (" + Diag.ago(Diag.lastDecisionAt) + "): " + Diag.lastDecision : "Last decision: none yet";
        k.addView(Ui.dim(c, dec), Ui.lp(c, 4));
        rep.append(dec).append('\n');
        String tgt = "Pressed as Accept: " + (Diag.lastPressTarget.isEmpty() ? "nothing yet" : Diag.lastPressTarget);
        k.addView(Ui.dim(c, tgt), Ui.lp(c, 4));
        rep.append(tgt).append('\n');
        String route = "Press route: " + (Diag.lastRoute.isEmpty() ? "none yet" : Diag.lastRoute);
        k.addView(Ui.dim(c, route), Ui.lp(c, 4));
        rep.append(route).append('\n');
        if (!Diag.lastButtons.isEmpty()) {
            String bt = "No Accept control found. Controls on the card: " + Diag.lastButtons;
            k.addView(Ui.dim(c, bt), Ui.lp(c, 4));
            rep.append(bt).append('\n');
        }

        final String report = rep.toString();
        k.addView(Ui.secondary(c, "Copy report", () -> {
            try {
                ClipboardManager cm = (ClipboardManager) c.getSystemService(Context.CLIPBOARD_SERVICE);
                if (cm != null) cm.setPrimaryClip(ClipData.newPlainText("RidePro report", report));
                Ui.toast(c, "Report copied. Paste it in WhatsApp.");
            } catch (Throwable e) {
                Ui.toast(c, "Could not copy.");
            }
        }), Ui.lp(c, 10));
    }

    private interface Check { boolean run() throws Throwable; }

    private static boolean safe(Check ch) {
        try { return ch.run(); } catch (Throwable t) { return false; }
    }

    private static void row(Context c, LinearLayout k, StringBuilder rep, String label, boolean ok, String hint) {
        LinearLayout r = new LinearLayout(c);
        r.setOrientation(LinearLayout.HORIZONTAL);
        TextView l = Ui.text(c, label, 14, R.color.text, false);
        TextView v = Ui.text(c, ok ? "✓ OK" : "✗ " + hint, 14, ok ? R.color.green : R.color.red, true);
        r.addView(l, new LinearLayout.LayoutParams(0, android.view.ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        r.addView(v);
        k.addView(r, Ui.lp(c, 6));
        rep.append(label).append(": ").append(ok ? "OK" : "NOT OK (" + hint + ")").append('\n');
    }
}
