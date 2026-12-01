package com.eadx.salesforce.kafka.watermark;

import java.util.Optional;

/**
 * Read side of the watermark topic, as seen by the Salesforce adapter.
 * The adapter depends only on this interface, not on Kafka Streams.
 */
public interface WatermarkStore {

    /**
     * @param sObjectName Salesforce object name, e.g. {@code Account}
     * @return the last stored watermark in epoch millis, or empty if none is stored yet
     *         (or the backing state store is not ready yet)
     */
    Optional<Long> get(String sObjectName);
}
