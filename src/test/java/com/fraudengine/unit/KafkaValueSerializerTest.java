package com.fraudengine.unit;

import com.fraudengine.infrastructure.kafka.KafkaValueSerializer;
import java.nio.charset.StandardCharsets;
import java.util.Map;
import org.apache.kafka.common.header.internals.RecordHeaders;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class KafkaValueSerializerTest {

    @Test
    void deadLetterPayloadRetainsOriginalBytes() {
        try (var serializer = new KafkaValueSerializer()) {
            byte[] malformed = {0, 42, -1};
            assertThat(serializer.serialize("transactions.incoming.DLT", new RecordHeaders(), malformed))
                    .containsExactly(malformed);
        }
    }

    @Test
    void ordinaryEventsAreSerializedAsJson() {
        try (var serializer = new KafkaValueSerializer()) {
            byte[] encoded = serializer.serialize("transactions.flagged", new RecordHeaders(),
                    Map.of("decision", "BLOCKED"));
            assertThat(new String(encoded, StandardCharsets.UTF_8)).isEqualTo("{\"decision\":\"BLOCKED\"}");
        }
    }
}
