package com.fraudengine.config;

import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.validation.annotation.Validated;

/**
 * Externalized, business-tunable fraud parameters bound from the {@code fraud:}
 * config prefix. Changing weights or the threshold requires only a config
 * change, not a code deploy.
 *
 * @param weights   per-signal score contributions
 * @param threshold score at or above which a transaction is blocked
 * @param reviewThreshold minimum score for review
 * @param velocity  velocity-window configuration
 */
@Validated
@ConfigurationProperties(prefix = "fraud")
public record FraudProperties(
        @NotNull @Valid Weights weights,
        @Min(2) @Max(100) int threshold,
        @Min(1) @Max(99) int reviewThreshold,
        @NotNull @Valid Velocity velocity
) {
    /**
     * Score contribution for each fraud signal.
     */
    public record Weights(
            @Min(0) @Max(100) int blacklistedMerchant,
            @Min(0) @Max(100) int highVelocity,
            @Min(0) @Max(100) int amountExceeded,
            @Min(0) @Max(100) int highRiskLocation
    ) {
    }

    /**
     * Velocity window settings.
     *
     * @param windowSeconds   fixed window length in seconds
     * @param maxTransactions count above which HIGH_VELOCITY is raised
     */
    public record Velocity(
            @Min(1) int windowSeconds,
            @Min(1) int maxTransactions
    ) {
    }
}
