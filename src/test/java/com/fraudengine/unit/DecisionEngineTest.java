package com.fraudengine.unit;

import com.fraudengine.domain.model.Decision;
import com.fraudengine.domain.pipeline.DecisionEngine;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class DecisionEngineTest {

    private static final int THRESHOLD = 75;
    private final DecisionEngine engine = new DecisionEngine(40, THRESHOLD);

    @Test
    void score_just_below_block_threshold_requires_review() {
        assertThat(engine.decide(74)).isEqualTo(Decision.REVIEW);
    }

    @Test
    void score_exactly_at_threshold_blocks() {
        assertThat(engine.decide(75)).isEqualTo(Decision.BLOCKED);
    }

    @Test
    void score_above_threshold_blocks() {
        assertThat(engine.decide(76)).isEqualTo(Decision.BLOCKED);
    }

    @Test
    void reviewThresholdIsInclusive() {
        assertThat(engine.decide(39)).isEqualTo(Decision.APPROVED);
        assertThat(engine.decide(40)).isEqualTo(Decision.REVIEW);
    }

    @ParameterizedTest
    @CsvSource({"0, 75", "75, 75", "90, 75", "40, 101"})
    void rejectsInvalidThresholdPairs(int review, int block) {
        assertThatThrownBy(() -> new DecisionEngine(review, block))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void zero_score_passes() {
        assertThat(engine.decide(0)).isEqualTo(Decision.APPROVED);
    }
}
