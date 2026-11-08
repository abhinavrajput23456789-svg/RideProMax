package com.ridepromax.engine;

import java.util.HashMap;
import java.util.Map;

/**
 * Per-offer safety: an offer id is processed at most once (no duplicate alerts / attempts) and an offer
 * older than its time-to-live is treated as expired. Thread-safe. Bounded memory.
 */
public final class OfferGuard {
    public enum Verdict { OK, DUPLICATE, EXPIRED }

    private static final int MAX_TRACKED = 500;
    private final long ttlMillis;
    private final Map<String, Long> seen = new HashMap<>();

    public OfferGuard(long ttlMillis) { this.ttlMillis = ttlMillis; }

    public synchronized Verdict admit(String offerId, long offeredAtMillis, long nowMillis) {
        if (offerId == null || offerId.isEmpty()) return Verdict.EXPIRED; // cannot track => never act
        Long prev = seen.get(offerId);
        if (prev != null && nowMillis - prev <= ttlMillis) return Verdict.DUPLICATE;
        if (nowMillis - offeredAtMillis > ttlMillis) return Verdict.EXPIRED;
        if (seen.size() >= MAX_TRACKED) {
            long cutoff = nowMillis - ttlMillis;
            seen.values().removeIf(t -> t < cutoff);
            if (seen.size() >= MAX_TRACKED) seen.clear();
        }
        seen.put(offerId, nowMillis);
        return Verdict.OK;
    }
}
