package com.ridepromax.engine;

import java.util.Arrays;

/** Median / p95 / p99 of measured durations (nanoseconds). Nearest-rank percentile. Never invents data. */
public final class LatencyStats {
    public final int count;
    public final long medianNanos, p95Nanos, p99Nanos, maxNanos;

    private LatencyStats(int n, long med, long p95, long p99, long max) {
        count = n; medianNanos = med; p95Nanos = p95; p99Nanos = p99; maxNanos = max;
    }

    /** Returns null when there are no samples. */
    public static LatencyStats of(long[] samples) {
        if (samples == null || samples.length == 0) return null;
        long[] s = samples.clone();
        Arrays.sort(s);
        return new LatencyStats(s.length, rank(s, 50), rank(s, 95), rank(s, 99), s[s.length - 1]);
    }

    private static long rank(long[] sorted, int pct) {
        int idx = (int) Math.ceil(pct / 100.0 * sorted.length) - 1;
        return sorted[Math.max(0, Math.min(sorted.length - 1, idx))];
    }
}
