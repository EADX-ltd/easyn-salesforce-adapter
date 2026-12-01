package com.eadx.salesforce.kafka.repository;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.apache.kafka.streams.KafkaStreams;
import org.apache.kafka.streams.StoreQueryParameters;
import org.apache.kafka.streams.state.KeyValueIterator;
import org.apache.kafka.streams.state.QueryableStoreTypes;
import org.apache.kafka.streams.state.ReadOnlyKeyValueStore;

import java.time.Duration;


@RequiredArgsConstructor
@Slf4j
public abstract class BaseStoreRepository<K, V> implements StoreRepository<K, V> {


    private final String storeName;
    protected ReadOnlyKeyValueStore<K, V> store;


    @Override
    public V get(K key) {
        if (store == null) {
            return null;
        }
        return store.get(key);
    }

    @Override
    public KeyValueIterator<K, V> range(K from, K to) {
        if (store == null) {
            throw new IllegalStateException("Store is not initialized yet");
        }
        return store.range(from, to);
    }

    @Override
    public KeyValueIterator<K, V> all() {
        if (store == null) {
            throw new IllegalStateException("Store is not initialized yet");
        }
        return store.all();
    }

    @Override
    public long approximateNumEntries() {
        if (store == null) {
            return 0;
        }
        return store.approximateNumEntries();
    }

    @Override
    public ReadOnlyKeyValueStore<K, V> getStore() {
        if (store == null) {
            throw new IllegalStateException("Store is not initialized yet");
        }
        return store;
    }

    @Override
    public void setStore(KafkaStreams kafkaStreams) {
        store = kafkaStreams.store(StoreQueryParameters.fromNameAndType(storeName, QueryableStoreTypes.keyValueStore()));
        log.info("Store {} initialized", storeName);
    }

    @Override
    public boolean isReady() {
        return store != null;
    }

    public void awaitReady(Duration timeout) {
        long end = System.currentTimeMillis() + timeout.toMillis();
        while (!isReady()) {
            if (System.currentTimeMillis() > end) {
                throw new IllegalStateException("Kafka state store not ready within " + timeout);
            }
            try {
                Thread.sleep(200);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                throw new RuntimeException("Interrupted while waiting for Kafka state store readiness", e);
            }
        }
    }
}

