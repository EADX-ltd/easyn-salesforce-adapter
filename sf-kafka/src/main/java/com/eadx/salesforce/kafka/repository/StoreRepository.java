package com.eadx.salesforce.kafka.repository;

import org.apache.kafka.streams.KafkaStreams;
import org.apache.kafka.streams.state.KeyValueIterator;
import org.apache.kafka.streams.state.ReadOnlyKeyValueStore;

import java.time.Duration;

public interface StoreRepository<K, V> {
    V get(K key);

    KeyValueIterator<K, V> range(K from, K to);

    KeyValueIterator<K, V> all();

    long approximateNumEntries();

    ReadOnlyKeyValueStore<K, V> getStore();

    void setStore(KafkaStreams kafkaStreams);

    boolean isReady();

    void awaitReady(Duration timeout);
}
