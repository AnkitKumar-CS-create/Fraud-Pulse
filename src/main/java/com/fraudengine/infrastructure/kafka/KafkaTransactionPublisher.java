package com.fraudengine.infrastructure.kafka;

import com.fraudengine.domain.model.FraudDecision;
import com.fraudengine.domain.model.TransactionRequest;
import com.fraudengine.domain.ports.FlaggedTransactionPublisher;
import com.fraudengine.domain.ports.IncomingTransactionPublisher;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import org.springframework.kafka.KafkaException;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.stereotype.Component;

/**
 * Kafka-backed implementation of the publishing ports. The transaction id is
 * used as the partition key so all events for one transaction stay ordered on
 * the same partition.
 */
@Component
public class KafkaTransactionPublisher implements IncomingTransactionPublisher, FlaggedTransactionPublisher {

    private final KafkaTemplate<String, Object> kafkaTemplate;

    public KafkaTransactionPublisher(KafkaTemplate<String, Object> kafkaTemplate) {
        this.kafkaTemplate = kafkaTemplate;
    }

    @Override
    public void publish(TransactionRequest request) {
        publishAndAwait(KafkaTopics.INCOMING, request.transactionId(), request);
    }

    @Override
    public void publish(FraudDecision decision) {
        publishAndAwait(KafkaTopics.FLAGGED, decision.transactionId(), decision);
    }

    private void publishAndAwait(String topic, String key, Object payload) {
        try {
            kafkaTemplate.send(topic, key, payload).get(5, TimeUnit.SECONDS);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new KafkaException("Interrupted publishing to " + topic, e);
        } catch (ExecutionException | TimeoutException e) {
            throw new KafkaException("Unable to confirm publication to " + topic, e);
        }
    }
}
