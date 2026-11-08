package com.ridepromax.engine;

import java.util.Random;

/** Generates SIMULATED ride offers for testing the rule engine. Nothing here is real platform data. */
public final class RideSimulator {
    private static final String[] PLATFORMS = {"Rapido", "Uber", "Ola", "Porter"};
    private static final String[] CATEGORIES = {"Bike", "Auto", "Cab", "Parcel"};
    private final Random rnd;
    private int counter = 0;

    public RideSimulator(long seed) {
        rnd = new Random(seed);
    }

    public RideRequest next(int hourOfDay) {
        counter++;
        String platform = PLATFORMS[rnd.nextInt(PLATFORMS.length)];
        String cat = CATEGORIES[rnd.nextInt(CATEGORIES.length)];
        double tripKm = round1(1 + rnd.nextDouble() * 24);
        double perKm = 6 + rnd.nextDouble() * 10;
        double fare = Math.round(tripKm * perKm + 15);
        double pickupKm = round1(0.3 + rnd.nextDouble() * 4);
        double pickupMin = Math.round(pickupKm * 3 + rnd.nextInt(4));
        double rating = round1(3.4 + rnd.nextDouble() * 1.6);
        return new RideRequest("SIM-" + System.currentTimeMillis() % 100000 + "-" + counter, platform, cat,
                fare, pickupKm, pickupMin, tripKm, rating, hourOfDay, true);
    }

    private static double round1(double v) {
        return Math.round(v * 10.0) / 10.0;
    }
}
