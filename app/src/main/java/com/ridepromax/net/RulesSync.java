package com.ridepromax.net;

import android.content.Context;

import com.ridepromax.data.DemoStore;
import com.ridepromax.engine.Decision;
import com.ridepromax.engine.RideRequest;
import com.ridepromax.engine.RideRules;

import org.json.JSONArray;
import org.json.JSONObject;

/** Pushes the rider's rules and ride evaluations to the server (best effort, only for server accounts). */
public final class RulesSync {
    private RulesSync() {}

    public static void pushRules(Context c, DemoStore s) {
        if (!s.apiSession() || !ApiClient.configured(c)) return;
        try {
            RideRules r = s.rules();
            JSONObject b = new JSONObject()
                    .put("minFare", r.minFareOn ? r.minFare : 0)
                    .put("maxPickupKm", r.maxPickupKmOn ? r.maxPickupKm : 100)
                    .put("maxPickupMin", r.maxPickupMinOn ? r.maxPickupMin : 240)
                    .put("minFarePerKm", r.minFarePerKmOn ? r.minFarePerKm : 0)
                    .put("categories", new JSONArray(r.categories))
                    .put("hourFrom", r.hoursOn ? r.startHour : 0)
                    .put("hourTo", r.hoursOn ? r.endHour : 24)
                    .put("minRating", r.ratingOn ? r.minRating : 0)
                    .put("platforms", new JSONObject().put("Rapido", r.rapidoEnabled).put("Uber", r.uberEnabled)
                            .put("Ola", r.olaEnabled).put("Porter", r.porterEnabled));
            ApiClient.call(c, "PUT", "ride-rules", b, true, x -> { });
        } catch (Exception ignored) { }
    }

    public static void pushEvent(Context c, DemoStore s, RideRequest ride, Decision d) {
        if (!s.apiSession() || !ApiClient.configured(c)) return;
        try {
            JSONObject rj = new JSONObject().put("category", ride.category).put("fare", ride.fare)
                    .put("pickupKm", ride.pickupKm).put("tripKm", ride.tripKm);
            JSONObject b = new JSONObject().put("client_event_id", ride.id).put("platform", ride.platform).put("simulated", ride.simulated)
                    .put("outcome", d.outcome.name()).put("reason", d.reasonText())
                    .put("eval_micros", d.evalNanos / 1000).put("ride", rj);
            ApiClient.call(c, "POST", "ride-events", b, true, x -> { });
        } catch (Exception ignored) { }
    }
}
