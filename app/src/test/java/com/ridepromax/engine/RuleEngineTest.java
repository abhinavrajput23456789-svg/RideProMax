package com.ridepromax.engine;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import java.util.Arrays;
import java.util.LinkedHashSet;
import org.junit.Test;

public class RuleEngineTest {
    private static final double NA = Double.NaN;

    private RideRequest ride(String platform, String cat, double fare, double pickupKm, double tripKm, int hour) {
        return new RideRequest("T", platform, cat, fare, pickupKm, 5, tripKm, 4.6, hour, true);
    }

    @Test public void passesWhenAllRulesMet() {
        RideRules r = RideRules.defaults();
        Decision d = RuleEngine.evaluate(ride("Rapido", "Bike", 120, 1.0, 12, 10), r, true);
        assertEquals(Decision.Outcome.MATCHED, d.outcome);
    }

    @Test public void rejectsLowFare() {
        Decision d = RuleEngine.evaluate(ride("Rapido", "Bike", 40, 1.0, 12, 10), RideRules.defaults(), true);
        assertEquals(Decision.Outcome.REJECTED, d.outcome);
        assertTrue(d.reasonText().contains("below minimum"));
    }

    @Test public void rejectsFarPickup() {
        Decision d = RuleEngine.evaluate(ride("Uber", "Bike", 120, 3.5, 12, 10), RideRules.defaults(), true);
        assertEquals(Decision.Outcome.REJECTED, d.outcome);
    }

    @Test public void rejectsDisallowedCategory() {
        Decision d = RuleEngine.evaluate(ride("Uber", "Cab", 300, 1.0, 12, 10), RideRules.defaults(), true);
        assertEquals(Decision.Outcome.REJECTED, d.outcome);
        assertTrue(d.reasonText().contains("Cab"));
    }

    @Test public void skippedWhenEngineStopped() {
        Decision d = RuleEngine.evaluate(ride("Rapido", "Bike", 120, 1, 12, 10), RideRules.defaults(), false);
        assertEquals(Decision.Outcome.SKIPPED, d.outcome);
    }

    @Test public void skippedWhenPlatformOff() {
        RideRules r = RideRules.defaults();
        r.uberEnabled = false;
        Decision d = RuleEngine.evaluate(ride("Uber", "Bike", 120, 1, 12, 10), r, true);
        assertEquals(Decision.Outcome.SKIPPED, d.outcome);
    }

    @Test public void missingFieldIsNeverGuessed() {
        Decision d = RuleEngine.evaluate(new RideRequest("T", "Rapido", "Bike", NA, 1, 5, 10, 4.5, 10, true),
                RideRules.defaults(), true);
        assertEquals(Decision.Outcome.REJECTED, d.outcome);
        assertTrue(d.reasonText().contains("not provided"));
    }

    @Test public void farePerKmRule() {
        RideRules r = RideRules.defaults();
        r.minFarePerKmOn = true;
        r.minFarePerKm = 10;
        Decision d = RuleEngine.evaluate(ride("Rapido", "Bike", 100, 1, 20, 10), r, true); // 5/km
        assertEquals(Decision.Outcome.REJECTED, d.outcome);
    }

    @Test public void hoursWindowCrossingMidnight() {
        assertTrue(RuleEngine.inHours(23, 20, 4));
        assertTrue(RuleEngine.inHours(2, 20, 4));
        assertTrue(!RuleEngine.inHours(12, 20, 4));
        assertTrue(RuleEngine.inHours(6, 6, 22));
        assertTrue(!RuleEngine.inHours(22, 6, 22));
    }

    @Test public void ratingRule() {
        RideRules r = RideRules.defaults();
        r.ratingOn = true;
        r.minRating = 4.8;
        Decision d = RuleEngine.evaluate(ride("Rapido", "Bike", 120, 1, 12, 10), r, true); // rating 4.6
        assertEquals(Decision.Outcome.REJECTED, d.outcome);
    }

    @Test public void validationCatchesBadInput() {
        RideRules r = RideRules.defaults();
        r.minFare = -5;
        r.categories = new LinkedHashSet<>(Arrays.<String>asList());
        assertEquals(2, r.validate().size());
    }

    @Test public void disabledRulesPassEverything() {
        RideRules r = RideRules.defaults();
        r.minFareOn = false; r.maxPickupKmOn = false; r.categoriesOn = false;
        Decision d = RuleEngine.evaluate(ride("Rapido", "Cab", 1, 50, 1, 3), r, true);
        assertEquals(Decision.Outcome.MATCHED, d.outcome);
    }

    private RideRules open() { RideRules r = RideRules.fresh(); r.rapidoEnabled = true; r.uberEnabled = true; return r; }

    @Test public void vehicleFilterRejectsOtherVehicle() {
        RideRules r = open(); r.vehicleOn = true; r.vehicles = new LinkedHashSet<>(Arrays.asList("Bike"));
        RideRequest q = ride("Rapido", "Bike", 120, 1.0, 12, 10); q.vehicle = "Cab";
        assertEquals(Decision.Outcome.REJECTED, RuleEngine.evaluate(q, r, true).outcome);
        q.vehicle = "Bike";
        assertEquals(Decision.Outcome.MATCHED, RuleEngine.evaluate(q, r, true).outcome);
    }

    @Test public void serviceFilterParcelOnly() {
        RideRules r = open(); r.serviceOn = true; r.services = new LinkedHashSet<>(Arrays.asList("Parcel"));
        RideRequest q = ride("Rapido", "Bike", 120, 1.0, 12, 10); q.serviceType = "Ride";
        assertEquals(Decision.Outcome.REJECTED, RuleEngine.evaluate(q, r, true).outcome);
        q.serviceType = "Parcel";
        assertEquals(Decision.Outcome.MATCHED, RuleEngine.evaluate(q, r, true).outcome);
    }

    @Test public void minPickupRejectsTooClose() {
        RideRules r = open(); r.minPickupKmOn = true; r.minPickupKm = 1;
        assertEquals(Decision.Outcome.REJECTED, RuleEngine.evaluate(ride("Rapido", "Bike", 120, 0.4, 12, 10), r, true).outcome);
        assertEquals(Decision.Outcome.MATCHED, RuleEngine.evaluate(ride("Rapido", "Bike", 120, 1.5, 12, 10), r, true).outcome);
    }

    @Test public void avoidPlaceRejectsAndUnknownDropPasses() {
        RideRules r = open(); r.avoidOn = true; r.avoidWords = new LinkedHashSet<>(Arrays.asList("Airport"));
        RideRequest q = ride("Rapido", "Bike", 120, 1.0, 12, 10); q.destination = "Jaipur Airport Road";
        assertEquals(Decision.Outcome.REJECTED, RuleEngine.evaluate(q, r, true).outcome);
        q.destination = null;
        assertEquals(Decision.Outcome.MATCHED, RuleEngine.evaluate(q, r, true).outcome);
    }
}
