package com.ridepromax.engine;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Pulls ride facts out of notification / screen text. A field is filled ONLY when the text clearly
 * labels it; otherwise it stays NaN / null ("unavailable"). Nothing is guessed.
 * Handles ₹ / Rs / INR / रु, commas, decimals, English and common Hindi labels.
 */
public final class RideTextParser {
    private RideTextParser() {}

    public static final class Parsed {
        public double fare = Double.NaN;
        public double pickupKm = Double.NaN;
        public double pickupMin = Double.NaN;
        public double tripKm = Double.NaN;
        public String category = null;     // Bike, Auto, Cab, Parcel
        public String vehicle = null;      // Bike, Auto, Cab
        public String serviceType = null;  // Ride, Parcel
        public String destination = null;
        public String rideId = null;       // only when the text labels one
        public boolean looksLikeOffer = false;
        /** 0..1: share of the 5 core fields (fare, pickup km, pickup min, trip km, category) found. */
        public double confidence = 0;
        public final List<String> missing = new ArrayList<>();

        /** Stable key for duplicate detection: a labelled ride id if present, else the facts. */
        public String key(String pkg) {
            if (rideId != null) return pkg + "|id|" + rideId;
            return pkg + "|" + fare + "|" + pickupKm + "|" + pickupMin + "|" + tripKm + "|" + category + "|" + destination;
        }
    }

    private static final String NUM = "([0-9][0-9,]*(?:\\.[0-9]+)?)";
    private static final int CI = Pattern.CASE_INSENSITIVE | Pattern.UNICODE_CASE;
    private static final Pattern FARE = Pattern.compile("(?:₹|Rs\\.?|INR|रु\\.?|रुपये)\\s*" + NUM + "|" + NUM + "\\s*(?:₹|रुपये|rupees)", CI);
    private static final Pattern PICKUP_KM_A = Pattern.compile(NUM + "\\s*(?:km|किमी|कि\\.मी\\.?)\\s*(?:away|from you|pickup|दूर)", CI);
    private static final Pattern PICKUP_KM_B = Pattern.compile("(?:pick-?up|पिकअप)[^0-9]{0,20}" + NUM + "\\s*(?:km|किमी)", CI);
    private static final Pattern PICKUP_MIN_A = Pattern.compile(NUM + "\\s*(?:min(?:s|utes)?|मिनट)\\s*(?:away|from you|pickup|दूर)", CI);
    private static final Pattern PICKUP_MIN_B = Pattern.compile("(?:pick-?up|पिकअप)[^0-9]{0,20}" + NUM + "\\s*(?:min|मिनट)", CI);
    private static final Pattern TRIP_KM = Pattern.compile("(?:trip|ride|drop|total|यात्रा|ट्रिप)\\s*(?:distance|दूरी)?[^0-9]{0,20}" + NUM + "\\s*(?:km|किमी)", CI);
    private static final Pattern DEST = Pattern.compile("(?:drop|destination|to|गंतव्य|ड्रॉप)\\s*[:\\-]\\s*([^|\\n]{3,60})", CI);
    private static final Pattern RIDE_ID = Pattern.compile("(?:ride|trip|booking|order)\\s*(?:id|no|#)\\s*[:#\\-]?\\s*([A-Za-z0-9\\-]{5,32})", CI);
    private static final Pattern OFFER_WORDS = Pattern.compile("accept|new ride|ride request|pick-?up|trip|booking|नई राइड|स्वीकार|पिकअप", CI);
    private static final Pattern NOT_OFFER = Pattern.compile("otp|payment (?:of|received)|wallet|recharge|cashback|earned|earnings|withdraw|invoice|credited|debited|offer ends|promo|coupon|incentive", CI);

    public static Parsed parse(String text) {
        Parsed p = new Parsed();
        if (text == null || text.isEmpty()) { fillMissing(p); return p; }
        Matcher m = FARE.matcher(text);
        if (m.find()) p.fare = num((m.group(1) != null ? m.group(1) : m.group(2)).replace(",", ""));
        p.pickupKm = first(text, PICKUP_KM_A, PICKUP_KM_B);
        p.pickupMin = first(text, PICKUP_MIN_A, PICKUP_MIN_B);
        m = TRIP_KM.matcher(text);
        if (m.find()) p.tripKm = num(m.group(1));
        String t = text.toLowerCase(Locale.ROOT);
        boolean parcel = t.contains("parcel") || t.contains("delivery") || t.contains("पार्सल");
        if (t.contains("bike") || t.contains("बाइक")) p.vehicle = "Bike";
        else if (t.contains("auto") || t.contains("ऑटो")) p.vehicle = "Auto";
        else if (t.contains("cab") || t.contains("sedan") || t.contains("suv") || t.contains("prime") || t.contains("uberx") || t.contains("कैब")) p.vehicle = "Cab";
        if (parcel) p.serviceType = "Parcel";
        else if (p.vehicle != null || t.contains("ride")) p.serviceType = "Ride";
        p.category = parcel ? "Parcel" : p.vehicle;
        m = DEST.matcher(text);
        if (m.find()) p.destination = m.group(1).trim();
        m = RIDE_ID.matcher(text);
        if (m.find()) p.rideId = m.group(1);
        p.looksLikeOffer = !Double.isNaN(p.fare) && OFFER_WORDS.matcher(text).find() && !NOT_OFFER.matcher(text).find();
        fillMissing(p);
        return p;
    }

    private static void fillMissing(Parsed p) {
        int found = 0;
        if (Double.isNaN(p.fare)) p.missing.add("fare"); else found++;
        if (Double.isNaN(p.pickupKm)) p.missing.add("pickupKm"); else found++;
        if (Double.isNaN(p.pickupMin)) p.missing.add("pickupMin"); else found++;
        if (Double.isNaN(p.tripKm)) p.missing.add("tripKm"); else found++;
        if (p.category == null) p.missing.add("category"); else found++;
        if (p.destination == null) p.missing.add("destination");
        p.confidence = found / 5.0;
    }

    private static double first(String text, Pattern a, Pattern b) {
        Matcher m = a.matcher(text);
        if (m.find()) return num(m.group(1).replace(",", ""));
        m = b.matcher(text);
        if (m.find()) return num(m.group(1).replace(",", ""));
        return Double.NaN;
    }

    private static double num(String s) {
        try { return Double.parseDouble(s); } catch (NumberFormatException e) { return Double.NaN; }
    }
}
