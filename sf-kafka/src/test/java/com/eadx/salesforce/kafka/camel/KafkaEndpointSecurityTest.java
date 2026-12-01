package com.eadx.salesforce.kafka.camel;

import org.apache.camel.component.kafka.KafkaComponent;
import org.apache.camel.component.kafka.KafkaConfiguration;
import org.apache.camel.component.kafka.KafkaEndpoint;
import org.apache.camel.impl.DefaultCamelContext;
import org.junit.jupiter.api.Test;

import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * The endpoints of {@link KafkaEndpointProducer} set only brokers, registry and serializers, so TLS/SASL and
 * registry credentials come from the Kafka component ({@code camel.component.kafka.*}, see README "Kafka
 * security"). Pins that the component settings reach every endpoint built here.
 */
class KafkaEndpointSecurityTest {

    @Test
    void componentSecuritySettingsReachTheEndpoints() throws Exception {
        try (DefaultCamelContext camel = new DefaultCamelContext()) {
            KafkaConfiguration secured = new KafkaConfiguration();
            secured.setSecurityProtocol("SASL_SSL");
            secured.setSaslMechanism("PLAIN");
            secured.setSaslJaasConfig("org.apache.kafka.common.security.plain.PlainLoginModule required;");
            secured.setSslTruststoreLocation("/etc/kafka/truststore.jks");
            secured.setAdditionalProperties(Map.of("basic.auth.credentials.source", "USER_INFO"));
            KafkaComponent kafka = new KafkaComponent();
            kafka.setConfiguration(secured);
            camel.addComponent("kafka", kafka);
            KafkaEndpointProducer producer = new KafkaEndpointProducerRemoteImpl("g", "broker:9093", "https://registry");

            for (String uri : new String[]{producer.writeEndpoint("t").getUri(), producer.readEndpoint("t").getUri(),
                    producer.writeWatermarkEndpoint("t").getUri()}) {
                KafkaConfiguration config = camel.getEndpoint(uri, KafkaEndpoint.class).getConfiguration();

                assertThat(config.getSecurityProtocol()).as(uri).isEqualTo("SASL_SSL");
                assertThat(config.getSaslMechanism()).isEqualTo("PLAIN");
                assertThat(config.getSaslJaasConfig()).startsWith("org.apache.kafka.common.security.plain");
                assertThat(config.getSslTruststoreLocation()).isEqualTo("/etc/kafka/truststore.jks");
                assertThat(config.getAdditionalProperties()).containsEntry("basic.auth.credentials.source", "USER_INFO");
                assertThat(config.getBrokers()).isEqualTo("broker:9093");
            }
        }
    }
}
