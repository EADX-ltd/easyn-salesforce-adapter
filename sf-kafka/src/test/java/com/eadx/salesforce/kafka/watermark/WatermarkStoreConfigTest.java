package com.eadx.salesforce.kafka.watermark;

import org.apache.kafka.common.serialization.Serdes;
import org.apache.kafka.streams.StreamsBuilder;
import org.apache.kafka.streams.StreamsConfig;
import org.apache.kafka.streams.TestInputTopic;
import org.apache.kafka.streams.TopologyTestDriver;
import org.apache.kafka.streams.state.KeyValueStore;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.test.util.ReflectionTestUtils;

import java.nio.file.Path;
import java.util.Properties;

import static org.assertj.core.api.Assertions.assertThat;

/** The watermark topic is materialized as the {@code watermark-store} KTable: last value per SObject wins. */
class WatermarkStoreConfigTest {

    private static final String TOPIC = "salesforce.watermarks";

    @TempDir
    Path stateDir;

    private TopologyTestDriver driver;
    private TestInputTopic<String, Long> watermarks;

    @BeforeEach
    void setUp() {
        WatermarkStoreConfig config = new WatermarkStoreConfig();
        ReflectionTestUtils.setField(config, "watermarkTopic", TOPIC);
        StreamsBuilder builder = new StreamsBuilder();
        config.watermarkTable(builder);

        Properties props = new Properties();
        props.put(StreamsConfig.APPLICATION_ID_CONFIG, "watermark-store-test");
        props.put(StreamsConfig.BOOTSTRAP_SERVERS_CONFIG, "dummy:9092");
        props.put(StreamsConfig.STATE_DIR_CONFIG, stateDir.toString());
        driver = new TopologyTestDriver(builder.build(), props);
        watermarks = driver.createInputTopic(TOPIC, Serdes.String().serializer(), Serdes.Long().serializer());
    }

    @AfterEach
    void tearDown() {
        driver.close();
    }

    @Test
    void storeHoldsTheLatestWatermarkPerSObject() {
        watermarks.pipeInput("Account", 1L);
        watermarks.pipeInput("Event", 5L);
        watermarks.pipeInput("Account", 2L);

        KeyValueStore<String, Long> store = driver.getKeyValueStore(WatermarkStoreConfig.WATERMARK_STATE_STORE);
        assertThat(store.get("Account")).isEqualTo(2L);
        assertThat(store.get("Event")).isEqualTo(5L);
        assertThat(store.get("User")).isNull();
    }

    @Test
    void tombstoneRemovesTheWatermark() {
        watermarks.pipeInput("Account", 1L);
        watermarks.pipeInput("Account", (Long) null);

        KeyValueStore<String, Long> store = driver.getKeyValueStore(WatermarkStoreConfig.WATERMARK_STATE_STORE);
        assertThat(store.get("Account")).isNull();
    }
}
