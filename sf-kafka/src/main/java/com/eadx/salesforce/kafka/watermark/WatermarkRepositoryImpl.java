package com.eadx.salesforce.kafka.watermark;

import com.eadx.salesforce.kafka.repository.BaseStoreRepository;
import org.springframework.stereotype.Repository;


import static com.eadx.salesforce.kafka.watermark.WatermarkStoreConfig.WATERMARK_STATE_STORE;


@Repository
public class WatermarkRepositoryImpl extends BaseStoreRepository<String, Long> implements WatermarkRepository {
    public WatermarkRepositoryImpl() {super(WATERMARK_STATE_STORE);}

}
