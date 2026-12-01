package com.eadx.salesforce.kafka.camel;

import lombok.Getter;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;

@Component
@ConditionalOnProperty(name = "kafka.origin", havingValue = "docker")
@Getter
public class KafkaEndpointProducerDockerImpl extends BaseKafkaEndpointProducer {

    private final String groupId;

    @Autowired
    public KafkaEndpointProducerDockerImpl(@Value("${application.kafka.groupId}") String groupId) {
        this.groupId = groupId;
    }

    @Override
    protected String getBootstrapServers() {
        return "kafka:9092";
    }

    @Override
    protected String getSchemaRegistryUrl() {
        return "http://schema-registry:8081";
    }
}
