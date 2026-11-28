package com.fraudengine.domain.pipeline;

import com.fraudengine.domain.model.Decision;

/** Applies inclusive review and block thresholds to the final risk score. */
public class DecisionEngine {

    private final int reviewThreshold;
    private final int blockThreshold;

    public DecisionEngine(int reviewThreshold, int blockThreshold) {
        if (reviewThreshold < 1 || reviewThreshold >= blockThreshold || blockThreshold > 100) {
            throw new IllegalArgumentException("Thresholds must satisfy 1 <= review < block <= 100");
        }
        this.reviewThreshold = reviewThreshold;
        this.blockThreshold = blockThreshold;
    }

    public Decision decide(int score) {
        if (score >= blockThreshold) {
            return Decision.BLOCKED;
        }
        return score >= reviewThreshold ? Decision.REVIEW : Decision.APPROVED;
    }
}
