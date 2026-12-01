package com.eadx.salesforce.kafka.camel;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import java.util.List;

/**
 * Fails the start with a clear message when {@code kafka.origin} ({@code KAFKA_ORIGIN}) names no
 * {@link KafkaEndpointProducer} implementation; otherwise Spring would only report a missing bean.
 */
@Component
public class KafkaOriginCheck {

    static final List<String> ORIGINS = List.of("remote", "local", "docker", "test");

    public KafkaOriginCheck(@Value("${kafka.origin:remote}") String origin) {
        if (!ORIGINS.contains(origin)) {
            throw new IllegalStateException("KAFKA_ORIGIN (kafka.origin) must be one of " + String.join(", ", ORIGINS)
                    + ", was '" + origin + "'");
        }
    }
}
