package com.fraudengine.infrastructure.kafka;

import org.springframework.kafka.support.serializer.JsonSerializer;

/** Writes ordinary events as JSON while preserving undecodable dead-letter payloads byte for byte. */
public class KafkaValueSerializer extends JsonSerializer<Object> {

    @Override
    public byte[] serialize(String topic, Object value) {
        return value instanceof byte[] original ? original : super.serialize(topic, value);
    }
}
