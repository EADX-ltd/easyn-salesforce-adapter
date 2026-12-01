package com.eadx.salesforce.kafka.camel;

import lombok.Getter;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;

@Component
@ConditionalOnProperty(name = "kafka.origin", havingValue = "remote", matchIfMissing = true)
@Getter
public class KafkaEndpointProducerRemoteImpl extends BaseKafkaEndpointProducer {

    private final String groupId;
    private final String bootstrapServers;
    private final String schemaRegistryUrl;

    @Autowired
    public KafkaEndpointProducerRemoteImpl(@Value("${application.kafka.groupId}") String groupId,
                                           @Value("${kafka.bootstrap.servers}") String bootstrapServers,
                                           @Value("${schema.registry.url}") String schemaRegistryUrl) {
        this.groupId = groupId;
        this.bootstrapServers = bootstrapServers;
        this.schemaRegistryUrl = schemaRegistryUrl;
    }
}
