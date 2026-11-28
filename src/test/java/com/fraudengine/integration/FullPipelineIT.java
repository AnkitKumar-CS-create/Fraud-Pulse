package com.fraudengine.integration;

import com.fraudengine.application.TransactionEvaluationService;
import com.fraudengine.domain.model.Decision;
import com.fraudengine.domain.model.FraudDecision;
import com.fraudengine.domain.model.TransactionRequest;
import com.fraudengine.infrastructure.persistence.AuditLogJpaRepository;
import com.fraudengine.infrastructure.redis.RedisKeys;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.data.redis.core.StringRedisTemplate;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;
import java.util.concurrent.CyclicBarrier;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Drives a transaction through the real pipeline against live Postgres and Redis
 * and asserts the audit row is written.
 */
class FullPipelineIT extends AbstractIntegrationTest {

    @Autowired
    private TransactionEvaluationService evaluationService;

    @Autowired
    private AuditLogJpaRepository auditRepository;

    @Autowired
    private StringRedisTemplate redis;

    @Test
    void blacklisted_merchant_is_scored_and_audited() {
        String txId = UUID.randomUUID().toString();
        TransactionRequest request = new TransactionRequest(
                txId, "it-" + txId, new BigDecimal("100.00"), "USD",
                "merch_001", "Dodgy Store", "United States", Instant.now());

        FraudDecision decision = evaluationService.evaluate(request);

        assertThat(decision.reasons()).contains("BLACKLISTED_MERCHANT");
        assertThat(decision.riskScore()).isEqualTo(40);
        assertThat(decision.decision()).isEqualTo(Decision.REVIEW);
        assertThat(auditRepository.findByTransactionId(txId)).isPresent();
    }

    @Test
    void concurrent_evaluations_share_a_decision_and_one_redis_increment() throws Exception {
        String txId = UUID.randomUUID().toString();
        String account = "it-" + txId;
        TransactionRequest request = new TransactionRequest(
                txId, account, new BigDecimal("100.00"), "USD",
                "merch_999", "Synthetic Store", "United States", Instant.now());
        CyclicBarrier start = new CyclicBarrier(2);

        try (var executor = Executors.newFixedThreadPool(2)) {
            var first = executor.submit(() -> {
                start.await(5, TimeUnit.SECONDS);
                return evaluationService.evaluate(request);
            });
            var second = executor.submit(() -> {
                start.await(5, TimeUnit.SECONDS);
                return evaluationService.evaluate(request);
            });

            FraudDecision original = first.get(15, TimeUnit.SECONDS);
            FraudDecision duplicate = second.get(15, TimeUnit.SECONDS);
            assertThat(duplicate.transactionId()).isEqualTo(original.transactionId());
            assertThat(duplicate.decision()).isEqualTo(original.decision());
            assertThat(duplicate.riskScore()).isEqualTo(original.riskScore());
            assertThat(redis.opsForValue().get(RedisKeys.velocity(account))).isEqualTo("1");
        }
    }
}
