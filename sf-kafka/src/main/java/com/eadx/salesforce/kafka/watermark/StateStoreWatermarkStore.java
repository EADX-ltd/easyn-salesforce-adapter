package com.eadx.salesforce.kafka.watermark;

import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

import java.util.Optional;

/** {@link WatermarkStore} backed by the {@code watermark-store} Kafka Streams KTable. */
@Component
@RequiredArgsConstructor
public class StateStoreWatermarkStore implements WatermarkStore {

    private final WatermarkRepository watermarkRepository;

    @Override
    public Optional<Long> get(String sObjectName) {
        return Optional.ofNullable(watermarkRepository.get(sObjectName));
    }
}
