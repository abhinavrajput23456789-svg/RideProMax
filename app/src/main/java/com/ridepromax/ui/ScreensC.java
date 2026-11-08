package com.ridepromax.ui;

import android.content.Context;
import android.widget.LinearLayout;
import android.widget.TextView;

import com.ridepromax.R;
import com.ridepromax.data.DemoStore;
import com.ridepromax.engine.RideRequest;

import org.json.JSONArray;
import org.json.JSONObject;

/** Group C: ride management and statistics (screens 21-30). */
final class ScreensC {
    private ScreensC() {}

    static void build(ScreenActivity a, int id, LinearLayout root) {
        Context c = a;
        DemoStore s = a.store;
        switch (id) {
            case 21:
                Ui.banner(c, root, "Nothing is ever sent to Rapido or Uber — you accept rides yourself", R.color.yellow);
                ScreensB.historyList(a, root, "All", "MATCHED", 50);
                break;
            case 22:
                ScreensB.historyList(a, root, "All", "REJECTED", 50);
                break;
            case 23:
                ScreensB.historyList(a, root, "All", "SKIPPED", 50);
                break;
            case 24: {
                Ui.banner(c, root, "DEMO — not a real trip", R.color.yellow);
                RideRequest r = s.lastRide();
                LinearLayout k = Ui.card(c, root);
                if (r == null) {
                    k.addView(Ui.dim(c, "No matched ride yet."));
                } else {
                    k.addView(Ui.text(c, "Last ride", 16, R.color.green, true));
                    ScreensB.rideCard(c, k, r);
                    RouteView rv = new RouteView(c);
                    k.addView(rv, new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, Ui.dp(c, 140)));
                }
                Ui.add(root, Ui.secondary(c, "End demo ride", () -> { s.addEvent("Demo ride ended"); a.reset(10); }), 14);
                break;
            }
            case 25: {
                String p = s.filterPlatform(), r = s.filterResult();
                LinearLayout k = Ui.card(c, root);
                k.addView(Ui.dim(c, "Filter: platform = " + p + ", result = " + friendly(r)));
                Ui.add(root, Ui.secondary(c, "Change filters", () -> a.go(26)), 8);
                ScreensB.historyList(a, root, p, r, 100);
                Ui.add(root, Ui.secondary(c, "Clear history", () -> { s.clearHistory(); a.render(); }), 14);
                break;
            }
            case 26: {
                LinearLayout k = Ui.card(c, root);
                k.addView(Ui.text(c, "Platform", 15, R.color.text, true));
                String[] pl = {"All", "Rapido", "Uber", "Ola", "Porter"};
                for (String p : pl) Ui.add(k, choice(c, p, p.equals(s.filterPlatform()), () -> { s.setFilters(p, s.filterResult()); a.render(); }), 6);
                k.addView(Ui.text(c, "Result", 15, R.color.text, true), Ui.lp(c, 14));
                String[][] rs = {{"All", "All"}, {"Matched", "MATCHED"}, {"Rejected", "REJECTED"}, {"Skipped", "SKIPPED"}};
                for (String[] r : rs) Ui.add(k, choice(c, r[0], r[1].equals(s.filterResult()), () -> { s.setFilters(s.filterPlatform(), r[1]); a.render(); }), 6);
                Ui.add(root, Ui.primary(c, "Show history", () -> a.go(25)), 14);
                break;
            }
            case 27: {
                RideRequest r = s.lastRide();
                Ui.banner(c, root, "SCHEMATIC SKETCH — not a real map", R.color.yellow);
                RouteView rv = new RouteView(c);
                Ui.add(root, rv, 12);
                rv.getLayoutParams().height = Ui.dp(c, 260);
                if (r != null) {
                    LinearLayout k = Ui.card(c, root);
                    Ui.kv(c, k, "Pickup distance", ScreensB.fmt(r.pickupKm) + " km");
                    Ui.kv(c, k, "Trip distance", ScreensB.fmt(r.tripKm) + " km");
                } else {
                    ScreensB.empty(c, root, "No ride to show yet.");
                }
                break;
            }
            case 28: {
                JSONArray ev = s.events();
                if (ev.length() == 0) ScreensB.empty(c, root, "No automation events yet.");
                for (int i = 0; i < ev.length(); i++) {
                    JSONObject o = ev.optJSONObject(i);
                    LinearLayout k = Ui.card(c, root);
                    k.addView(Ui.body(c, o.optString("text")));
                    k.addView(Ui.dim(c, new java.text.SimpleDateFormat("dd MMM HH:mm:ss", java.util.Locale.US).format(new java.util.Date(o.optLong("ts"))) + " · local event"), Ui.lp(c, 4));
                }
                break;
            }
            case 29: {
                int[] n = counts(s);
                LinearLayout k = Ui.card(c, root);
                Ui.kv(c, k, "Rides checked", String.valueOf(n[0]));
                Ui.kv(c, k, "Matched", String.valueOf(n[1]));
                Ui.kv(c, k, "Rejected", String.valueOf(n[2]));
                Ui.kv(c, k, "Skipped", String.valueOf(n[3]));
                Ui.kv(c, k, "Match rate", n[0] == 0 ? "—" : (100 * n[1] / n[0]) + "%");
                JSONArray h = s.history();
                long sum = 0;
                for (int i = 0; i < h.length(); i++) sum += h.optJSONObject(i).optLong("nanos");
                Ui.kv(c, k, "Avg evaluation time", h.length() == 0 ? "—" : (sum / h.length() / 1000) + " µs (measured on this phone)");
                k.addView(Ui.dim(c, "We report measured numbers only. No end-to-end speed is promised."), Ui.lp(c, 10));
                break;
            }
            case 30: {
                Ui.demoBanner(c, root);
                LinearLayout k = Ui.card(c, root);
                k.addView(Ui.text(c, "Matched fare total", 14, R.color.text_dim, false));
                k.addView(Ui.text(c, "₹" + Math.round(eligibleFare(s)), 30, R.color.yellow, true));
                k.addView(Ui.dim(c, "Total fare of rides that matched your rules."), Ui.lp(c, 6));
                LinearLayout k2 = Ui.card(c, root);
                k2.addView(Ui.text(c, "Your earnings", 14, R.color.text_dim, false));
                k2.addView(Ui.text(c, "Coming soon", 20, R.color.text, true));
                k2.addView(Ui.dim(c, "Earnings tracking is not available yet."), Ui.lp(c, 6));
                Ui.add(root, Ui.primary(c, "Earnings details", () -> a.go(31)), 14);
                Ui.add(root, Ui.secondary(c, "Performance", () -> a.go(29)), 8);
                break;
            }
            default: break;
        }
    }

    static int[] counts(DemoStore s) {
        JSONArray h = s.history();
        int[] n = new int[4];
        for (int i = 0; i < h.length(); i++) {
            String oc = h.optJSONObject(i).optString("outcome");
            n[0]++;
            if (oc.equals("MATCHED")) n[1]++; else if (oc.equals("REJECTED")) n[2]++; else n[3]++;
        }
        return n;
    }

    static double eligibleFare(DemoStore s) {
        JSONArray h = s.history();
        double sum = 0;
        for (int i = 0; i < h.length(); i++) {
            JSONObject o = h.optJSONObject(i);
            if (o.optString("outcome").equals("MATCHED")) sum += o.optDouble("fare", 0);
        }
        return sum;
    }

    static double eligibleFare(DemoStore s, String platform) {
        JSONArray h = s.history();
        double sum = 0;
        for (int i = 0; i < h.length(); i++) {
            JSONObject o = h.optJSONObject(i);
            if (o.optString("outcome").equals("MATCHED") && o.optString("platform").equals(platform)) sum += o.optDouble("fare", 0);
        }
        return sum;
    }

    private static String friendly(String r) {
        return r.equals("MATCHED") ? "Matched" : r.equals("REJECTED") ? "Rejected" : r.equals("SKIPPED") ? "Skipped" : "All";
    }

    private static android.widget.Button choice(Context c, String label, boolean selected, Runnable r) {
        return selected ? Ui.purple(c, label + " (selected)", r) : Ui.secondary(c, label, r);
    }
}
