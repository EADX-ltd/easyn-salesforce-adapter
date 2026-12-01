package com.eadx.salesforce.kafka.watermark;

import org.apache.kafka.common.serialization.Serdes;
import org.apache.kafka.common.utils.Bytes;
import org.apache.kafka.streams.StreamsBuilder;
import org.apache.kafka.streams.kstream.Consumed;
import org.apache.kafka.streams.kstream.KTable;
import org.apache.kafka.streams.kstream.Materialized;
import org.apache.kafka.streams.state.KeyValueStore;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@Configuration
public class WatermarkStoreConfig {


    public static final String WATERMARK_STATE_STORE = "watermark-store";
    @Value("${kafka.topics.watermark}")
    private String watermarkTopic;
    @Bean
    public KTable<String, Long> watermarkTable(StreamsBuilder builder) {
        return builder.table(
                watermarkTopic, // compacted topic
                Consumed.with(Serdes.String(), Serdes.Long()),
                Materialized.<String, Long, KeyValueStore<Bytes, byte[]>>as(WATERMARK_STATE_STORE)
                        .withKeySerde(Serdes.String())
                        .withValueSerde(Serdes.Long())
        );
    }
}