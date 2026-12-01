package com.eadx.salesforce.kafka.watermark;

import org.apache.kafka.streams.KafkaStreams;
import org.apache.kafka.streams.StoreQueryParameters;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;

class WatermarkRepositoryImplTest {

    @Test
    void readsTheWatermarkKTableStore() {
        KafkaStreams kafkaStreams = mock(KafkaStreams.class);

        new WatermarkRepositoryImpl().setStore(kafkaStreams);

        ArgumentCaptor<StoreQueryParameters<?>> parameters = ArgumentCaptor.forClass(StoreQueryParameters.class);
        verify(kafkaStreams).store(parameters.capture());
        assertThat(parameters.getValue().storeName()).isEqualTo(WatermarkStoreConfig.WATERMARK_STATE_STORE);
    }
}
