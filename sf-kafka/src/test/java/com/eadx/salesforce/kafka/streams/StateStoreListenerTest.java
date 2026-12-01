package com.eadx.salesforce.kafka.streams;

import com.eadx.salesforce.kafka.repository.StoreRepository;
import org.apache.kafka.streams.KafkaStreams;
import org.apache.kafka.streams.errors.InvalidStateStoreException;
import org.junit.jupiter.api.Test;
import org.springframework.kafka.config.StreamsBuilderFactoryBean;

import java.util.List;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

class StateStoreListenerTest {

    private final KafkaStreams kafkaStreams = mock(KafkaStreams.class);
    private final StreamsBuilderFactoryBean factoryBean = mock(StreamsBuilderFactoryBean.class);
    private final StoreRepository<?, ?> first = mock(StoreRepository.class);
    private final StoreRepository<?, ?> second = mock(StoreRepository.class);
    private final StateStoreListener listener = new StateStoreListener(List.of(first, second), factoryBean);

    @Test
    void attachesAllStoresWhenRunning() {
        when(factoryBean.getKafkaStreams()).thenReturn(kafkaStreams);

        listener.onChange(KafkaStreams.State.RUNNING, KafkaStreams.State.REBALANCING);

        verify(first).setStore(kafkaStreams);
        verify(second).setStore(kafkaStreams);
    }

    @Test
    void ignoresOtherStates() {
        listener.onChange(KafkaStreams.State.REBALANCING, KafkaStreams.State.CREATED);

        verifyNoInteractions(first, second, factoryBean);
    }

    @Test
    void oneFailingStoreDoesNotStopTheOthersOrThrow() {
        when(factoryBean.getKafkaStreams()).thenReturn(kafkaStreams);
        doThrow(new InvalidStateStoreException("not ready")).when(first).setStore(any());

        listener.onChange(KafkaStreams.State.RUNNING, KafkaStreams.State.REBALANCING);

        verify(second).setStore(kafkaStreams);
    }
}
