package com.ridepromax.engine;

/** A ride offer as seen by the rule engine. In this build every instance is SIMULATED. */
public final class RideRequest {
    public final String id;
    public final String platform;      // "Rapido" or "Uber"
    public final String category;      // "Bike", "Auto", "Cab", "Parcel"
    public final double fare;          // rupees; NaN = not provided
    public final double pickupKm;      // NaN = not provided
    public final double pickupMin;     // NaN = not provided
    public final double tripKm;        // NaN = not provided
    public final double riderRating;   // NaN = not provided
    public final int hourOfDay;        // 0-23, local time of the offer
    public final boolean simulated;
    public String destination = null;  // null = not provided
    public String vehicle = null;      // Bike / Auto / Cab, null = not provided
    public String serviceType = null;  // Ride / Parcel, null = not provided

    public RideRequest(String id, String platform, String category, double fare, double pickupKm,
                       double pickupMin, double tripKm, double riderRating, int hourOfDay,
                       boolean simulated) {
        this.id = id;
        this.platform = platform;
        this.category = category;
        this.fare = fare;
        this.pickupKm = pickupKm;
        this.pickupMin = pickupMin;
        this.tripKm = tripKm;
        this.riderRating = riderRating;
        this.hourOfDay = hourOfDay;
        this.simulated = simulated;
    }

    public double farePerKm() {
        if (Double.isNaN(fare) || Double.isNaN(tripKm) || tripKm <= 0) return Double.NaN;
        return fare / tripKm;
    }
}
