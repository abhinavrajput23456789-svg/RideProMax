package com.ridepromax.data;

import android.content.Context;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.Calendar;

/** Today's ride counts, worked out from the ride history stored on the phone. Nothing is sent to a server. */
public final class RideStats {
    public int checked;
    public int accepted;
    public int rejected;
    /** Sum of the fares of accepted rides, as read from the offer screens. An estimate only. */
    public double earned;

    private RideStats() {}

    public static RideStats today(Context c) {
        RideStats r = new RideStats();
        try {
            Calendar cal = Calendar.getInstance();
            cal.set(Calendar.HOUR_OF_DAY, 0);
            cal.set(Calendar.MINUTE, 0);
            cal.set(Calendar.SECOND, 0);
            cal.set(Calendar.MILLISECOND, 0);
            long start = cal.getTimeInMillis();

            JSONArray h = new DemoStore(c).history();
            for (int i = 0; i < h.length(); i++) {
                JSONObject o = h.optJSONObject(i);
                if (o == null || o.optBoolean("simulated", false)) continue;
                if (o.optLong("ts", 0L) < start) continue;
                r.checked++;
                if ("MATCHED".equals(o.optString("outcome"))) {
                    r.accepted++;
                    double f = o.optDouble("fare", 0.0);
                    if (!Double.isNaN(f) && f > 0) r.earned += f;
                } else {
                    r.rejected++;
                }
            }
        } catch (Throwable ignored) {
        }
        return r;
    }
}
