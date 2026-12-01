package com.eadx.salesforce.kafka.streams;

import com.eadx.salesforce.kafka.repository.StoreRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.apache.kafka.streams.KafkaStreams;
import org.springframework.kafka.config.StreamsBuilderFactoryBean;
import org.springframework.stereotype.Component;

import java.util.List;

/**
 * Attaches every {@link StoreRepository} to its queryable state store once Kafka Streams is RUNNING
 * (again after each rebalance). Called via {@link KafkaStreamsStateListenerConfig}.
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class StateStoreListener implements KafkaStreamsStateListener {

    private final List<StoreRepository<?, ?>> repositories;
    private final StreamsBuilderFactoryBean factoryBean;

    @Override
    public void onChange(KafkaStreams.State newState, KafkaStreams.State oldState) {
        if (!KafkaStreams.State.RUNNING.equals(newState)) {
            return;
        }
        KafkaStreams kafkaStreams = factoryBean.getKafkaStreams();
        for (StoreRepository<?, ?> repository : repositories) {
            // This runs on a Kafka Streams thread: never let one store failure escape and kill it.
            try {
                repository.setStore(kafkaStreams);
            } catch (RuntimeException e) {
                log.warn("Could not attach state store for {}: {}", repository.getClass().getSimpleName(), e.toString());
            }
        }
    }
}
