package com.ridepromax.data;

import android.content.Context;
import android.content.SharedPreferences;

import com.ridepromax.engine.Decision;
import com.ridepromax.engine.RideRequest;
import com.ridepromax.engine.RideRules;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.security.SecureRandom;
import java.util.LinkedHashSet;

/**
 * Local DEMO storage. Nothing here is a real account, session or token.
 * In production mode (Part 2) accounts, sessions and device binding live on the server.
 */
public final class DemoStore {
    public static final String ENGINE_STOPPED = "STOPPED";
    public static final String ENGINE_RUNNING = "RUNNING";
    public static final String ENGINE_PAUSED = "PAUSED";
    public static final String ENGINE_EMERGENCY = "EMERGENCY STOP";

    public static final String DEMO_MOBILE = "+919876543210";
    public static final String DEMO_NAME = "Demo Rider";
    public static final String DEMO_CODE = "RPDEMO01";
    public static final String DEMO_EMAIL = "demo.rider@example.com";

    private static final String CODE_CHARS = "ABCDEFGHJKLMNPQRSTUVWXYZ23456789";
    private static final int MAX_HISTORY = 200;

    private final SharedPreferences p;
    private final Context ctx;

    public DemoStore(Context c) {
        ctx = c.getApplicationContext();
        p = c.getApplicationContext().getSharedPreferences("ridepro_demo", Context.MODE_PRIVATE);
    }

    // ---------- simple flags ----------
    public boolean onboarded() { return p.getBoolean("onboarded", false); }
    public void setOnboarded(boolean v) { p.edit().putBoolean("onboarded", v).apply(); }
    /** Logged in ONLY with a server-issued session. Old local demo sessions no longer count. */
    public boolean loggedIn() { return p.getBoolean("loggedIn", false) && p.getBoolean("api", false); }
    public String name() { return p.getString("name", ""); }
    public String mobile() { return p.getString("mobile", ""); }
    public String email() { return p.getString("email", ""); }

    /** Lower-cased email if it looks valid, else null. */
    public static String normalizeEmail(String raw) {
        if (raw == null) return null;
        String e = raw.trim().toLowerCase(java.util.Locale.ROOT);
        return e.matches("^[a-z0-9._%+\\-]+@[a-z0-9.\\-]+\\.[a-z]{2,}$") && e.length() <= 190 ? e : null;
    }
    public boolean emailRegistered(String email) {
        JSONObject a = accounts();
        for (java.util.Iterator<String> it = a.keys(); it.hasNext(); ) {
            if (a.optJSONObject(it.next()).optString("email").equalsIgnoreCase(email)) return true;
        }
        return false;
    }
    public String myCode() { return p.getString("myCode", ""); }
    public String theme() { return p.getString("theme", "system"); }
    public void setTheme(String t) { p.edit().putString("theme", t).apply(); }
    public String language() { return p.getString("lang", "en"); }
    public void setLanguage(String l) { p.edit().putString("lang", l).apply(); }
    public String selectedPlan() { return p.getString("plan", ""); }
    public void setSelectedPlan(String s) { p.edit().putString("plan", s).apply(); }
    public String subscription() { return p.getString("sub", "FREE"); }
    public void setSubscription(String s) { p.edit().putString("sub", s).apply(); }
    public String filterPlatform() { return p.getString("fPlatform", "All"); }
    public String filterResult() { return p.getString("fResult", "All"); }
    public void setFilters(String platform, String result) {
        p.edit().putString("fPlatform", platform).putString("fResult", result).apply();
    }

    public void setName(String n) { p.edit().putString("name", n).apply(); }

    // ---------- accounts (demo only) ----------
    /** Returns +91XXXXXXXXXX or null if the input is not a valid Indian mobile number. */
    public static String normalizeMobile(String raw) {
        if (raw == null) return null;
        String d = raw.replaceAll("[^0-9]", "");
        if (d.length() == 12 && d.startsWith("91")) d = d.substring(2);
        else if (d.length() == 11 && d.startsWith("0")) d = d.substring(1);
        if (d.length() != 10) return null;
        if (d.charAt(0) < '6') return null;
        return "+91" + d;
    }

    private JSONObject accounts() {
        try {
            JSONObject o = new JSONObject(p.getString("accounts", "{}"));
            if (!o.has(DEMO_MOBILE)) {
                o.put(DEMO_MOBILE, new JSONObject().put("name", DEMO_NAME).put("code", DEMO_CODE).put("email", DEMO_EMAIL).put("referredBy", ""));
            }
            return o;
        } catch (JSONException e) {
            return new JSONObject();
        }
    }

    public boolean mobileRegistered(String normalized) { return accounts().has(normalized); }

    public boolean codeExists(String code) {
        JSONObject a = accounts();
        for (java.util.Iterator<String> it = a.keys(); it.hasNext(); ) {
            if (a.optJSONObject(it.next()).optString("code").equalsIgnoreCase(code)) return true;
        }
        return false;
    }

    /** Creates a local demo account and logs in. Caller must have validated and de-duplicated. */
    public String register(String name, String normalizedMobile, String email, String referralCode) {
        String code;
        SecureRandom r = new SecureRandom();
        do {
            StringBuilder sb = new StringBuilder("RP");
            for (int i = 0; i < 6; i++) sb.append(CODE_CHARS.charAt(r.nextInt(CODE_CHARS.length())));
            code = sb.toString();
        } while (codeExists(code));
        try {
            JSONObject a = accounts();
            a.put(normalizedMobile, new JSONObject().put("name", name).put("code", code).put("email", email)
                    .put("referredBy", referralCode == null ? "" : referralCode.toUpperCase()));
            p.edit().putString("accounts", a.toString()).apply();
        } catch (JSONException ignored) { }
        setSession(name, normalizedMobile, email, code);
        return code;
    }

    /**
     * Demo login: mobile + email must match an account created on this phone. The session then stays
     * until the user logs out by hand (loggedIn is only cleared by logout/delete).
     * A real build authenticates with a server-issued, device-bound token (see docs/SECURITY.md).
     */
    public boolean login(String normalizedMobile, String email) {
        JSONObject a = accounts().optJSONObject(normalizedMobile);
        if (a == null || !a.optString("email").equalsIgnoreCase(email.trim())) return false;
        setSession(a.optString("name"), normalizedMobile, a.optString("email"), a.optString("code"));
        return true;
    }

    private void setSession(String name, String mobile, String email, String code) {
        p.edit().putBoolean("loggedIn", true).putString("name", name).putString("mobile", mobile).putString("email", email)
                .putString("myCode", code).putBoolean("api", false).apply();
    }

    public String referredBy() {
        JSONObject a = accounts().optJSONObject(mobile());
        return a == null ? "" : a.optString("referredBy");
    }

    public void logout() { p.edit().putBoolean("loggedIn", false).putBoolean("api", false).remove("planActive").remove("planName").remove("planEnds").remove("guidePending").apply(); }

    /** Session created by the real server (token lives in SecureStore). */
    public void setApiSession(String name, String mobile, String email, String code) {
        setSession(name, mobile, email, code);
        p.edit().putBoolean("api", true).apply();
    }
    public boolean apiSession() { return p.getBoolean("api", false) && loggedIn(); }
    public int selectedPlanId() { return p.getInt("planId", 0); }
    public boolean selectedPlanFree() { return p.getBoolean("planFree", false); }
    public void setSelectedPlan(String name, int id, boolean free) {
        p.edit().putString("plan", name).putInt("planId", id).putBoolean("planFree", free).apply();
    }
    public boolean consent(String what) { return p.getBoolean("consent_" + what, false); }
    public void setConsent(String what, boolean v) { p.edit().putBoolean("consent_" + what, v).apply(); if ("monitoring".equals(what)) com.ridepromax.assist.MonitorService.sync(ctx); }
    public boolean floatingOn() { return p.getBoolean("floating", false); }
    public void setFloating(boolean v) { p.edit().putBoolean("floating", v).apply(); }

    /** Demo "delete account": removes this local account and its local data. */
    public void deleteLocalAccount() {
        try {
            JSONObject a = accounts();
            a.remove(mobile());
            p.edit().putString("accounts", a.toString()).apply();
        } catch (Exception ignored) { }
        p.edit().putBoolean("loggedIn", false).remove("history").remove("events").remove("rules")
                .remove("lastRide").remove("lastDecision").apply();
    }

    // ---------- automation state ----------
    public String engineState() { return p.getString("engine", ENGINE_STOPPED); }
    public boolean engineRunning() { return ENGINE_RUNNING.equals(engineState()); }

    public void setEngineState(String s) {
        p.edit().putString("engine", s).apply();
        addEvent("Automation → " + s);
        com.ridepromax.assist.MonitorService.sync(ctx);
    }

    // ---------- rules ----------
    public RideRules rules() {
        RideRules r = RideRules.fresh();
        String s = p.getString("rules", null);
        if (s == null) return r;
        try {
            JSONObject o = new JSONObject(s);
            r.minFareOn = o.optBoolean("minFareOn", r.minFareOn);
            r.minFare = o.optDouble("minFare", r.minFare);
            r.maxFareOn = o.optBoolean("maxFareOn", r.maxFareOn);
            r.maxFare = o.optDouble("maxFare", r.maxFare);
            r.minTripKmOn = o.optBoolean("minTripKmOn", r.minTripKmOn);
            r.minTripKm = o.optDouble("minTripKm", r.minTripKm);
            r.maxTripKmOn = o.optBoolean("maxTripKmOn", r.maxTripKmOn);
            r.maxTripKm = o.optDouble("maxTripKm", r.maxTripKm);
            r.maxPickupKmOn = o.optBoolean("maxPickupKmOn", r.maxPickupKmOn);
            r.maxPickupKm = o.optDouble("maxPickupKm", r.maxPickupKm);
            r.maxPickupMinOn = o.optBoolean("maxPickupMinOn", r.maxPickupMinOn);
            r.maxPickupMin = o.optDouble("maxPickupMin", r.maxPickupMin);
            r.minFarePerKmOn = o.optBoolean("minFarePerKmOn", r.minFarePerKmOn);
            r.minFarePerKm = o.optDouble("minFarePerKm", r.minFarePerKm);
            r.categoriesOn = o.optBoolean("categoriesOn", r.categoriesOn);
            r.hoursOn = o.optBoolean("hoursOn", r.hoursOn);
            r.vehicleOn = o.optBoolean("vehicleOn", r.vehicleOn);
            r.serviceOn = o.optBoolean("serviceOn", r.serviceOn);
            r.minPickupKmOn = o.optBoolean("minPickupKmOn", r.minPickupKmOn);
            r.minPickupKm = o.optDouble("minPickupKm", r.minPickupKm);
            r.avoidOn = o.optBoolean("avoidOn", r.avoidOn);
            JSONArray vh = o.optJSONArray("vehicles");
            if (vh != null) { r.vehicles = new LinkedHashSet<>(); for (int i = 0; i < vh.length(); i++) r.vehicles.add(vh.optString(i)); }
            JSONArray sv = o.optJSONArray("services");
            if (sv != null) { r.services = new LinkedHashSet<>(); for (int i = 0; i < sv.length(); i++) r.services.add(sv.optString(i)); }
            JSONArray av = o.optJSONArray("avoidWords");
            if (av != null) { r.avoidWords = new LinkedHashSet<>(); for (int i = 0; i < av.length(); i++) r.avoidWords.add(av.optString(i)); }
            r.destinationOn = o.optBoolean("destinationOn", r.destinationOn);
            JSONArray dw = o.optJSONArray("destinationWords");
            if (dw != null) { r.destinationWords = new LinkedHashSet<>(); for (int i = 0; i < dw.length(); i++) r.destinationWords.add(dw.optString(i)); }
            r.startHour = o.optInt("startHour", r.startHour);
            r.endHour = o.optInt("endHour", r.endHour);
            r.ratingOn = o.optBoolean("ratingOn", r.ratingOn);
            r.minRating = o.optDouble("minRating", r.minRating);
            r.rapidoEnabled = o.optBoolean("rapidoEnabled", true);
            r.uberEnabled = o.optBoolean("uberEnabled", true);
            r.olaEnabled = o.optBoolean("olaEnabled", false);
            r.porterEnabled = o.optBoolean("porterEnabled", false);
            JSONArray cats = o.optJSONArray("categories");
            if (cats != null) {
                r.categories = new LinkedHashSet<>();
                for (int i = 0; i < cats.length(); i++) r.categories.add(cats.getString(i));
            }
        } catch (JSONException ignored) { }
        return r;
    }

    public void saveRules(RideRules r) {
        try {
            JSONObject o = new JSONObject()
                    .put("minFareOn", r.minFareOn).put("minFare", r.minFare)
                    .put("maxFareOn", r.maxFareOn).put("maxFare", r.maxFare)
                    .put("minTripKmOn", r.minTripKmOn).put("minTripKm", r.minTripKm)
                    .put("maxTripKmOn", r.maxTripKmOn).put("maxTripKm", r.maxTripKm)
                    .put("maxPickupKmOn", r.maxPickupKmOn).put("maxPickupKm", r.maxPickupKm)
                    .put("maxPickupMinOn", r.maxPickupMinOn).put("maxPickupMin", r.maxPickupMin)
                    .put("minFarePerKmOn", r.minFarePerKmOn).put("minFarePerKm", r.minFarePerKm)
                    .put("categoriesOn", r.categoriesOn).put("categories", new JSONArray(r.categories))
                    .put("vehicleOn", r.vehicleOn).put("vehicles", new JSONArray(r.vehicles))
                    .put("serviceOn", r.serviceOn).put("services", new JSONArray(r.services))
                    .put("minPickupKmOn", r.minPickupKmOn).put("minPickupKm", r.minPickupKm)
                    .put("avoidOn", r.avoidOn).put("avoidWords", new JSONArray(r.avoidWords))
                    .put("destinationOn", r.destinationOn).put("destinationWords", new JSONArray(r.destinationWords))
                    .put("hoursOn", r.hoursOn).put("startHour", r.startHour).put("endHour", r.endHour)
                    .put("ratingOn", r.ratingOn).put("minRating", r.minRating)
                    .put("rapidoEnabled", r.rapidoEnabled).put("uberEnabled", r.uberEnabled).put("olaEnabled", r.olaEnabled).put("porterEnabled", r.porterEnabled);
            p.edit().putString("rules", o.toString()).apply();
            addEvent("Rules saved");
        } catch (JSONException ignored) { }
    }

    // ---------- simulated ride + history ----------
    public void setLastRide(RideRequest r) {
        try {
            JSONObject o = new JSONObject().put("id", r.id).put("platform", r.platform).put("category", r.category)
                    .put("fare", r.fare).put("pickupKm", r.pickupKm).put("pickupMin", r.pickupMin)
                    .put("tripKm", r.tripKm).put("rating", r.riderRating).put("hour", r.hourOfDay);
            p.edit().putString("lastRide", o.toString()).remove("lastDecision").apply();
        } catch (JSONException ignored) { }
    }

    /** Last ride that actually MATCHED the rules from a real source (or null). */
    public String lastMatchText() { return p.getString("lastMatchText", null); }
    public void setLastMatch(RideRequest r) {
        p.edit().putString("lastMatchText", r.platform + " " + r.category + " ₹" + (Double.isNaN(r.fare) ? "?" : String.valueOf(Math.round(r.fare)))).apply();
    }

    public RideRequest lastRide() {
        String s = p.getString("lastRide", null);
        if (s == null) return null;
        try {
            JSONObject o = new JSONObject(s);
            return new RideRequest(o.getString("id"), o.getString("platform"), o.getString("category"),
                    o.getDouble("fare"), o.getDouble("pickupKm"), o.getDouble("pickupMin"),
                    o.getDouble("tripKm"), o.getDouble("rating"), o.getInt("hour"), true);
        } catch (JSONException e) {
            return null;
        }
    }

    /** Evaluates the last simulated ride once and records it. Returns the stored decision. */
    public Decision evaluateAndRecord(RideRequest r, Decision d) { return evaluateAndRecord(r, d, true, null); }

    /** simulated=false for rides that came from a real source (notification / screen). Extra holds latency stamps. */
    public Decision evaluateAndRecord(RideRequest r, Decision d, boolean simulated, JSONObject extra) {
        try {
            JSONObject o = new JSONObject().put("id", r.id).put("platform", r.platform).put("category", r.category)
                    .put("fare", r.fare).put("pickupKm", r.pickupKm).put("tripKm", r.tripKm)
                    .put("outcome", d.outcome.name()).put("reason", d.reasonText())
                    .put("ts", System.currentTimeMillis()).put("nanos", d.evalNanos).put("simulated", simulated);
            if (extra != null) for (java.util.Iterator<String> it = extra.keys(); it.hasNext(); ) { String k = it.next(); o.put(k, extra.opt(k)); }
            JSONArray old = history();
            JSONArray n = new JSONArray();
            n.put(o);
            for (int i = 0; i < old.length() && n.length() < MAX_HISTORY; i++) n.put(old.get(i));
            p.edit().putString("history", n.toString()).putString("lastDecision", o.toString()).apply();
            addEvent((simulated ? "Test ride " : "Ride ") + r.id + " → " + d.outcome.name());
        } catch (JSONException ignored) { }
        return d;
    }

    public JSONObject lastDecision() {
        try { return new JSONObject(p.getString("lastDecision", "")); } catch (JSONException e) { return null; }
    }

    public JSONArray history() {
        try { return new JSONArray(p.getString("history", "[]")); } catch (JSONException e) { return new JSONArray(); }
    }

    public void clearHistory() { p.edit().remove("history").remove("lastDecision").apply(); }

    // ---------- automation event log ----------
    public void addEvent(String text) {
        try {
            JSONArray old = new JSONArray(p.getString("events", "[]"));
            JSONArray n = new JSONArray();
            n.put(new JSONObject().put("ts", System.currentTimeMillis()).put("text", text));
            for (int i = 0; i < old.length() && n.length() < 100; i++) n.put(old.get(i));
            p.edit().putString("events", n.toString()).apply();
        } catch (JSONException ignored) { }
    }

    public JSONArray events() {
        try { return new JSONArray(p.getString("events", "[]")); } catch (JSONException e) { return new JSONArray(); }
    }

    // ---- new-account guide, plan cache, floating icon lock, server config cache ----
    public boolean guidePending() { return p.getBoolean("guidePending", false); }
    public void setGuidePending(boolean v) { p.edit().putBoolean("guidePending", v).apply(); }
    public boolean planActive() { return p.getBoolean("planActive", false); }
    public String planName() { return p.getString("planName", ""); }
    public String planEnds() { return p.getString("planEnds", ""); }
    public void setPlan(boolean active, String name, String ends) {
        p.edit().putBoolean("planActive", active).putString("planName", name == null ? "" : name).putString("planEnds", ends == null ? "" : ends).apply();
    }
    public boolean bubbleFixed() { return p.getBoolean("bubbleFixed", false); }
    public void setBubbleFixed(boolean v) { p.edit().putBoolean("bubbleFixed", v).apply(); }
    public void setConfigJson(String j) { p.edit().putString("configJson", j).apply(); }
    public JSONObject config() {
        try { return new JSONObject(p.getString("configJson", "{}")); } catch (Exception e) { return new JSONObject(); }
    }
    /** Server says the engine needs a plan (default yes). */
    public boolean engineRequiresPlan() {
        JSONObject r = config().optJSONObject("ride");
        return r == null || r.optBoolean("engine_requires_plan", true);
    }
    /** True when the rider may switch the engine on. */
    public boolean canRunEngine() { return !engineRequiresPlan() || planActive(); }
    public void clearAccountCaches() { p.edit().remove("planActive").remove("planName").remove("planEnds").remove("guidePending").apply(); }
}
