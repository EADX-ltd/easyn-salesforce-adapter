package com.eadx.salesforce.kafka.camel;


import lombok.Getter;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;

@Component
@ConditionalOnProperty(name = "kafka.origin", havingValue = "local")
@Getter
public class KafkaEndpointProducerLocalImpl extends BaseKafkaEndpointProducer {

    private final String groupId;

    @Autowired
    public KafkaEndpointProducerLocalImpl(@Value("${application.kafka.groupId}") String groupId) {
        this.groupId = groupId;
    }

    @Override
    protected String getBootstrapServers() {
        return "localhost:9092";
    }

    @Override
    protected String getSchemaRegistryUrl() {
        return "http://localhost:8081";
    }
}
