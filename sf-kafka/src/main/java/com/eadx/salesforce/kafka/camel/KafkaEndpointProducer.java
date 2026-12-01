package com.eadx.salesforce.kafka.camel;

import org.apache.camel.builder.endpoint.dsl.KafkaEndpointBuilderFactory;

public interface KafkaEndpointProducer {
    KafkaEndpointBuilderFactory.KafkaEndpointConsumerBuilder readEndpoint(String topicName);

    KafkaEndpointBuilderFactory.KafkaEndpointProducerBuilder writeEndpoint(String topicName);

    KafkaEndpointBuilderFactory.KafkaEndpointProducerBuilder writeWatermarkEndpoint(String topicName);
}
