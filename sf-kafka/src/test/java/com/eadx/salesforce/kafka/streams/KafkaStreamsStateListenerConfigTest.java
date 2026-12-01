package com.eadx.salesforce.kafka.streams;

import com.eadx.salesforce.kafka.repository.StoreRepository;
import org.apache.kafka.common.serialization.Serdes;
import org.apache.kafka.streams.KafkaStreams;
import org.apache.kafka.streams.StreamsBuilder;
import org.apache.kafka.streams.StreamsConfig;
import org.junit.jupiter.api.Test;
import org.mockito.Mockito;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.kafka.annotation.EnableKafkaStreams;
import org.springframework.kafka.annotation.KafkaStreamsDefaultConfiguration;
import org.springframework.kafka.config.KafkaStreamsConfiguration;
import org.springframework.kafka.config.StreamsBuilderFactoryBean;

import java.time.Duration;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CopyOnWriteArrayList;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Proves that {@link KafkaStreamsStateListener} beans are really called by Kafka Streams. No broker is needed:
 * {@code KafkaStreams.start()} moves CREATED -> REBALANCING synchronously, which the listener must see.
 * Before the fix this list stayed empty (nothing registered a state listener on the factory bean).
 */
class KafkaStreamsStateListenerConfigTest {

    private final ApplicationContextRunner runner = new ApplicationContextRunner()
            .withUserConfiguration(StreamsTestConfig.class, KafkaStreamsStateListenerConfig.class,
                    StateStoreListener.class);

    @Test
    void stateChangesReachEveryKafkaStreamsStateListener() {
        runner.run(context -> {
            assertThat(context).hasNotFailed(); // also: no cycle StateStoreListener -> factory bean -> configurer

            StreamsBuilderFactoryBean factoryBean = context.getBean(StreamsBuilderFactoryBean.class);
            RecordingListener recorder = context.getBean(RecordingListener.class);
            factoryBean.start();
            try {
                assertThat(recorder.transitions).contains(KafkaStreams.State.CREATED + "->" + KafkaStreams.State.REBALANCING);
            } finally {
                factoryBean.stop();
            }
        });
    }

    @Configuration
    @EnableKafkaStreams
    static class StreamsTestConfig {

        @Bean(name = KafkaStreamsDefaultConfiguration.DEFAULT_STREAMS_CONFIG_BEAN_NAME)
        KafkaStreamsConfiguration kStreamsConfig() {
            return new KafkaStreamsConfiguration(Map.of(
                    StreamsConfig.APPLICATION_ID_CONFIG, "state-listener-test",
                    StreamsConfig.BOOTSTRAP_SERVERS_CONFIG, "localhost:1", // never reached
                    StreamsConfig.STATE_DIR_CONFIG, System.getProperty("java.io.tmpdir") + "/state-listener-test",
                    StreamsConfig.DEFAULT_KEY_SERDE_CLASS_CONFIG, Serdes.StringSerde.class,
                    StreamsConfig.DEFAULT_VALUE_SERDE_CLASS_CONFIG, Serdes.StringSerde.class));
        }

        @Bean
        Object topology(StreamsBuilder builder) {
            builder.stream("state-listener-test-in").to("state-listener-test-out");
            return new Object();
        }

        @Bean
        org.springframework.kafka.config.StreamsBuilderFactoryBeanConfigurer shortCloseTimeout() {
            return factoryBean -> {
                factoryBean.setAutoStartup(false);
                factoryBean.setCloseTimeout(1);
            };
        }

        @Bean
        RecordingListener recordingListener() {
            return new RecordingListener();
        }

        @Bean
        StoreRepository<String, Long> someRepository() {
            @SuppressWarnings("unchecked")
            StoreRepository<String, Long> repository = Mockito.mock(StoreRepository.class);
            return repository;
        }
    }

    static class RecordingListener implements KafkaStreamsStateListener {
        final List<String> transitions = new CopyOnWriteArrayList<>();

        @Override
        public void onChange(KafkaStreams.State newState, KafkaStreams.State oldState) {
            transitions.add(oldState + "->" + newState);
        }
    }
}
