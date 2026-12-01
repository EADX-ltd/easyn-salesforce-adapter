package com.eadx.salesforce.kafka.watermark;

import com.eadx.salesforce.kafka.streams.KafkaStreamsStateListenerConfig;
import com.eadx.salesforce.kafka.streams.StateStoreListener;
import org.apache.kafka.clients.admin.Admin;
import org.apache.kafka.clients.admin.AdminClientConfig;
import org.apache.kafka.clients.admin.NewTopic;
import org.apache.kafka.common.config.TopicConfig;
import org.apache.kafka.common.serialization.Serdes;
import org.apache.kafka.streams.StreamsConfig;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.kafka.annotation.EnableKafkaStreams;
import org.springframework.kafka.annotation.KafkaStreamsDefaultConfiguration;
import org.springframework.kafka.config.KafkaStreamsConfiguration;
import org.springframework.kafka.config.StreamsBuilderFactoryBeanConfigurer;
import org.springframework.kafka.core.KafkaTemplate;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.kafka.ConfluentKafkaContainer;
import org.testcontainers.utility.DockerImageName;

import java.nio.file.Path;
import java.time.Duration;
import java.util.List;
import java.util.Map;
import java.util.concurrent.TimeUnit;

import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;

/**
 * End to end against a real broker: a watermark written with {@code watermarkKafkaTemplate} reaches the
 * {@code watermark-store} KTable, and {@link StateStoreWatermarkStore} can read it. This only works if
 * {@link KafkaStreamsStateListenerConfig} registers the state listener, so that {@link StateStoreListener}
 * attaches the store once Kafka Streams is RUNNING. Before that fix the store was never attached and every
 * read returned empty.
 *
 * <p>Needs Docker (skipped without it). Uses {@code confluentinc/cp-kafka:7.7.1}, the image used by the local
 * docker setup.
 */
@Testcontainers(disabledWithoutDocker = true)
class WatermarkStoreKafkaIntegrationTest {

    private static final String TOPIC = "salesforce.watermarks";

    @Container
    static final ConfluentKafkaContainer KAFKA =
            new ConfluentKafkaContainer(DockerImageName.parse("confluentinc/cp-kafka:7.7.1"));

    @TempDir
    static Path stateDir;

    @BeforeAll
    static void createCompactedWatermarkTopic() throws Exception {
        // Kafka Streams refuses to start when a source topic is missing
        try (Admin admin = Admin.create(Map.of(AdminClientConfig.BOOTSTRAP_SERVERS_CONFIG, KAFKA.getBootstrapServers()))) {
            admin.createTopics(List.of(new NewTopic(TOPIC, 1, (short) 1)
                    .configs(Map.of(TopicConfig.CLEANUP_POLICY_CONFIG, TopicConfig.CLEANUP_POLICY_COMPACT))))
                    .all().get(30, TimeUnit.SECONDS);
        }
    }

    private final ApplicationContextRunner runner = new ApplicationContextRunner()
            .withUserConfiguration(KafkaStreamsTestConfig.class,
                    WatermarkStoreConfig.class, WatermarkRepositoryImpl.class, StateStoreWatermarkStore.class,
                    WatermarkKafkaProducerConfig.class,
                    StateStoreListener.class, KafkaStreamsStateListenerConfig.class)
            .withPropertyValues(
                    "kafka.bootstrap.servers=" + KAFKA.getBootstrapServers(),
                    "kafka.topics.watermark=" + TOPIC,
                    "test.state-dir=" + stateDir);

    @Test
    void watermarkWrittenToTheTopicCanBeReadFromTheWatermarkStore() {
        runner.run(context -> {
            assertThat(context).hasNotFailed();
            WatermarkStore watermarkStore = context.getBean(WatermarkStore.class);
            @SuppressWarnings("unchecked")
            KafkaTemplate<String, Long> template = context.getBean("watermarkKafkaTemplate", KafkaTemplate.class);

            template.send(TOPIC, "Account", 1714557600000L).get(30, TimeUnit.SECONDS);
            await().atMost(Duration.ofSeconds(60))
                    .untilAsserted(() -> assertThat(watermarkStore.get("Account")).contains(1714557600000L));

            template.send(TOPIC, "Account", 1714557700000L).get(30, TimeUnit.SECONDS);
            await().atMost(Duration.ofSeconds(30))
                    .untilAsserted(() -> assertThat(watermarkStore.get("Account")).contains(1714557700000L));
            assertThat(watermarkStore.get("Event")).isEmpty();
        });
    }

    @Configuration
    @EnableKafkaStreams
    static class KafkaStreamsTestConfig {

        @Bean(name = KafkaStreamsDefaultConfiguration.DEFAULT_STREAMS_CONFIG_BEAN_NAME)
        KafkaStreamsConfiguration kStreamsConfig(@Value("${kafka.bootstrap.servers}") String bootstrapServers,
                                                 @Value("${test.state-dir}") String stateDir) {
            return new KafkaStreamsConfiguration(Map.of(
                    StreamsConfig.APPLICATION_ID_CONFIG, "watermark-store-it",
                    StreamsConfig.BOOTSTRAP_SERVERS_CONFIG, bootstrapServers,
                    StreamsConfig.STATE_DIR_CONFIG, stateDir,
                    StreamsConfig.DEFAULT_KEY_SERDE_CLASS_CONFIG, Serdes.StringSerde.class,
                    StreamsConfig.DEFAULT_VALUE_SERDE_CLASS_CONFIG, Serdes.StringSerde.class));
        }

        @Bean
        StreamsBuilderFactoryBeanConfigurer shortCloseTimeout() {
            return factoryBean -> factoryBean.setCloseTimeout(5);
        }
    }
}
