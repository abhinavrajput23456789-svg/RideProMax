package com.ridepromax.engine;

import static org.junit.Assert.*;
import org.junit.Test;

public class GuardStatsTest {
    @Test public void duplicateIsBlocked() {
        OfferGuard g = new OfferGuard(15000);
        assertEquals(OfferGuard.Verdict.OK, g.admit("a", 1000, 1000));
        assertEquals(OfferGuard.Verdict.DUPLICATE, g.admit("a", 1000, 1100));
    }
    @Test public void expiredIsBlocked() {
        OfferGuard g = new OfferGuard(15000);
        assertEquals(OfferGuard.Verdict.EXPIRED, g.admit("b", 0, 15001));
        assertEquals(OfferGuard.Verdict.OK, g.admit("c", 0, 15000));
    }
    @Test public void missingIdNeverActs() {
        assertEquals(OfferGuard.Verdict.EXPIRED, new OfferGuard(1000).admit("", 0, 0));
        assertEquals(OfferGuard.Verdict.EXPIRED, new OfferGuard(1000).admit(null, 0, 0));
    }
    @Test public void percentiles() {
        long[] s = new long[100];
        for (int i = 0; i < 100; i++) s[i] = i + 1;
        LatencyStats st = LatencyStats.of(s);
        assertEquals(50, st.medianNanos);
        assertEquals(95, st.p95Nanos);
        assertEquals(99, st.p99Nanos);
        assertEquals(100, st.maxNanos);
        assertNull(LatencyStats.of(new long[0]));
    }
    @Test public void boundedMemory() {
        OfferGuard g = new OfferGuard(1000);
        for (int i = 0; i < 2000; i++) assertEquals(OfferGuard.Verdict.OK, g.admit("id" + i, i, i));
    }

    @Test public void sameKeyAllowedAgainAfterTtl() {
        OfferGuard g = new OfferGuard(15000);
        assertEquals(OfferGuard.Verdict.OK, g.admit("k", 0, 0));
        assertEquals(OfferGuard.Verdict.DUPLICATE, g.admit("k", 10000, 10000));
        assertEquals(OfferGuard.Verdict.OK, g.admit("k", 40000, 40000));
    }
    @Test public void parserReadsLabelledFieldsOnly() {
        RideTextParser.Parsed p = RideTextParser.parse("New ride request: Bike | Fare ₹1,250.50 | Pickup 1.2 km away | 4 min away | Trip distance 7.5 km | Drop: MI Road");
        assertTrue(p.looksLikeOffer);
        assertTrue(p.fare == 1250.5 && p.pickupKm == 1.2 && p.pickupMin == 4 && p.tripKm == 7.5);
        assertEquals("Bike", p.category);
        assertEquals("MI Road", p.destination);
    }
    @Test public void parserLeavesUnknownAsMissing() {
        RideTextParser.Parsed p = RideTextParser.parse("Offer ₹80 accept now 3 km");
        assertTrue(Double.isNaN(p.pickupKm) && Double.isNaN(p.tripKm) && Double.isNaN(p.pickupMin));
        assertNull(p.category);
        assertTrue(p.looksLikeOffer);
    }
    @Test public void parserIgnoresNonOffers() {
        assertTrue(!RideTextParser.parse("Your OTP is 123456").looksLikeOffer);
        assertTrue(!RideTextParser.parse("Payment of ₹500 received").looksLikeOffer);
        assertTrue(!RideTextParser.parse("").looksLikeOffer);
    }
    @Test public void maxFareAndTripRules() {
        RideRules r = new RideRules();
        r.maxFareOn = true; r.maxFare = 100; r.minTripKmOn = true; r.minTripKm = 2; r.maxPickupKmOn = false; r.minFareOn = false; r.categoriesOn = false;
        RideRequest ok = new RideRequest("a", "Rapido", "Bike", 90, Double.NaN, Double.NaN, 5, Double.NaN, 10, false);
        RideRequest high = new RideRequest("b", "Rapido", "Bike", 150, Double.NaN, Double.NaN, 5, Double.NaN, 10, false);
        RideRequest shortTrip = new RideRequest("c", "Rapido", "Bike", 90, Double.NaN, Double.NaN, 1, Double.NaN, 10, false);
        assertEquals(Decision.Outcome.MATCHED, RuleEngine.evaluate(ok, r, true).outcome);
        assertEquals(Decision.Outcome.REJECTED, RuleEngine.evaluate(high, r, true).outcome);
        assertEquals(Decision.Outcome.REJECTED, RuleEngine.evaluate(shortTrip, r, true).outcome);
    }

    private static RideRequest rr(double fare, double pk, double pm, double tk, String cat, int hour) {
        return new RideRequest("x", "Rapido", cat, fare, pk, pm, tk, Double.NaN, hour, false);
    }
    private static RideRules none() {
        RideRules r = new RideRules();
        r.minFareOn = false; r.maxFareOn = false; r.minTripKmOn = false; r.maxTripKmOn = false; r.maxPickupKmOn = false;
        r.maxPickupMinOn = false; r.minFarePerKmOn = false; r.categoriesOn = false; r.hoursOn = false; r.ratingOn = false; r.destinationOn = false;
        return r;
    }
    private static Decision.Outcome ev(RideRequest q, RideRules r) { return RuleEngine.evaluate(q, r, true).outcome; }

    @Test public void minFareFilter() {
        RideRules r = none(); r.minFareOn = true; r.minFare = 60;
        assertEquals(Decision.Outcome.MATCHED, ev(rr(60, 1, 5, 4, "Bike", 10), r));
        assertEquals(Decision.Outcome.REJECTED, ev(rr(59.9, 1, 5, 4, "Bike", 10), r));
        assertEquals(Decision.Outcome.REJECTED, ev(rr(Double.NaN, 1, 5, 4, "Bike", 10), r));
    }
    @Test public void maxTripFilter() {
        RideRules r = none(); r.maxTripKmOn = true; r.maxTripKm = 10;
        assertEquals(Decision.Outcome.MATCHED, ev(rr(80, 1, 5, 10, "Bike", 10), r));
        assertEquals(Decision.Outcome.REJECTED, ev(rr(80, 1, 5, 10.1, "Bike", 10), r));
        assertEquals(Decision.Outcome.REJECTED, ev(rr(80, 1, 5, Double.NaN, "Bike", 10), r));
    }
    @Test public void pickupKmAndMinFilters() {
        RideRules r = none(); r.maxPickupKmOn = true; r.maxPickupKm = 2; r.maxPickupMinOn = true; r.maxPickupMin = 8;
        assertEquals(Decision.Outcome.MATCHED, ev(rr(80, 2, 8, 5, "Bike", 10), r));
        assertEquals(Decision.Outcome.REJECTED, ev(rr(80, 2.1, 8, 5, "Bike", 10), r));
        assertEquals(Decision.Outcome.REJECTED, ev(rr(80, 2, 9, 5, "Bike", 10), r));
        assertEquals(Decision.Outcome.REJECTED, ev(rr(80, Double.NaN, 8, 5, "Bike", 10), r));
    }
    @Test public void farePerKmFilter() {
        RideRules r = none(); r.minFarePerKmOn = true; r.minFarePerKm = 8;
        assertEquals(Decision.Outcome.MATCHED, ev(rr(80, 1, 5, 10, "Bike", 10), r));
        assertEquals(Decision.Outcome.REJECTED, ev(rr(79, 1, 5, 10, "Bike", 10), r));
        assertEquals(Decision.Outcome.REJECTED, ev(rr(80, 1, 5, Double.NaN, "Bike", 10), r));
    }
    @Test public void categoryFilter() {
        RideRules r = none(); r.categoriesOn = true; r.categories = new java.util.LinkedHashSet<>(java.util.Arrays.asList("Bike"));
        assertEquals(Decision.Outcome.MATCHED, ev(rr(80, 1, 5, 4, "Bike", 10), r));
        assertEquals(Decision.Outcome.REJECTED, ev(rr(80, 1, 5, 4, "Cab", 10), r));
        assertEquals(Decision.Outcome.REJECTED, ev(rr(80, 1, 5, 4, "Unknown", 10), r));
    }
    @Test public void hoursFilterIncludingMidnightWindow() {
        RideRules r = none(); r.hoursOn = true; r.startHour = 6; r.endHour = 22;
        assertEquals(Decision.Outcome.MATCHED, ev(rr(80, 1, 5, 4, "Bike", 6), r));
        assertEquals(Decision.Outcome.REJECTED, ev(rr(80, 1, 5, 4, "Bike", 22), r));
        r.startHour = 20; r.endHour = 4;
        assertEquals(Decision.Outcome.MATCHED, ev(rr(80, 1, 5, 4, "Bike", 2), r));
        assertEquals(Decision.Outcome.REJECTED, ev(rr(80, 1, 5, 4, "Bike", 12), r));
    }
    @Test public void destinationFilter() {
        RideRules r = none(); r.destinationOn = true; r.destinationWords.add("Mansarovar");
        RideRequest a = rr(80, 1, 5, 4, "Bike", 10); a.destination = "Sector 5, mansarovar, Jaipur";
        RideRequest b = rr(80, 1, 5, 4, "Bike", 10); b.destination = "Airport";
        RideRequest c = rr(80, 1, 5, 4, "Bike", 10);
        assertEquals(Decision.Outcome.MATCHED, ev(a, r));
        assertEquals(Decision.Outcome.REJECTED, ev(b, r));
        assertEquals(Decision.Outcome.REJECTED, ev(c, r));
    }
    @Test public void platformSwitchSkips() {
        RideRules r = none(); r.rapidoEnabled = false;
        assertEquals(Decision.Outcome.SKIPPED, ev(rr(80, 1, 5, 4, "Bike", 10), r));
    }
    @Test public void engineStoppedSkips() {
        assertEquals(Decision.Outcome.SKIPPED, RuleEngine.evaluate(rr(80, 1, 5, 4, "Bike", 10), none(), false).outcome);
    }
    @Test public void validationCatchesBadValues() {
        RideRules r = none(); r.minTripKmOn = true; r.minTripKm = 5; r.maxTripKmOn = true; r.maxTripKm = 2;
        assertTrue(!r.validate().isEmpty());
        r = none(); r.destinationOn = true;
        assertTrue(!r.validate().isEmpty());
    }
    @Test public void parserHindiAndConfidence() {
        RideTextParser.Parsed p = RideTextParser.parse("नई राइड | किराया ₹95 | पिकअप 2 किमी दूर | 6 मिनट दूर | Ride ID: AB12345");
        assertTrue(p.looksLikeOffer);
        assertTrue(p.fare == 95 && p.pickupKm == 2 && p.pickupMin == 6);
        assertEquals("AB12345", p.rideId);
        assertTrue(p.missing.contains("tripKm") && p.confidence > 0.55 && p.confidence < 0.65);
    }
    @Test public void parserRejectsPromoAndWalletText() {
        assertTrue(!RideTextParser.parse("Earned ₹500 incentive, accept the offer now").looksLikeOffer);
        assertTrue(!RideTextParser.parse("Wallet recharge ₹200 successful, pickup tip").looksLikeOffer);
    }
    @Test public void parserKeyUsesRideIdWhenPresent() {
        RideTextParser.Parsed a = RideTextParser.parse("New ride Ride ID: Z99999 ₹80");
        RideTextParser.Parsed b = RideTextParser.parse("New ride Ride ID: Z99999 ₹82");
        assertEquals(a.key("p"), b.key("p"));
    }
}
