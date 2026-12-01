package com.eadx.salesforce.kafka.repository;

import org.apache.kafka.streams.KafkaStreams;
import org.apache.kafka.streams.StoreQueryParameters;
import org.apache.kafka.streams.state.KeyValueIterator;
import org.apache.kafka.streams.state.ReadOnlyKeyValueStore;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

import java.time.Duration;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class BaseStoreRepositoryTest {

    private static final String STORE_NAME = "some-store";

    @SuppressWarnings("unchecked")
    private final ReadOnlyKeyValueStore<String, Object> store = mock(ReadOnlyKeyValueStore.class);
    private final KafkaStreams kafkaStreams = mock(KafkaStreams.class);
    private final BaseStoreRepository<String, Object> repository = new BaseStoreRepository<>(STORE_NAME) {
    };

    private void attachStore() {
        when(kafkaStreams.store(any())).thenReturn(store);
        repository.setStore(kafkaStreams);
    }

    @Nested
    class BeforeTheStoreIsAttached {

        @Test
        void isNotReady() {
            assertThat(repository.isReady()).isFalse();
        }

        @Test
        void getReturnsNull() {
            assertThat(repository.get("key")).isNull();
        }

        @Test
        void approximateNumEntriesIsZero() {
            assertThat(repository.approximateNumEntries()).isZero();
        }

        @Test
        void rangeAllAndGetStoreThrow() {
            assertThatThrownBy(() -> repository.range("a", "z")).isInstanceOf(IllegalStateException.class)
                    .hasMessage("Store is not initialized yet");
            assertThatThrownBy(repository::all).isInstanceOf(IllegalStateException.class)
                    .hasMessage("Store is not initialized yet");
            assertThatThrownBy(repository::getStore).isInstanceOf(IllegalStateException.class)
                    .hasMessage("Store is not initialized yet");
        }
    }

    @Nested
    class AfterTheStoreIsAttached {

        @Test
        void setStoreQueriesKafkaStreamsForTheConfiguredStoreName() {
            attachStore();

            @SuppressWarnings("unchecked")
            ArgumentCaptor<StoreQueryParameters<ReadOnlyKeyValueStore<String, Object>>> parameters =
                    ArgumentCaptor.forClass(StoreQueryParameters.class);
            verify(kafkaStreams).store(parameters.capture());
            assertThat(parameters.getValue().storeName()).isEqualTo(STORE_NAME);
            assertThat(repository.isReady()).isTrue();
            assertThat(repository.getStore()).isSameAs(store);
        }

        @Test
        void readsAreDelegatedToTheStore() {
            attachStore();
            @SuppressWarnings("unchecked")
            KeyValueIterator<String, Object> range = mock(KeyValueIterator.class);
            @SuppressWarnings("unchecked")
            KeyValueIterator<String, Object> all = mock(KeyValueIterator.class);
            when(store.get("key")).thenReturn("value");
            when(store.range("a", "z")).thenReturn(range);
            when(store.all()).thenReturn(all);
            when(store.approximateNumEntries()).thenReturn(42L);

            assertThat(repository.get("key")).isEqualTo("value");
            assertThat(repository.range("a", "z")).isSameAs(range);
            assertThat(repository.all()).isSameAs(all);
            assertThat(repository.approximateNumEntries()).isEqualTo(42L);
        }
    }

    @Nested
    class AwaitReady {

        @AfterEach
        void clearInterruptFlag() {
            Thread.interrupted();
        }

        @Test
        void returnsAtOnceWhenTheStoreIsAttached() {
            attachStore();

            repository.awaitReady(Duration.ZERO);

            assertThat(repository.isReady()).isTrue();
        }

        @Test
        void waitsUntilTheStoreIsAttached() throws Exception {
            when(kafkaStreams.store(any())).thenReturn(store);
            CompletableFuture<Void> attach = CompletableFuture.runAsync(() -> repository.setStore(kafkaStreams),
                    CompletableFuture.delayedExecutor(100, TimeUnit.MILLISECONDS));

            repository.awaitReady(Duration.ofSeconds(10));

            assertThat(repository.isReady()).isTrue();
            attach.get(1, TimeUnit.SECONDS);
        }

        @Test
        void throwsWhenTheStoreIsNotAttachedInTime() {
            assertThatThrownBy(() -> repository.awaitReady(Duration.ofMillis(1)))
                    .isInstanceOf(IllegalStateException.class)
                    .hasMessage("Kafka state store not ready within PT0.001S");
        }

        @Test
        void throwsAndKeepsTheInterruptFlagWhenInterrupted() {
            Thread.currentThread().interrupt();

            assertThatThrownBy(() -> repository.awaitReady(Duration.ofSeconds(10)))
                    .isInstanceOf(RuntimeException.class)
                    .hasMessage("Interrupted while waiting for Kafka state store readiness")
                    .hasCauseInstanceOf(InterruptedException.class);
            assertThat(Thread.currentThread().isInterrupted()).isTrue();
        }
    }
}
