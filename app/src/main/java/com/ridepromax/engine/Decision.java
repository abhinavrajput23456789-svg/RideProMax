package com.ridepromax.engine;

import java.util.ArrayList;
import java.util.List;

/** Result of evaluating one ride. MATCHED never touches a real platform. */
public final class Decision {
    public enum Outcome { MATCHED, REJECTED, SKIPPED }

    public final Outcome outcome;
    public final List<String> reasons;
    public final long evalNanos;

    public Decision(Outcome outcome, List<String> reasons, long evalNanos) {
        this.outcome = outcome;
        this.reasons = new ArrayList<>(reasons);
        this.evalNanos = evalNanos;
    }

    public String reasonText() {
        return reasons.isEmpty() ? "All active rules passed." : String.join("; ", reasons);
    }
}
