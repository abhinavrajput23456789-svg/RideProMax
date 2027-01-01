package com.ridepromax.engine;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

/** User-configurable rules. Every rule can be switched on or off independently. */
public final class RideRules {
    public boolean minFareOn = true;
    public double minFare = 60;

    public boolean maxFareOn = false;
    public double maxFare = 2000;

    public boolean minTripKmOn = false;
    public double minTripKm = 1;

    public boolean maxTripKmOn = false;
    public double maxTripKm = 30;

    public boolean maxPickupKmOn = true;
    public double maxPickupKm = 2;

    public boolean maxPickupMinOn = false;
    public double maxPickupMin = 10;

    public boolean minFarePerKmOn = false;
    public double minFarePerKm = 8;

    public boolean categoriesOn = true;
    public Set<String> categories = new LinkedHashSet<>(Arrays.asList("Bike", "Parcel"));

    public boolean hoursOn = false;
    public int startHour = 6;   // inclusive
    public int endHour = 22;    // exclusive

    /** Destination preference: ride matches only if its destination text contains one of these words. */
    public boolean destinationOn = false;
    public Set<String> destinationWords = new LinkedHashSet<>();

    /** Vehicle (Bike / Auto / Cab) and service (Ride / Parcel) filters. */
    public boolean vehicleOn = false;
    public Set<String> vehicles = new LinkedHashSet<>(Arrays.asList("Bike", "Auto", "Cab"));
    public boolean serviceOn = false;
    public Set<String> services = new LinkedHashSet<>(Arrays.asList("Ride", "Parcel"));

    public boolean allowNoPickup = false;
    public boolean allowNoDrop = false;
    public boolean minPickupKmOn = false;
    public double minPickupKm = 0;

    /** Places to avoid: a ride whose drop text contains one of these words is not matched. */
    public boolean avoidOn = false;
    public Set<String> avoidWords = new LinkedHashSet<>();

    public boolean ratingOn = false;
    public double minRating = 4.0;

    public boolean rapidoEnabled = true;
    public boolean uberEnabled = true;
    public boolean olaEnabled = false;
    public boolean porterEnabled = false;

    public static RideRules defaults() {
        return new RideRules();
    }

    /** Rules for a brand-new rider: ready-made distance rules, everything else off. */
    public static RideRules fresh() {
        RideRules r = new RideRules();
        r.minFareOn = false; r.categoriesOn = false;
        // Ready-made rules: pickup 0 to 1.5 km, drop (trip) 8 to 30 km. The rider can change all of it.
        r.minPickupKmOn = false; r.minPickupKm = 0;
        r.maxPickupKmOn = true; r.maxPickupKm = 1.5;
        r.minTripKmOn = true;   r.minTripKm = 8;
        r.maxTripKmOn = true;   r.maxTripKm = 30;
        r.rapidoEnabled = true; r.uberEnabled = true; r.olaEnabled = true; r.porterEnabled = true;
        return r;
    }

    /** Returns human-readable problems; empty list means the rules are valid. */
    public List<String> validate() {
        List<String> errors = new ArrayList<>();
        if (minFareOn && (minFare < 0 || minFare > 100000)) errors.add("Minimum fare must be between 0 and 100000.");
        if (destinationOn && destinationWords.isEmpty()) errors.add("Add at least one destination word or switch the destination filter off.");
        if (maxFareOn && (maxFare <= 0 || maxFare > 1000000)) errors.add("Maximum fare must be between 1 and 1000000.");
        if (minTripKmOn && (minTripKm < 0 || minTripKm > 1000)) errors.add("Minimum trip distance must be between 0 and 1000 km.");
        if (maxTripKmOn && (maxTripKm <= 0 || maxTripKm > 1000)) errors.add("Maximum trip distance must be between 0.1 and 1000 km.");
        if (minTripKmOn && maxTripKmOn && minTripKm > maxTripKm) errors.add("Minimum trip distance cannot be above the maximum.");
        if (vehicleOn && vehicles.isEmpty()) errors.add("Select at least one vehicle or switch the vehicle filter off.");
        if (serviceOn && services.isEmpty()) errors.add("Select Ride, Parcel or both.");
        if (avoidOn && avoidWords.isEmpty()) errors.add("Add at least one place to avoid or switch that filter off.");
        if (minPickupKmOn && (minPickupKm < 0 || minPickupKm > 100)) errors.add("Minimum pickup distance must be between 0 and 100 km.");
        if (minPickupKmOn && maxPickupKmOn && minPickupKm > maxPickupKm) errors.add("Minimum pickup distance cannot be above the maximum.");
        if (maxPickupKmOn && (maxPickupKm <= 0 || maxPickupKm > 100)) errors.add("Maximum pickup distance must be between 0.1 and 100 km.");
        if (maxPickupMinOn && (maxPickupMin <= 0 || maxPickupMin > 240)) errors.add("Maximum pickup time must be between 1 and 240 minutes.");
        if (minFarePerKmOn && (minFarePerKm < 0 || minFarePerKm > 1000)) errors.add("Minimum fare per km must be between 0 and 1000.");
        if (categoriesOn && categories.isEmpty()) errors.add("Select at least one ride category or switch the category rule off.");
        if (hoursOn && (startHour < 0 || startHour > 23 || endHour < 0 || endHour > 24)) errors.add("Operating hours must be 0-23 (start) and 0-24 (end).");
        if (hoursOn && startHour == endHour) errors.add("Start and end hour cannot be the same.");
        if (ratingOn && (minRating < 1 || minRating > 5)) errors.add("Rating threshold must be between 1 and 5.");
        return errors;
    }

    public String summary() {
        List<String> parts = new ArrayList<>();
        if (minFareOn) parts.add("Fare ≥ ₹" + trim(minFare));
        if (maxPickupKmOn) parts.add("Pickup ≤ " + trim(maxPickupKm) + " km");
        if (maxPickupMinOn) parts.add("Pickup ≤ " + trim(maxPickupMin) + " min");
        if (minFarePerKmOn) parts.add("₹/km ≥ " + trim(minFarePerKm));
        if (categoriesOn) parts.add("Types: " + String.join(", ", categories));
        if (vehicleOn) parts.add("Vehicle: " + String.join("/", vehicles));
        if (serviceOn) parts.add(String.join("/", services) + " only");
        if (minPickupKmOn) parts.add("Pickup ≥ " + trim(minPickupKm) + " km");
        if (avoidOn) parts.add("Avoid: " + String.join("/", avoidWords));
        if (hoursOn) parts.add("Hours " + startHour + ":00–" + endHour + ":00");
        if (maxFareOn) parts.add("Fare ≤ ₹" + trim(maxFare));
        if (minTripKmOn) parts.add("Trip ≥ " + trim(minTripKm) + " km");
        if (maxTripKmOn) parts.add("Trip ≤ " + trim(maxTripKm) + " km");
        if (destinationOn) parts.add("Destination: " + String.join("/", destinationWords));
        if (ratingOn) parts.add("Rating ≥ " + trim(minRating));
        return parts.isEmpty() ? "No rules active — every ride would pass." : String.join(" · ", parts);
    }

    private static String trim(double v) {
        return v == Math.rint(v) ? String.valueOf((long) v) : String.valueOf(v);
    }
}
