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
    private static final Pattern PICKUP_KM_A = Pattern.compile(NUM + "\\s*(?:kms?|किमी|कि\\.मी\\.?)\\s*(?:away|from you|pickup|दूर)", CI);
    private static final Pattern PICKUP_KM_B = Pattern.compile("(?:pick-?up|पिकअप)[^0-9]{0,20}" + NUM + "\\s*(?:kms?|किमी)", CI);
    private static final Pattern PICKUP_MIN_A = Pattern.compile(NUM + "\\s*(?:min(?:s|utes)?|मिनट)\\s*(?:away|from you|pickup|दूर)", CI);
    private static final Pattern PICKUP_MIN_B = Pattern.compile("(?:pick-?up|पिकअप)[^0-9]{0,20}" + NUM + "\\s*(?:min|मिनट)", CI);
    private static final Pattern TRIP_KM = Pattern.compile("(?:trip|ride|drop|total|यात्रा|ट्रिप)\\s*(?:distance|दूरी)?[^0-9]{0,20}" + NUM + "\\s*(?:kms?|किमी)", CI);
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
        boolean parcel = t.contains("parcel") || t.contains("delivery") || t.contains("पार्सल")
                || t.contains("porter") || t.contains("mini truck") || t.contains("tempo") || t.contains("courier");
        if (t.contains("bike") || t.contains("बाइक") || t.contains("moto") || t.contains("two wheeler") || t.contains("2 wheeler")) p.vehicle = "Bike";
        else if (t.contains("auto") || t.contains("ऑटो") || t.contains("3 wheeler") || t.contains("three wheeler")) p.vehicle = "Auto";
        else if (t.contains("cab") || t.contains("sedan") || t.contains("suv") || t.contains("prime") || t.contains("uberx") || t.contains("uber go") || t.contains("ubergo") || t.contains("premier") || t.contains("कैब")) p.vehicle = "Cab";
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

    // =====================================================================================
    //  Screen-text API: parseScreenText() -> ParsedRide (fare incl. tip, max distance)
    // =====================================================================================

    /** Result of {@link #parseScreenText(String)}. Never null; zero means "not found". */
    public static final class ParsedRide {
        /** Total payout = baseFare + tip. 0.0 when no fare was found. */
        public double fare = 0.0;
        /** Largest distance found on screen (trip drop distance). 0.0 when none found. */
        public double distance = 0.0;
        /** First distance on screen when two or more are shown (pickup, then drop). NaN otherwise. */
        public double pickupDistance = Double.NaN;
        /** Full pickup / drop text read from the offer card ("" when it could not be told apart). */
        public String pickupPlace = "";
        public String dropPlace = "";
        /** Short area names for speaking and the popup, e.g. "Malviya Nagar", "MNIT". */
        public String pickupArea = "";
        public String dropArea = "";
        public double baseFare = 0.0;
        public double tip = 0.0;

        public double getFare() { return fare; }
        public double getDistance() { return distance; }
        public boolean hasFare() { return fare > 0.0; }
        public boolean hasDistance() { return distance > 0.0; }

        @Override public String toString() {
            return "ParsedRide{fare=" + fare + ", base=" + baseFare + ", tip=" + tip + ", distance=" + distance + "}";
        }
    }

    private static final String CUR = "(?<![A-Za-z])(?:₹|Rs\\.?|INR|रु\\.?|रुपये|रुपया|rupees?)";
    private static final String AMT = "([0-9][0-9,]*(?:\\.[0-9]+)?)";
    private static final String TIP_WORDS = "(?:tips?|extra|bonus|बख्शीश|बक्शीश|टिप|अतिरिक्त|एक्स्ट्रा)";

    /** "₹59 + ₹30", "Rs. 150 + 20 Tip", "₹59 + ₹30 (Cash)". */
    private static final Pattern FARE_COMBO = Pattern.compile(
            CUR + "\\s*" + AMT + "\\s*\\+\\s*(?:" + CUR + "\\s*)?" + AMT, CI);
    /** Currency before the number: "₹59", "Rs. 150", "INR 120". */
    private static final Pattern FARE_PREFIX = Pattern.compile(CUR + "\\s*" + AMT, CI);
    /** Currency after the number: "120 INR", "59 ₹", "150 rupees". */
    private static final Pattern FARE_SUFFIX = Pattern.compile(
            "(?<![0-9.,])" + AMT + "\\s*(?:INR|₹|रुपये|रुपया|rupees?|Rs\\b\\.?)", CI);
    /** "Customer added ₹30.0 extra", "tip: ₹20", "extra Rs 10". */
    private static final Pattern TIP_BEFORE = Pattern.compile(
            "(?:" + TIP_WORDS + "|added)\\s*[:\\-]?\\s*" + CUR + "\\s*" + AMT, CI);
    /** "₹30 tip", "20 extra", "₹30.0 टिप". */
    private static final Pattern TIP_AFTER = Pattern.compile(
            "(?:" + CUR + "\\s*)?" + AMT + "\\s*\\)?\\s*" + TIP_WORDS, CI);

    private static final String DIST_UNIT =
            "(?:kilometers?|kilometres?|kms?|किलोमीटर|कि\\.?\\s?मी\\.?|किमी|कीमी"
            + "|ಕಿಲೋಮೀಟರ್|ಕಿ\\.?\\s?ಮೀ\\.?|కిలోమీటర్|కి\\.?\\s?మీ\\.?|கிலோமீட்டர்|கி\\.?\\s?மீ\\.?"
            + "|কিলোমিটার|কি\\.?\\s?মি\\.?|કિલોમીટર|કિ\\.?\\s?મી\\.?|കിലോമീറ്റർ|കി\\.?\\s?മീ\\.?"
            + "|ਕਿਲੋਮੀਟਰ|ਕਿ\\.?\\s?ਮੀ\\.?|କିଲୋମିଟର|କି\\.?\\s?ମି\\.?)";
    private static final Pattern DISTANCE = Pattern.compile(
            "(?<![0-9.,])" + AMT + "\\s*" + DIST_UNIT + "(?![A-Za-z])", CI);

    /**
     * Extracts the total fare (base + tip) and the largest distance from flat screen text.
     * Always returns a non-null object; every extraction is individually guarded.
     */
    public static ParsedRide parseScreenText(String screenText) {
        ParsedRide result = new ParsedRide();
        if (screenText == null || screenText.trim().isEmpty()) return result;

        String text;
        try {
            text = normalizeDigits(screenText);
        } catch (Throwable t) {
            text = screenText;
        }

        try {
            extractFare(text, result);
        } catch (Throwable ignored) {
            result.fare = 0.0; result.baseFare = 0.0; result.tip = 0.0;
        }
        try {
            result.distance = extractMaxDistance(text);
        } catch (Throwable ignored) {
            result.distance = 0.0;
        }
        try {
            result.pickupDistance = extractPickupDistance(text);
        } catch (Throwable ignored) {
            result.pickupDistance = Double.NaN;
        }
        try {
            extractPlaces(text, result);
        } catch (Throwable ignored) {
            result.pickupPlace = ""; result.dropPlace = ""; result.pickupArea = ""; result.dropArea = "";
        }
        return result;
    }

    private static void extractFare(String text, ParsedRide out) {
        // 1) Explicit "base + tip" structure wins and is summed.
        Matcher combo = FARE_COMBO.matcher(text);
        while (combo.find()) {
            double a = toDouble(combo.group(1));
            double b = toDouble(combo.group(2));
            if (a > 0) {
                out.baseFare = a;
                out.tip = b > 0 ? b : 0.0;
                out.fare = out.baseFare + out.tip;
                return;
            }
        }

        // 2) Tip stated separately ("Customer added ₹30 extra"): remember it and its span so
        //    the same number is not also treated as the base fare.
        double tip = 0.0;
        int tipStart = -1, tipEnd = -1;
        Matcher t1 = TIP_BEFORE.matcher(text);
        if (t1.find()) {
            tip = toDouble(t1.group(1));
            tipStart = t1.start(); tipEnd = t1.end();
        } else {
            Matcher t2 = TIP_AFTER.matcher(text);
            while (t2.find()) {
                // Only trust the "<number> extra/tip" form when a currency sign is attached.
                String whole = t2.group();
                if (whole.matches("(?is).*(?:₹|Rs|INR|रु|रुपये|रुपया|rupee).*")) {
                    tip = toDouble(t2.group(1));
                    tipStart = t2.start(); tipEnd = t2.end();
                    break;
                }
            }
        }

        // 3) Base fare = first currency amount that is not the tip.
        int bestPos = Integer.MAX_VALUE;
        double base = 0.0;
        Matcher p = FARE_PREFIX.matcher(text);
        while (p.find()) {
            if (tipStart >= 0 && p.start(1) >= tipStart && p.start(1) < tipEnd) continue;
            double v = toDouble(p.group(1));
            if (v > 0 && p.start() < bestPos) { bestPos = p.start(); base = v; }
            break;
        }
        Matcher s = FARE_SUFFIX.matcher(text);
        while (s.find()) {
            if (tipStart >= 0 && s.start(1) >= tipStart && s.start(1) < tipEnd) continue;
            double v = toDouble(s.group(1));
            if (v > 0 && s.start() < bestPos) { bestPos = s.start(); base = v; }
            break;
        }

        if (base > 0) {
            out.baseFare = base;
            out.tip = tip > 0 ? tip : 0.0;
            out.fare = out.baseFare + out.tip;
        }
    }

    private static double extractMaxDistance(String text) {
        double max = 0.0;
        Matcher m = DISTANCE.matcher(text);
        while (m.find()) {
            double v = toDouble(m.group(1));
            if (v > max) max = v;
        }
        return max;
    }

    /** Offer cards list pickup distance first and drop distance second; with one value we cannot tell. */
    private static double extractPickupDistance(String text) {
        Matcher m = DISTANCE.matcher(text);
        double first = Double.NaN;
        int count = 0;
        while (m.find()) {
            if (count == 0) first = toDouble(m.group(1));
            count++;
        }
        return count >= 2 ? first : Double.NaN;
    }

    private static final Pattern PLACE_END = Pattern.compile(
            "(?i)customer added|accept|swipe|decline|reject|cash|\\bextra\\b|\\btips?\\b|₹|\\brs\\b|\\binr\\b");
    private static final Pattern PLACE_FILLER = Pattern.compile("(?i)^(?:away|trip|drop|drop-off|pickup|pick-up|from|to|mins?|minutes?)\\b[\\s:\\-]*");
    private static final Pattern TRAIL_TIME = Pattern.compile("(?i)[\\s(]*\\d+\\s*(?:mins?|minutes?)?[\\s(]*$");

    /**
     * Offer cards list: pickup distance, pickup place, drop distance, drop place. Best effort: the text between
     * the first and second distance is the pickup place, the text after the second distance is the drop place.
     */
    private static void extractPlaces(String text, ParsedRide out) {
        Matcher m = DISTANCE.matcher(text);
        int firstEnd = -1, secondStart = -1, secondEnd = -1, n = 0;
        while (m.find()) {
            n++;
            if (n == 1) firstEnd = m.end();
            else if (n == 2) { secondStart = m.start(); secondEnd = m.end(); break; }
        }
        if (n < 2) return;
        out.pickupPlace = cleanPlace(text.substring(firstEnd, secondStart));
        out.dropPlace = cleanPlace(text.substring(secondEnd));
        out.pickupArea = shortArea(out.pickupPlace);
        out.dropArea = shortArea(out.dropPlace);
    }

    private static String cleanPlace(String raw) {
        String s = raw == null ? "" : raw;
        Matcher e = PLACE_END.matcher(s);
        if (e.find()) s = s.substring(0, e.start());
        s = TRAIL_TIME.matcher(s).replaceAll("");
        s = s.replaceAll("^[\\s)\\-–:·,.]+", "");
        for (int i = 0; i < 3; i++) s = PLACE_FILLER.matcher(s).replaceFirst("");
        s = s.replaceAll("\\s+", " ").trim();
        return s.length() > 160 ? s.substring(0, 160) : s;
    }

    /** "Malviya_Nagar_JAI 2 - 91, Temple Rd, ..." -> "Malviya Nagar"; "MNIT_JAI - Allen ..." -> "MNIT". */
    private static String shortArea(String place) {
        if (place == null || place.isEmpty()) return "";
        String s = place;
        int dash = s.indexOf(" - ");
        if (dash > 0) s = s.substring(0, dash);
        int comma = s.indexOf(',');
        if (comma > 0) s = s.substring(0, comma);
        s = s.replace('_', ' ').trim();
        String[] t = s.split("\\s+");
        int len = t.length;
        if (len > 1 && t[len - 1].matches("\\d+")) len--;                 // trailing number
        if (len > 1 && t[len - 1].matches("[A-Z]{2,4}")) len--;            // trailing city code such as JAI
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < len; i++) { if (i > 0) sb.append(' '); sb.append(t[i]); }
        String r = sb.toString().trim();
        return r.length() > 40 ? r.substring(0, 40) : r;
    }

    /** Converts digits of any Indian script (and Arabic-Indic digits) to ASCII, so "१०", "௧௦" and "10" read the same. */
    private static String normalizeDigits(String s) {
        StringBuilder sb = new StringBuilder(s.length());
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            if (c > 127 && Character.isDigit(c)) sb.append((char) ('0' + Character.digit(c, 10)));
            else sb.append(c);
        }
        return sb.toString();
    }

    private static double toDouble(String s) {
        if (s == null) return 0.0;
        try {
            double v = Double.parseDouble(s.replace(",", "").trim());
            return (Double.isNaN(v) || Double.isInfinite(v) || v < 0) ? 0.0 : v;
        } catch (NumberFormatException e) {
            return 0.0;
        }
    }
}
