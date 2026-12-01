package com.eadx.salesforce.kafka.watermark;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class StateStoreWatermarkStoreTest {

    private final WatermarkRepository repository = mock(WatermarkRepository.class);
    private final StateStoreWatermarkStore watermarkStore = new StateStoreWatermarkStore(repository);

    @Test
    void returnsTheStoredWatermark() {
        when(repository.get("Account")).thenReturn(1714557600000L);

        assertThat(watermarkStore.get("Account")).contains(1714557600000L);
    }

    @Test
    void isEmptyWhenNothingIsStoredOrTheStoreIsNotReady() {
        // BaseStoreRepository.get returns null both for a missing key and for a store that is not attached yet
        assertThat(watermarkStore.get("Account")).isEmpty();
    }
}
