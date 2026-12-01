package com.eadx.salesforce.kafka.watermark;

import com.eadx.salesforce.kafka.repository.StoreRepository;

public interface WatermarkRepository extends StoreRepository<String, Long> {
}
