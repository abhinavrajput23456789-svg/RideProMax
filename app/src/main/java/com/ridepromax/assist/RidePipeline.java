package com.ridepromax.assist;

import android.content.Context;

import com.ridepromax.data.DemoStore;
import com.ridepromax.engine.Decision;
import com.ridepromax.engine.OfferGuard;
import com.ridepromax.engine.RideRequest;
import com.ridepromax.engine.RideRules;
import com.ridepromax.engine.RideTextParser;
import com.ridepromax.engine.RuleEngine;

import org.json.JSONObject;

import java.util.Calendar;

/**
 * source (notification / screen text) -> extraction -> validation -> duplicate check -> rule evaluation ->
 * alert -> history. It only ever ALERTS. Accepting is always done by the rider in the ride app.
 */
public final class RidePipeline {
    private RidePipeline() {}

    public static final String PKG_RAPIDO = "com.rapido.rider";
    public static final String PKG_UBER = "com.ubercab.driver";
    private static final OfferGuard GUARD = new OfferGuard(20_000);

    public static boolean supported(String pkg) { return platformOf(pkg) != null; }
    public static String platformOf(String pkg) { if (pkg == null) return null; if (pkg.startsWith("com.rapido")) return "Rapido"; if (pkg.startsWith("com.ubercab")) return "Uber"; if (pkg.startsWith("com.olacabs")) return "Ola"; if (pkg.startsWith("com.theporter")) return "Porter"; return null; }
    public static String packageOf(String platform) { if ("Rapido".equals(platform)) return PKG_RAPIDO; if ("Ola".equals(platform)) return "com.olacabs.oladriver"; if ("Porter".equals(platform)) return "com.theporter.android.driverapp"; return PKG_UBER; }

    private static final long STALE_MS = 20_000L;
    private static final java.util.Map<String, Integer> ALERT_IDS = new java.util.concurrent.ConcurrentHashMap<>();

    /** The source notification disappeared (offer taken / expired): withdraw our alert for that app. */
    static volatile String matchedPkg;
    static volatile long matchedAt;

    public static void onSourceRemoved(Context c, String pkg) {
        Integer id = ALERT_IDS.remove(pkg);
        if (id != null) androidx.core.app.NotificationManagerCompat.from(c).cancel(id);
    }

    public static void onText(Context c, String pkg, String text, String source, long eventNanos) {
        onText(c, pkg, text, source, eventNanos, System.currentTimeMillis());
    }

    /** @param eventNanos System.nanoTime() when Android delivered the event; @param offerMillis the event's own time. */
    public static synchronized void onText(Context c, String pkg, String text, String source, long eventNanos, long offerMillis) {
        String platform = platformOf(pkg);
        if (platform == null || text == null) return;
        DemoStore s = new DemoStore(c);
        if (!s.consent("monitoring") || !s.engineRunning()) return;

        long tParse0 = System.nanoTime();
        RideTextParser.Parsed p = RideTextParser.parse(text);
        long tParse1 = System.nanoTime();
        if (!p.looksLikeOffer) return;                          // validation: not a ride offer
        if (System.currentTimeMillis() - offerMillis > STALE_MS) return;   // expiry: stale event, no alert

        long now = System.currentTimeMillis();
        String key = p.key(pkg);
        if (GUARD.admit(key, offerMillis, now) != OfferGuard.Verdict.OK) return;   // duplicate within 20 s

        int hour = Calendar.getInstance().get(Calendar.HOUR_OF_DAY);
        String cat = p.category == null ? "Unknown" : p.category;
        RideRequest r = new RideRequest("L" + now, platform, cat, p.fare, p.pickupKm, p.pickupMin,
                p.tripKm, Double.NaN, hour, false);
        r.destination = p.destination;
        r.vehicle = p.vehicle;
        r.serviceType = p.serviceType;
        RideRules rules = s.rules();
        long tRule0 = System.nanoTime();
        Decision d = RuleEngine.evaluate(r, rules, true);
        long tRule1 = System.nanoTime();

        boolean match = d.outcome == Decision.Outcome.MATCHED;
        if (match) { s.setLastMatch(r); if (!Double.isNaN(r.fare) && !Double.isNaN(r.pickupKm)) { matchedPkg = pkg; matchedAt = System.currentTimeMillis(); } }
        if (match && s.consent("alerts")) ALERT_IDS.put(pkg, AlertNotifier.matched(c, r, pkg));
        long micros = (System.nanoTime() - eventNanos) / 1000;

        try {
            JSONObject extra = new JSONObject().put("source", source).put("event_to_alert_micros", micros)
                    .put("event_to_parser_micros", (tParse0 - eventNanos) / 1000)
                    .put("parse_micros", (tParse1 - tParse0) / 1000)
                    .put("parser_to_rules_micros", (tRule0 - tParse1) / 1000)
                    .put("rules_micros", (tRule1 - tRule0) / 1000)
                    .put("confidence", p.confidence).put("missing", new org.json.JSONArray(p.missing))
                    .put("offer_ts", offerMillis);
            s.evaluateAndRecord(r, d, false, extra);
        } catch (Exception ignored) { }
        if (d.outcome == com.ridepromax.engine.Decision.Outcome.MATCHED) com.ridepromax.data.Fb.onMatched();
    }
}
