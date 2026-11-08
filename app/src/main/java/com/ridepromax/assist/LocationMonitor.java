package com.ridepromax.assist;

import android.content.Context;
import android.location.Location;
import android.location.LocationListener;
import android.location.LocationManager;
import android.os.Looper;

/**
 * Real GPS only. Updates run while MonitorService is running (rider enabled monitoring + permission granted).
 * Balanced settings: 10 s / 15 m. Nothing is stored or uploaded; state lives in memory.
 */
public final class LocationMonitor {
    private LocationMonitor() {}

    public static volatile double lat = Double.NaN, lon = Double.NaN;
    public static volatile float accuracyM = Float.NaN;
    public static volatile long fixTimeMillis = 0;
    public static volatile String failure = null;
    private static LocationListener listener;
    private static boolean running = false;

    public static synchronized boolean start(Context c) {
        if (running) return true;
        if (!PermissionStatus.location(c)) { failure = "Location permission not granted"; return false; }
        LocationManager lm = (LocationManager) c.getSystemService(Context.LOCATION_SERVICE);
        if (lm == null || !lm.isLocationEnabled()) { failure = "GPS / Location switch is off"; return false; }
        listener = new LocationListener() {
            @Override public void onLocationChanged(Location l) {
                lat = l.getLatitude(); lon = l.getLongitude(); accuracyM = l.getAccuracy();
                fixTimeMillis = l.getTime() > 0 ? l.getTime() : System.currentTimeMillis();
                failure = null;
            }
            @Override public void onProviderDisabled(String p) { failure = "Location provider " + p + " switched off"; }
            @Override public void onProviderEnabled(String p) { failure = null; }
        };
        try {
            String provider = c.checkSelfPermission(android.Manifest.permission.ACCESS_FINE_LOCATION) == android.content.pm.PackageManager.PERMISSION_GRANTED
                    ? LocationManager.GPS_PROVIDER : LocationManager.NETWORK_PROVIDER;
            if (!lm.getAllProviders().contains(provider)) provider = LocationManager.NETWORK_PROVIDER;
            lm.requestLocationUpdates(provider, 10_000L, 15f, listener, Looper.getMainLooper());
            running = true;
            failure = null;
            return true;
        } catch (SecurityException | IllegalArgumentException e) {
            failure = "Could not start location updates: " + e.getClass().getSimpleName();
            return false;
        }
    }

    public static synchronized void stop(Context c) {
        if (!running) return;
        LocationManager lm = (LocationManager) c.getSystemService(Context.LOCATION_SERVICE);
        try { if (lm != null && listener != null) lm.removeUpdates(listener); } catch (Exception ignored) { }
        running = false; listener = null;
    }

    public static boolean isRunning() { return running; }
    public static boolean hasFix() { return !Double.isNaN(lat) && fixTimeMillis > 0; }

    /** Age of the last fix in seconds; -1 when none. */
    public static long ageSeconds(long nowMillis) { return hasFix() ? Math.max(0, (nowMillis - fixTimeMillis) / 1000) : -1; }

    /** Fix is "fresh" when younger than maxAgeSec. */
    public static boolean fresh(long nowMillis, int maxAgeSec) { long a = ageSeconds(nowMillis); return a >= 0 && a <= maxAgeSec; }

    /** Great-circle distance. Use ONLY with a pickup coordinate that the ride source actually provided. */
    public static double distanceKm(double lat1, double lon1, double lat2, double lon2) {
        double R = 6371.0088, dLat = Math.toRadians(lat2 - lat1), dLon = Math.toRadians(lon2 - lon1);
        double a = Math.sin(dLat / 2) * Math.sin(dLat / 2)
                + Math.cos(Math.toRadians(lat1)) * Math.cos(Math.toRadians(lat2)) * Math.sin(dLon / 2) * Math.sin(dLon / 2);
        return 2 * R * Math.asin(Math.min(1, Math.sqrt(a)));
    }
}
