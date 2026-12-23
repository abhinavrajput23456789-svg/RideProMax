package com.ridepromax.data;

import android.content.Context;
import android.os.Build;

import com.google.firebase.auth.FirebaseAuth;
import com.google.firebase.auth.FirebaseUser;
import com.google.firebase.firestore.DocumentSnapshot;
import com.google.firebase.firestore.FieldValue;
import com.google.firebase.firestore.FirebaseFirestore;
import com.google.firebase.firestore.QuerySnapshot;
import com.google.firebase.firestore.WriteBatch;

import org.json.JSONArray;
import org.json.JSONObject;

import java.security.MessageDigest;
import java.security.SecureRandom;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Date;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * All RidePro data lives in Firebase (Auth + Firestore). Every call is asynchronous and reports back on the main
 * thread. Security is enforced by firebase/firestore.rules, not by this client.
 */
public final class Fb {
    private Fb() {}

    public interface Cb<T> { void done(T value, String error); }

    private static FirebaseAuth auth() { return FirebaseAuth.getInstance(); }
    private static FirebaseFirestore db() { return FirebaseFirestore.getInstance(); }

    public static String uid() {
        FirebaseUser u = auth().getCurrentUser();
        return u == null ? null : u.getUid();
    }

    public static boolean signedIn() { return auth().getCurrentUser() != null; }

    /** The riders log in with mobile + email only (no OTP), so the Firebase password is derived from the mobile number. */
    private static String pw(String mobile) {
        try {
            MessageDigest md = MessageDigest.getInstance("SHA-256");
            byte[] h = md.digest(("ridepro:v1:" + mobile).getBytes("UTF-8"));
            StringBuilder sb = new StringBuilder();
            for (byte b : h) sb.append(String.format("%02x", b));
            return sb.toString();
        } catch (Exception e) { return "ridepro" + mobile; }
    }

    /**
     * One id per PHONE. It is made from the phone's Android ID, which stays the same when the app is deleted and installed again
     * (it changes only on a factory reset or when the APK is signed with a different key), so a deleted app cannot register a second account.
     * If Android gives no ID, a random id kept in the app is used as before.
     */
    private static String installId(Context c) {
        try {
            String aid = android.provider.Settings.Secure.getString(c.getContentResolver(), android.provider.Settings.Secure.ANDROID_ID);
            if (aid != null && aid.length() >= 8 && !"9774d56d682e549c".equals(aid)) return "d" + sha256("ridepro:device:v2:" + aid).substring(0, 40);
        } catch (Exception ignored) { }
        android.content.SharedPreferences sp = c.getSharedPreferences("ridepro_install", Context.MODE_PRIVATE);
        String id = sp.getString("id", null);
        if (id == null) { id = java.util.UUID.randomUUID().toString(); sp.edit().putString("id", id).apply(); }
        return id;
    }

    private static String sha256(String s) {
        try {
            byte[] h = MessageDigest.getInstance("SHA-256").digest(s.getBytes("UTF-8"));
            StringBuilder sb = new StringBuilder();
            for (byte b : h) sb.append(String.format("%02x", b));
            return sb.toString();
        } catch (Exception e) { return java.util.UUID.nameUUIDFromBytes(s.getBytes()).toString().replace("-", "") + "0000000000000000000000000000000000000000"; }
    }

    private static String mobileHint(String m) {
        String d = m.replace("+91", "");
        return "XXXXXX" + d.substring(Math.max(0, d.length() - 4));
    }

    private static String emailHint(String e) { return e.substring(0, Math.min(4, e.length())) + "****@****"; }

    private static String msg(Exception e) {
        String m = e == null ? "" : String.valueOf(e.getMessage());
        if (m.contains("network") || m.contains("Unable to resolve") || m.contains("UNAVAILABLE")) return "No internet connection. Please try again.";
        return "Something went wrong. Please try again.";
    }

    // ------------------------------------------------------------------ account
    /** Asks whether THIS phone already has an account. Callback value: {registered, mobile_hint, email_hint}. */
    public static void deviceCheck(Context c, Cb<JSONObject> cb) {
        db().collection("devices").document(installId(c)).get().addOnCompleteListener(t -> {
            try {
                JSONObject o = new JSONObject();
                if (t.isSuccessful() && t.getResult() != null && t.getResult().exists()) {
                    DocumentSnapshot d = t.getResult();
                    o.put("registered", true).put("mobile_hint", d.getString("mobile_hint")).put("email_hint", d.getString("email_hint"));
                } else o.put("registered", false);
                cb.done(t.isSuccessful() ? o : null, t.isSuccessful() ? null : msg(t.getException()));
            } catch (Exception e) { cb.done(null, "error"); }
        });
    }

    private static String newCode() {
        String a = "ABCDEFGHJKLMNPQRSTUVWXYZ23456789";
        SecureRandom r = new SecureRandom();
        StringBuilder sb = new StringBuilder("RP");
        for (int i = 0; i < 6; i++) sb.append(a.charAt(r.nextInt(a.length())));
        return sb.toString();
    }

    public static void register(Context c, String name, String mobile, String email, String refCode, Cb<JSONObject> cb) {
        final String em = email.toLowerCase(Locale.ROOT);
        final String ref = refCode == null ? "" : refCode.trim().toUpperCase(Locale.ROOT);
        final String install = installId(c);
        db().collection("devices").document(install).get().addOnCompleteListener(dt -> {
            if (dt.isSuccessful() && dt.getResult() != null && dt.getResult().exists()) {
                cb.done(null, "This phone already has an account. Please log in."); return;
            }
            auth().createUserWithEmailAndPassword(em, pw(mobile)).addOnCompleteListener(at -> {
                if (!at.isSuccessful()) {
                    Exception e = at.getException();
                    boolean taken = e instanceof com.google.firebase.auth.FirebaseAuthUserCollisionException;
                    cb.done(null, taken ? "This email is already registered. Please log in." : msg(e));
                    return;
                }
                final FirebaseUser fu = at.getResult().getUser();
                final String uid = fu.getUid();
                final Cb<JSONObject> fail = (v, err) -> { fu.delete(); auth().signOut(); cb.done(null, err); };
                db().collection("mobiles").document(mobile).get().addOnCompleteListener(mt -> {
                    if (mt.isSuccessful() && mt.getResult() != null && mt.getResult().exists()) { fail.done(null, "This mobile number is already registered. Please log in."); return; }
                    if (ref.isEmpty()) { finishRegister(c, fu, name, mobile, em, "", "", cb, fail, 0); return; }
                    db().collection("codes").document(ref).get().addOnCompleteListener(rt -> {
                        if (!rt.isSuccessful()) { fail.done(null, msg(rt.getException())); return; }
                        if (rt.getResult() == null || !rt.getResult().exists()) { fail.done(null, "Referral code not found."); return; }
                        finishRegister(c, fu, name, mobile, em, ref, rt.getResult().getString("uid"), cb, fail, 0);
                    });
                });
            });
        });
    }

    private static void finishRegister(Context c, FirebaseUser fu, String name, String mobile, String em, String ref, String referrerUid,
                                       Cb<JSONObject> cb, Cb<JSONObject> fail, int attempt) {
        final String uid = fu.getUid();
        final String code = newCode();
        WriteBatch b = db().batch();
        Map<String, Object> u = new HashMap<>();
        u.put("full_name", name); u.put("mobile", mobile); u.put("email", em); u.put("referral_code", code);
        u.put("install_id", installId(c)); u.put("created_at", FieldValue.serverTimestamp()); u.put("last_seen_at", FieldValue.serverTimestamp());
        if (!ref.isEmpty()) u.put("referred_by", ref);
        b.set(db().collection("users").document(uid), u);
        Map<String, Object> m = new HashMap<>(); m.put("uid", uid); m.put("email", em);
        b.set(db().collection("mobiles").document(mobile), m);
        Map<String, Object> cd = new HashMap<>(); cd.put("uid", uid);
        b.set(db().collection("codes").document(code), cd);
        Map<String, Object> dv = new HashMap<>(); dv.put("uid", uid); dv.put("mobile_hint", mobileHint(mobile)); dv.put("email_hint", emailHint(em));
        b.set(db().collection("devices").document(installId(c)), dv);
        if (!ref.isEmpty()) {
            Map<String, Object> r = new HashMap<>();
            r.put("referrer_uid", referrerUid); r.put("referrer_code", ref); r.put("referred_name", name);
            r.put("status", "joined"); r.put("matched_count", 0); r.put("created_at", FieldValue.serverTimestamp());
            b.set(db().collection("referrals").document(uid), r);
        }
        b.commit().addOnCompleteListener(t -> {
            if (!t.isSuccessful()) {
                // a rare duplicate referral code: try again with another code
                if (attempt < 2 && String.valueOf(t.getException()).contains("PERMISSION_DENIED")) { finishRegister(c, fu, name, mobile, em, ref, referrerUid, cb, fail, attempt + 1); return; }
                fail.done(null, "Could not create your account. Please try again.");
                return;
            }
            try { cb.done(new JSONObject().put("name", name).put("mobile", mobile).put("email", em).put("code", code), null); }
            catch (Exception e) { cb.done(null, "error"); }
        });
    }

    public static void login(Context c, String mobile, String email, Cb<JSONObject> cb) {
        final String em = email.toLowerCase(Locale.ROOT);
        auth().signInWithEmailAndPassword(em, pw(mobile)).addOnCompleteListener(at -> {
            if (!at.isSuccessful()) {
                Exception e = at.getException();
                boolean bad = e instanceof com.google.firebase.auth.FirebaseAuthInvalidCredentialsException
                        || e instanceof com.google.firebase.auth.FirebaseAuthInvalidUserException;
                cb.done(null, bad ? "Login failed. Check your mobile number and email, or create an account." : msg(e));
                return;
            }
            final String uid = at.getResult().getUser().getUid();
            db().collection("users").document(uid).get().addOnCompleteListener(ut -> {
                if (!ut.isSuccessful() || ut.getResult() == null || !ut.getResult().exists()) {
                    auth().signOut();
                    cb.done(null, ut.isSuccessful() ? "Account not found. Please create an account." : msg(ut.getException()));
                    return;
                }
                DocumentSnapshot d = ut.getResult();
                if (d.getBoolean("blocked") != null && d.getBoolean("blocked")) { auth().signOut(); cb.done(null, "Your account is suspended. Contact support."); return; }
                Map<String, Object> up = new HashMap<>();
                up.put("install_id", installId(c)); up.put("last_seen_at", FieldValue.serverTimestamp());
                db().collection("users").document(uid).update(up);
                Map<String, Object> dv = new HashMap<>(); dv.put("uid", uid); dv.put("mobile_hint", mobileHint(mobile)); dv.put("email_hint", emailHint(em));
                db().collection("devices").document(installId(c)).set(dv);
                try {
                    cb.done(new JSONObject().put("name", d.getString("full_name")).put("mobile", mobile).put("email", em)
                            .put("code", d.getString("referral_code")), null);
                } catch (Exception e) { cb.done(null, "error"); }
            });
        });
    }

    public static void logout() { auth().signOut(); }

    // ------------------------------------------------------------------ config + plan
    /** Loads the admin-controlled settings and stores them in the nested JSON shape the app already uses. */
    public static void fetchConfig(Context c, Runnable done) {
        db().collection("config").document("app").get().addOnCompleteListener(t -> {
            try {
                if (t.isSuccessful() && t.getResult() != null && t.getResult().exists()) {
                    Map<String, Object> d = t.getResult().getData();
                    JSONObject o = new JSONObject();
                    o.put("app_name", str(d, "app_name", "RidePro"));
                    o.put("referral", new JSONObject().put("reward_amount", num(d, "referral_reward_amount", 0))
                            .put("rides_required", (int) num(d, "referral_rides_required", 10)).put("link_base", str(d, "referral_link_base", "")));
                    o.put("ride", new JSONObject().put("engine_requires_plan", bool(d, "engine_requires_plan", true))
                            .put("stale_seconds", (int) num(d, "ride_stale_seconds", 20)));
                    o.put("legal", new JSONObject().put("terms", str(d, "legal_terms", "")).put("privacy", str(d, "legal_privacy", ""))
                            .put("refund", str(d, "legal_refund", "")));
                    o.put("payment_info", str(d, "payment_info", ""));
                    new DemoStore(c).setConfigJson(o.toString());
                }
            } catch (Exception ignored) { }
            if (done != null) done.run();
        });
    }

    private static String str(Map<String, Object> d, String k, String def) { Object v = d.get(k); return v == null ? def : String.valueOf(v); }
    private static double num(Map<String, Object> d, String k, double def) { Object v = d.get(k); return v instanceof Number ? ((Number) v).doubleValue() : def; }
    private static boolean bool(Map<String, Object> d, String k, boolean def) { Object v = d.get(k); return v instanceof Boolean ? (Boolean) v : def; }

    /** Reads the rider's plan (set by the admin) and caches it. Callback gets false when the account is blocked. */
    public static void refreshPlan(Context c, Cb<Boolean> cb) {
        String uid = uid();
        if (uid == null) { cb.done(null, "not signed in"); return; }
        db().collection("users").document(uid).get().addOnCompleteListener(t -> {
            if (!t.isSuccessful() || t.getResult() == null || !t.getResult().exists()) { cb.done(null, "error"); return; }
            DocumentSnapshot d = t.getResult();
            DemoStore s = new DemoStore(c);
            Map<String, Object> plan = (Map<String, Object>) d.get("plan");
            boolean active = false; String name = "", ends = "";
            if (plan != null && Boolean.TRUE.equals(plan.get("active"))) {
                Object e = plan.get("ends_at");
                long endMs = e instanceof Number ? ((Number) e).longValue() : 0;
                if (endMs > System.currentTimeMillis()) {
                    active = true; name = String.valueOf(plan.get("name"));
                    ends = new SimpleDateFormat("yyyy-MM-dd", Locale.US).format(new Date(endMs));
                }
            }
            s.setPlan(active, name, ends);
            String nm = d.getString("full_name");
            if (nm != null && !nm.equals(s.name())) s.setName(nm);
            cb.done(!(d.getBoolean("blocked") != null && d.getBoolean("blocked")), null);
        });
    }

    public static void touch() {
        String uid = uid();
        if (uid == null) return;
        Map<String, Object> up = new HashMap<>(); up.put("last_seen_at", FieldValue.serverTimestamp());
        db().collection("users").document(uid).update(up);
    }

    public static void updateName(String name) {
        String uid = uid();
        if (uid == null) return;
        Map<String, Object> up = new HashMap<>(); up.put("full_name", name);
        db().collection("users").document(uid).update(up);
    }

    // ------------------------------------------------------------------ plans
    public static void plans(Cb<JSONArray> cb) {
        db().collection("plans").whereEqualTo("active", true).get().addOnCompleteListener(t -> {
            if (!t.isSuccessful()) { cb.done(null, msg(t.getException())); return; }
            List<JSONObject> list = new ArrayList<>();
            for (DocumentSnapshot d : t.getResult().getDocuments()) {
                try {
                    JSONObject o = new JSONObject().put("id", d.getId()).put("name", d.getString("name"))
                            .put("price", d.getDouble("price") == null ? 0 : d.getDouble("price"))
                            .put("duration_days", d.getLong("duration_days") == null ? 30 : d.getLong("duration_days"))
                            .put("discount_percent", d.getDouble("discount_percent") == null ? 0 : d.getDouble("discount_percent"))
                            .put("promo_text", d.getString("promo_text") == null ? "" : d.getString("promo_text"))
                            .put("sort", d.getLong("sort") == null ? 0 : d.getLong("sort"));
                    JSONArray f = new JSONArray();
                    List<String> fs = (List<String>) d.get("features");
                    if (fs != null) for (String x : fs) f.put(x);
                    o.put("features", f);
                    list.add(o);
                } catch (Exception ignored) { }
            }
            Collections.sort(list, (a, b) -> Long.compare(a.optLong("sort"), b.optLong("sort")));
            cb.done(new JSONArray(list), null);
        });
    }

    /** The rider asks for a plan; the admin approves it after receiving the payment. */
    public static void requestPlan(String planId, String planName, double price, String note, Cb<Boolean> cb) {
        String uid = uid();
        if (uid == null) { cb.done(null, "Please log in."); return; }
        Map<String, Object> r = new HashMap<>();
        r.put("uid", uid); r.put("plan_id", planId); r.put("plan_name", planName); r.put("price", price);
        r.put("note", note); r.put("status", "pending"); r.put("created_at", FieldValue.serverTimestamp());
        db().collection("plan_requests").add(r).addOnCompleteListener(t -> cb.done(t.isSuccessful(), t.isSuccessful() ? null : msg(t.getException())));
    }

    public static void myPlanRequests(Cb<JSONArray> cb) {
        String uid = uid();
        if (uid == null) { cb.done(null, "Please log in."); return; }
        db().collection("plan_requests").whereEqualTo("uid", uid).get().addOnCompleteListener(t -> {
            if (!t.isSuccessful()) { cb.done(null, msg(t.getException())); return; }
            cb.done(docs(t.getResult()), null);
        });
    }

    /** Online payments of this rider (written by the payment server). */
    public static void myPayments(Cb<JSONArray> cb) {
        String uid = uid();
        if (uid == null) { cb.done(null, "Please log in."); return; }
        db().collection("payments").whereEqualTo("uid", uid).get().addOnCompleteListener(t -> {
            if (!t.isSuccessful()) { cb.done(null, msg(t.getException())); return; }
            cb.done(docs(t.getResult()), null);
        });
    }

    // ------------------------------------------------------------------ referrals
    public static void myReferrals(Cb<JSONArray> cb) {
        String uid = uid();
        if (uid == null) { cb.done(null, "Please log in."); return; }
        db().collection("referrals").whereEqualTo("referrer_uid", uid).get().addOnCompleteListener(t -> {
            if (!t.isSuccessful()) { cb.done(null, msg(t.getException())); return; }
            cb.done(docs(t.getResult()), null);
        });
    }

    /** Called for every REAL matched ride; counts toward the referrer's reward. */
    public static void onMatched() {
        final String uid = uid();
        if (uid == null) return;
        final com.google.firebase.firestore.DocumentReference ref = db().collection("referrals").document(uid);
        ref.get().addOnCompleteListener(t -> {
            if (!t.isSuccessful() || t.getResult() == null || !t.getResult().exists()) return;
            DocumentSnapshot d = t.getResult();
            if (!"joined".equals(d.getString("status"))) return;
            Map<String, Object> up = new HashMap<>(); up.put("matched_count", FieldValue.increment(1));
            ref.update(up).addOnCompleteListener(u -> {
                if (!u.isSuccessful()) return;
                Long cnt = d.getLong("matched_count");
                long now = (cnt == null ? 0 : cnt) + 1;
                db().collection("config").document("app").get().addOnCompleteListener(ct -> {
                    if (!ct.isSuccessful() || ct.getResult() == null || !ct.getResult().exists()) return;
                    Double need = ct.getResult().getDouble("referral_rides_required");
                    Double reward = ct.getResult().getDouble("referral_reward_amount");
                    if (need == null || reward == null || now < need) return;
                    Map<String, Object> q = new HashMap<>();
                    q.put("status", "qualified"); q.put("reward_amount", reward); q.put("qualified_at", FieldValue.serverTimestamp());
                    ref.update(q);
                });
            });
        });
    }

    // ------------------------------------------------------------------ notifications, tickets, deletion
    public static void notifications(Cb<JSONArray> cb) {
        String uid = uid();
        if (uid == null) { cb.done(null, "Please log in."); return; }
        db().collection("notifications").whereIn("target", java.util.Arrays.asList("all", uid)).get().addOnCompleteListener(t -> {
            if (!t.isSuccessful()) { cb.done(null, msg(t.getException())); return; }
            cb.done(sorted(docs(t.getResult()), "created_ms"), null);
        });
    }

    public static void createTicket(String subject, String message, Cb<Boolean> cb) {
        String uid = uid();
        if (uid == null) { cb.done(null, "Please log in."); return; }
        Map<String, Object> r = new HashMap<>();
        r.put("uid", uid); r.put("subject", subject); r.put("message", message); r.put("status", "open");
        r.put("created_at", FieldValue.serverTimestamp()); r.put("created_ms", System.currentTimeMillis());
        db().collection("tickets").add(r).addOnCompleteListener(t -> cb.done(t.isSuccessful(), t.isSuccessful() ? null : msg(t.getException())));
    }

    public static void myTickets(Cb<JSONArray> cb) {
        String uid = uid();
        if (uid == null) { cb.done(null, "Please log in."); return; }
        db().collection("tickets").whereEqualTo("uid", uid).get().addOnCompleteListener(t -> {
            if (!t.isSuccessful()) { cb.done(null, msg(t.getException())); return; }
            cb.done(sorted(docs(t.getResult()), "created_ms"), null);
        });
    }

    public static void requestDeletion(Cb<Boolean> cb) {
        String uid = uid();
        if (uid == null) { cb.done(null, "Please log in."); return; }
        Map<String, Object> r = new HashMap<>(); r.put("uid", uid); r.put("created_at", FieldValue.serverTimestamp());
        db().collection("deletion_requests").document(uid).set(r).addOnCompleteListener(t -> cb.done(t.isSuccessful(), t.isSuccessful() ? null : msg(t.getException())));
    }

    // ------------------------------------------------------------------ helpers
    private static JSONArray docs(QuerySnapshot q) {
        JSONArray a = new JSONArray();
        for (DocumentSnapshot d : q.getDocuments()) {
            try {
                JSONObject o = new JSONObject();
                Map<String, Object> m = d.getData();
                if (m != null) for (Map.Entry<String, Object> e : m.entrySet()) {
                    Object v = e.getValue();
                    if (v instanceof com.google.firebase.Timestamp) o.put(e.getKey(), ((com.google.firebase.Timestamp) v).toDate().getTime());
                    else if (v instanceof Number || v instanceof Boolean || v instanceof String) o.put(e.getKey(), v);
                }
                o.put("id", d.getId());
                a.put(o);
            } catch (Exception ignored) { }
        }
        return a;
    }

    private static JSONArray sorted(JSONArray a, String key) {
        List<JSONObject> l = new ArrayList<>();
        for (int i = 0; i < a.length(); i++) l.add(a.optJSONObject(i));
        Collections.sort(l, (x, y) -> Long.compare(y.optLong(key), x.optLong(key)));
        return new JSONArray(l);
    }
}
