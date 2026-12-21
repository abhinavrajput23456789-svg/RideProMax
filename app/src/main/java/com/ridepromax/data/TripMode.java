package com.ridepromax.data;

import android.content.Context;
import android.content.SharedPreferences;

/**
 * Trip mode: after RidePro accepts a ride the engine pauses, so nobody (and nothing) picks a second ride in the
 * middle of the trip. "End trip" switches the engine back ON. A trip is also ended by itself after MAX_MS, or when
 * the rider switches the Engine ON by hand. Only a small flag is kept, on the phone.
 */
public final class TripMode {
    private TripMode() {}

    private static final String PREFS = "ridepro_trip";
    /** Safety: a forgotten trip never pauses the engine for more than 2 hours. */
    public static final long MAX_MS = 2L * 60 * 60 * 1000;

    private static SharedPreferences prefs(Context c) {
        return c.getApplicationContext().getSharedPreferences(PREFS, Context.MODE_PRIVATE);
    }

    /** Should accepting a ride switch to Trip mode by itself? (switch on Home, default ON) */
    public static boolean autoOn(Context c) { return prefs(c).getBoolean("auto", true); }
    public static void setAuto(Context c, boolean on) { prefs(c).edit().putBoolean("auto", on).apply(); }

    public static boolean isActive(Context c) {
        try {
            SharedPreferences p = prefs(c);
            if (!p.getBoolean("on", false)) return false;
            boolean old = System.currentTimeMillis() - p.getLong("since", 0L) > MAX_MS;
            if (old || new DemoStore(c).engineRunning()) {   // engine ON by hand, or a very old trip: the trip is over
                end(c);
                return false;
            }
            return true;
        } catch (Throwable t) {
            return false;
        }
    }

    /** Pause the engine and remember that a trip is running. */
    public static void start(Context c) {
        try { new DemoStore(c).setEngineState(DemoStore.ENGINE_STOPPED); } catch (Throwable ignored) { }
        prefs(c).edit().putBoolean("on", true).putLong("since", System.currentTimeMillis()).apply();
    }

    /** End the trip and switch the engine back ON (when the plan allows it). */
    public static void end(Context c) {
        prefs(c).edit().putBoolean("on", false).apply();
        try {
            DemoStore s = new DemoStore(c);
            if (!s.engineRunning() && FreeRides.canRun(c, s)) {
                s.setConsent("monitoring", true);
                s.setConsent("alerts", true);
                s.setConsent("notifications", true);
                s.setEngineState(DemoStore.ENGINE_RUNNING);
                try { com.ridepromax.ui.FloatingBubbleService.startIfEnabled(c); } catch (Throwable ignored) { }
            }
        } catch (Throwable ignored) { }
    }
}
