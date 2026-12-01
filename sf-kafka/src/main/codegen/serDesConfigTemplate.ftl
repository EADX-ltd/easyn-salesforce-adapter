package com.eadx.salesforce.kafka.config;
<#list dataModel.dataModels as context>
import com.eadx.avro.sf.${context.objectName};
</#list>

import io.confluent.kafka.streams.serdes.avro.SpecificAvroSerde;
import lombok.RequiredArgsConstructor;
import org.springframework.boot.autoconfigure.kafka.KafkaProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.kafka.annotation.KafkaStreamsDefaultConfiguration;
import org.springframework.kafka.config.KafkaStreamsConfiguration;

import java.util.HashMap;
import java.util.Map;

@Configuration
@RequiredArgsConstructor
public class SerDesConfig {

    private final KafkaProperties kafkaProperties;

    @Bean(name = KafkaStreamsDefaultConfiguration.DEFAULT_STREAMS_CONFIG_BEAN_NAME)
    public KafkaStreamsConfiguration kStreamsConfig() {
        return new KafkaStreamsConfiguration(serdeConfig());
    }



                <#list dataModel.dataModels as context>
    @Bean
    public SpecificAvroSerde${"<"}${context.objectName}${">"}  ${context.objectNameCamelCase}SpecificAvroSerde() {
        SpecificAvroSerde${"<"}${context.objectName}${">"}  serde = new SpecificAvroSerde${"<"}${">"}();
        Map${"<"}String, Object${">"}  serdeConfig = serdeConfig();
        serde.configure(serdeConfig, false);
        return serde;
    }
     </#list>


    private Map${"<"}String, Object${">"}  serdeConfig() {
        return new HashMap${"<"}${">"}(kafkaProperties.getProperties());
    }
}