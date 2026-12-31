package com.ridepromax.engine;

import java.util.ArrayList;
import java.util.List;

/**
 * Pure Java rule evaluation, no Android dependencies, so it is unit-testable on the JVM.
 *
 * A rule that depends on a field the platform did not provide (NaN) cannot be satisfied, so the
 * ride is rejected with a "not provided" reason. We never guess missing data.
 */
public final class RuleEngine {
    private RuleEngine() {}

    public static Decision evaluate(RideRequest r, RideRules rules, boolean engineRunning) {
        long t0 = System.nanoTime();
        List<String> why = new ArrayList<>();

        if (!engineRunning) {
            why.add("Automation is not running");
            return new Decision(Decision.Outcome.SKIPPED, why, System.nanoTime() - t0);
        }
        if (r.platform.equals("Rapido") && !rules.rapidoEnabled) {
            why.add("Rapido is switched off in Platform Settings");
            return new Decision(Decision.Outcome.SKIPPED, why, System.nanoTime() - t0);
        }
        if (r.platform.equals("Uber") && !rules.uberEnabled) {
            why.add("Uber is switched off in Platform Settings");
            return new Decision(Decision.Outcome.SKIPPED, why, System.nanoTime() - t0);
        }

        if (r.platform.equals("Ola") && !rules.olaEnabled) {
            why.add("Ola is switched off in Platform Settings");
            return new Decision(Decision.Outcome.SKIPPED, why, System.nanoTime() - t0);
        }
        if (r.platform.equals("Porter") && !rules.porterEnabled) {
            why.add("Porter is switched off in Platform Settings");
            return new Decision(Decision.Outcome.SKIPPED, why, System.nanoTime() - t0);
        }
        if (rules.minFareOn) {
            if (Double.isNaN(r.fare)) why.add("Fare not provided");
            else if (r.fare < rules.minFare) why.add("Fare ₹" + fmt(r.fare) + " is below minimum ₹" + fmt(rules.minFare));
        }
        if (rules.maxFareOn) {
            if (Double.isNaN(r.fare)) why.add("Fare not provided");
            else if (r.fare > rules.maxFare) why.add("Fare ₹" + fmt(r.fare) + " is above maximum ₹" + fmt(rules.maxFare));
        }
        if (rules.minTripKmOn) {
            if (Double.isNaN(r.tripKm) && !rules.allowNoDrop) why.add("Trip distance not provided");
            else if (r.tripKm < rules.minTripKm) why.add("Trip " + fmt(r.tripKm) + " km is below minimum " + fmt(rules.minTripKm) + " km");
        }
        if (rules.maxTripKmOn) {
            if (Double.isNaN(r.tripKm) && !rules.allowNoDrop) why.add("Trip distance not provided");
            else if (r.tripKm > rules.maxTripKm) why.add("Trip " + fmt(r.tripKm) + " km is above maximum " + fmt(rules.maxTripKm) + " km");
        }
        if (rules.maxPickupKmOn) {
            if (Double.isNaN(r.pickupKm) && !rules.allowNoPickup) why.add("Pickup distance not provided");
            else if (r.pickupKm > rules.maxPickupKm) why.add("Pickup " + fmt(r.pickupKm) + " km is above maximum " + fmt(rules.maxPickupKm) + " km");
        }
        if (rules.maxPickupMinOn) {
            if (Double.isNaN(r.pickupMin)) why.add("Pickup time not provided");
            else if (r.pickupMin > rules.maxPickupMin) why.add("Pickup " + fmt(r.pickupMin) + " min is above maximum " + fmt(rules.maxPickupMin) + " min");
        }
        if (rules.minFarePerKmOn) {
            double fpk = r.farePerKm();
            if (Double.isNaN(fpk)) why.add("Fare per km cannot be computed");
            else if (fpk < rules.minFarePerKm) why.add("₹" + fmt(fpk) + "/km is below minimum ₹" + fmt(rules.minFarePerKm) + "/km");
        }
        if (rules.categoriesOn && !rules.categories.contains(r.category)) {
            why.add(r.category + " is not in your allowed ride types");
        }
        if (rules.hoursOn && !inHours(r.hourOfDay, rules.startHour, rules.endHour)) {
            why.add("Outside operating hours (" + rules.startHour + ":00–" + rules.endHour + ":00)");
        }
        if (rules.vehicleOn) {
            if (r.vehicle == null) { if (!r.platform.equals("Porter") && !"Parcel".equals(r.serviceType)) why.add("Vehicle type not provided"); }   // Porter cards never show it
            else if (!rules.vehicles.contains(r.vehicle)) why.add(r.vehicle + " is not in your selected vehicles");
        }
        if (rules.serviceOn) {
            if (r.serviceType == null) { if (!r.platform.equals("Porter")) why.add("Ride or parcel not provided"); }   // Porter cards never show it
            else if (!rules.services.contains(r.serviceType)) why.add(r.serviceType + " is not in your selected services");
        }
        if (rules.minPickupKmOn) {
            if (Double.isNaN(r.pickupKm)) why.add("Pickup distance not provided");
            else if (r.pickupKm < rules.minPickupKm) why.add("Pickup " + fmt(r.pickupKm) + " km is below minimum " + fmt(rules.minPickupKm) + " km");
        }
        if (rules.avoidOn && r.destination != null) {
            String dl = r.destination.toLowerCase(java.util.Locale.ROOT);
            for (String w : rules.avoidWords) if (!w.isEmpty() && PlaceMatch.matches(dl, w)) { why.add("Drop is in a place you avoid: " + w); break; }
        }
        if (rules.destinationOn) {
            if (r.destination == null) why.add("Destination not provided");
            else {
                String d = r.destination.toLowerCase(java.util.Locale.ROOT);
                boolean hit = false;
                for (String w : rules.destinationWords) if (!w.isEmpty() && d.contains(w.toLowerCase(java.util.Locale.ROOT))) { hit = true; break; }
                if (!hit) why.add("Destination '" + r.destination + "' is not in your preferred areas");
            }
        }
        if (rules.ratingOn) {
            if (Double.isNaN(r.riderRating)) why.add("Rider rating not provided");
            else if (r.riderRating < rules.minRating) why.add("Rider rating " + fmt(r.riderRating) + " is below " + fmt(rules.minRating));
        }

        Decision.Outcome o = why.isEmpty() ? Decision.Outcome.MATCHED : Decision.Outcome.REJECTED;
        return new Decision(o, why, System.nanoTime() - t0);
    }

    /** start inclusive, end exclusive; supports windows that cross midnight (e.g. 20 to 4). */
    static boolean inHours(int hour, int start, int end) {
        if (start < end) return hour >= start && hour < end;
        return hour >= start || hour < end;
    }

    private static String fmt(double v) {
        return v == Math.rint(v) ? String.valueOf((long) v) : String.format(java.util.Locale.US, "%.1f", v);
    }
}
