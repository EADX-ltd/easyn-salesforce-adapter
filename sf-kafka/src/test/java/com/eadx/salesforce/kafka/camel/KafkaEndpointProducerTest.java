package com.eadx.salesforce.kafka.camel;

import org.apache.camel.util.URISupport;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;

import java.net.URLDecoder;
import java.nio.charset.StandardCharsets;
import java.util.HashMap;
import java.util.Map;
import java.util.stream.Stream;

import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.params.provider.Arguments.arguments;

/**
 * Pins the Camel Kafka endpoint URIs each {@link KafkaEndpointProducer} implementation builds: where it connects
 * (brokers, schema registry, consumer group) and which (de)serializers it uses.
 */
class KafkaEndpointProducerTest {

    private static final String TOPIC = "account.raw.v1";

    static Stream<Arguments> producers() {
        return Stream.of(
                arguments(new KafkaEndpointProducerDockerImpl("docker-group"),
                        "kafka:9092", "http://schema-registry:8081", "docker-group"),
                arguments(new KafkaEndpointProducerLocalImpl("local-group"),
                        "localhost:9092", "http://localhost:8081", "local-group"),
                arguments(new KafkaEndpointProducerRemoteImpl("remote-group", "broker:9093", "http://registry:8085"),
                        "broker:9093", "http://registry:8085", "remote-group"),
                arguments(new KafkaEndpointProducerTestImpl("test-group", "test-broker:1", "mock://registry"),
                        "test-broker:1", "mock://registry", "test-group"));
    }

    @ParameterizedTest
    @MethodSource("producers")
    void readEndpointConsumesSpecificAvroWithStringKeys(KafkaEndpointProducer producer, String brokers,
                                                        String registry, String groupId) throws Exception {
        String uri = producer.readEndpoint(TOPIC).getUri();

        assertThat(uri).startsWith("kafka://" + TOPIC);
        assertThat(query(uri)).containsExactlyInAnyOrderEntriesOf(Map.of(
                "brokers", brokers,
                "groupId", groupId,
                "schemaRegistryURL", registry,
                "specificAvroReader", "true",
                "keyDeserializer", "org.apache.kafka.common.serialization.StringDeserializer",
                "valueDeserializer", "io.confluent.kafka.serializers.KafkaAvroDeserializer"));
    }

    @ParameterizedTest
    @MethodSource("producers")
    void writeEndpointProducesAvroWithStringKeys(KafkaEndpointProducer producer, String brokers,
                                                 String registry, String groupId) throws Exception {
        String uri = producer.writeEndpoint(TOPIC).getUri();

        assertThat(uri).startsWith("kafka://" + TOPIC);
        assertThat(query(uri)).containsExactlyInAnyOrderEntriesOf(Map.of(
                "brokers", brokers,
                "schemaRegistryURL", registry,
                "keySerializer", "org.apache.kafka.common.serialization.StringSerializer",
                "valueSerializer", "io.confluent.kafka.serializers.KafkaAvroSerializer"));
    }

    @ParameterizedTest
    @MethodSource("producers")
    void writeWatermarkEndpointProducesLongValuesWithStringKeys(KafkaEndpointProducer producer, String brokers,
                                                               String registry, String groupId) throws Exception {
        String uri = producer.writeWatermarkEndpoint("salesforce.watermarks").getUri();

        assertThat(uri).startsWith("kafka://salesforce.watermarks");
        assertThat(query(uri)).containsExactlyInAnyOrderEntriesOf(Map.of(
                "brokers", brokers,
                "schemaRegistryURL", registry,
                "keySerializer", "org.apache.kafka.common.serialization.StringSerializer",
                "valueSerializer", "org.apache.kafka.common.serialization.LongSerializer"));
    }

    /** Endpoint options, URL-decoded. */
    private static Map<String, String> query(String uri) throws Exception {
        Map<String, String> options = new HashMap<>();
        URISupport.parseQuery(URISupport.extractQuery(uri))
                .forEach((name, value) -> options.put(name, URLDecoder.decode(value.toString(), StandardCharsets.UTF_8)));
        return options;
    }
}
