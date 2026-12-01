package com.eadx.salesforce.kafka.camel;

import lombok.extern.slf4j.Slf4j;
import org.apache.camel.builder.endpoint.dsl.KafkaEndpointBuilderFactory;

import static org.apache.camel.builder.endpoint.StaticEndpointBuilders.kafka;

@Slf4j
public abstract class BaseKafkaEndpointProducer implements KafkaEndpointProducer {

    protected abstract String getGroupId();

    protected abstract String getBootstrapServers();

    protected abstract String getSchemaRegistryUrl();

    @Override
    public KafkaEndpointBuilderFactory.KafkaEndpointConsumerBuilder readEndpoint(String topicName) {
        return createFromEndpoint(topicName);
    }

    @Override
    public KafkaEndpointBuilderFactory.KafkaEndpointProducerBuilder writeEndpoint(String topicName) {
        return createToEndpoint(topicName);
    }

    @Override
    public KafkaEndpointBuilderFactory.KafkaEndpointProducerBuilder writeWatermarkEndpoint(String topicName) {
        return createToWatermarkEndpoint(topicName);
    }

    private KafkaEndpointBuilderFactory.KafkaEndpointConsumerBuilder createFromEndpoint(String topicName) {
        return kafka(topicName)
                .brokers(getBootstrapServers())
                .groupId(getGroupId())
                .valueDeserializer("io.confluent.kafka.serializers.KafkaAvroDeserializer")
                .keyDeserializer("org.apache.kafka.common.serialization.StringDeserializer")
                .schemaRegistryURL(getSchemaRegistryUrl())
                .specificAvroReader(true);
    }
    private KafkaEndpointBuilderFactory.KafkaEndpointProducerBuilder createToWatermarkEndpoint(String topicName) {
        return kafka(topicName)
                .brokers(getBootstrapServers())
                .schemaRegistryURL(getSchemaRegistryUrl())
                .valueSerializer("org.apache.kafka.common.serialization.LongSerializer")
                .keySerializer("org.apache.kafka.common.serialization.StringSerializer");

    }

    private KafkaEndpointBuilderFactory.KafkaEndpointProducerBuilder createToEndpoint(String topicName) {
        return kafka(topicName)
                .brokers(getBootstrapServers())
                .schemaRegistryURL(getSchemaRegistryUrl())
                .valueSerializer("io.confluent.kafka.serializers.KafkaAvroSerializer")
                .keySerializer("org.apache.kafka.common.serialization.StringSerializer");
    }
}
