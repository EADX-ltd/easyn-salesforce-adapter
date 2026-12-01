package com.eadx.salesforce.kafka.streams;

import org.apache.kafka.streams.KafkaStreams;

/**
 * Implement as a Spring bean to be told about every Kafka Streams state change of the app's
 * {@code StreamsBuilderFactoryBean} (see {@link KafkaStreamsStateListenerConfig}).
 */
public interface KafkaStreamsStateListener {

    void onChange(KafkaStreams.State newState, KafkaStreams.State oldState);
}
