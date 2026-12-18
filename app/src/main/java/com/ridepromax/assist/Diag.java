package com.ridepromax.assist;

import java.util.concurrent.ConcurrentHashMap;

/**
 * Tiny in-memory facts about what the accessibility service saw, used by the "Setup check" card on Home.
 * Only times and counts are kept here, never any screen text.
 */
public final class Diag {
    private Diag() {}

    /** When the accessibility service last connected (0 = not since the app process started). */
    public static volatile long connectedAt;
    public static volatile long lastOfferAt;
    public static volatile long lastPressAt;
    /** Last rule decision, e.g. "MATCHED" or "REJECTED Trip 7.2 km is below minimum 10 km" (no names or addresses). */
    public static volatile String lastDecision = "";
    public static volatile long lastDecisionAt;
    /** Labels of the clickable controls when a matching ride had no Accept control, e.g. "Call [Button] | Help [Button]". */
    public static volatile String lastButtons = "";
    /** Label (or "(search)") of the control that was last pressed as Accept. */
    public static volatile String lastPressTarget = "";
    /** How the last press went: "node click", "parent click", "tap by coordinates", or why it failed. */
    public static volatile String lastRoute = "";

    private static final ConcurrentHashMap<String, long[]> SEEN = new ConcurrentHashMap<>(); // pkg -> {lastEventAt, lastScanAt, lastTextLen}

    public static void event(String pkg) {
        if (pkg == null) return;
        long[] a = SEEN.get(pkg);
        if (a == null) { a = new long[3]; SEEN.put(pkg, a); }
        a[0] = System.currentTimeMillis();
    }

    public static void scan(String pkg, int textLen) {
        if (pkg == null) return;
        long[] a = SEEN.get(pkg);
        if (a == null) { a = new long[3]; SEEN.put(pkg, a); }
        a[1] = System.currentTimeMillis();
        a[2] = textLen;
    }

    public static long lastEvent(String pkg) { long[] a = SEEN.get(pkg); return a == null ? 0L : a[0]; }
    public static long lastScan(String pkg) { long[] a = SEEN.get(pkg); return a == null ? 0L : a[1]; }
    public static long lastTextLen(String pkg) { long[] a = SEEN.get(pkg); return a == null ? -1L : a[2]; }

    /** "12 s ago", "3 min ago", "never". */
    public static String ago(long t) {
        if (t <= 0) return "never";
        long s = Math.max(0, (System.currentTimeMillis() - t) / 1000);
        if (s < 90) return s + " s ago";
        if (s < 5400) return (s / 60) + " min ago";
        return (s / 3600) + " h ago";
    }
}
