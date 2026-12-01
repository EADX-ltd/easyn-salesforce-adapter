package com.eadx.salesforce.kafka.camel;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;

import static org.assertj.core.api.Assertions.assertThat;

/** The {@code kafka.origin} property selects exactly one {@link KafkaEndpointProducer} implementation. */
class KafkaEndpointProducerSelectionTest {

    private final ApplicationContextRunner runner = new ApplicationContextRunner()
            .withUserConfiguration(KafkaEndpointProducerDockerImpl.class, KafkaEndpointProducerLocalImpl.class,
                    KafkaEndpointProducerRemoteImpl.class, KafkaEndpointProducerTestImpl.class)
            .withPropertyValues(
                    "application.kafka.groupId=salesforce-watermark",
                    "kafka.bootstrap.servers=broker:9092",
                    "schema.registry.url=http://registry:8081");

    @ParameterizedTest
    @CsvSource({
            "docker, com.eadx.salesforce.kafka.camel.KafkaEndpointProducerDockerImpl",
            "local,  com.eadx.salesforce.kafka.camel.KafkaEndpointProducerLocalImpl",
            "remote, com.eadx.salesforce.kafka.camel.KafkaEndpointProducerRemoteImpl",
            "test,   com.eadx.salesforce.kafka.camel.KafkaEndpointProducerTestImpl"})
    void originSelectsOneImplementation(String origin, Class<?> expected) {
        runner.withPropertyValues("kafka.origin=" + origin).run(context -> {
            assertThat(context).hasSingleBean(KafkaEndpointProducer.class);
            assertThat(context.getBean(KafkaEndpointProducer.class)).isExactlyInstanceOf(expected);
        });
    }

    @Test
    void unknownOriginLeavesNoImplementation() {
        runner.withPropertyValues("kafka.origin=remtoe")
                .run(context -> assertThat(context).doesNotHaveBean(KafkaEndpointProducer.class));
    }

    @Test
    void unknownOriginFailsTheStartWithAClearMessage() {
        runner.withUserConfiguration(KafkaOriginCheck.class)
                .withPropertyValues("kafka.origin=remtoe")
                .run(context -> assertThat(context).hasFailed().getFailure()
                        .rootCause().hasMessage("KAFKA_ORIGIN (kafka.origin) must be one of remote, local, docker, test, was 'remtoe'"));
    }

    @Test
    void originDefaultsToRemote() {
        runner.withUserConfiguration(KafkaOriginCheck.class)
                .run(context -> assertThat(context).hasNotFailed().hasSingleBean(KafkaEndpointProducerRemoteImpl.class));
    }

    @Test
    void remoteAndTestImplementationsReadTheirSettingsFromProperties() {
        runner.withPropertyValues("kafka.origin=remote").run(context -> {
            KafkaEndpointProducerRemoteImpl remote = context.getBean(KafkaEndpointProducerRemoteImpl.class);
            assertThat(remote.getGroupId()).isEqualTo("salesforce-watermark");
            assertThat(remote.getBootstrapServers()).isEqualTo("broker:9092");
            assertThat(remote.getSchemaRegistryUrl()).isEqualTo("http://registry:8081");
        });
    }

    @Test
    void testImplementationDefaultsTheGroupId() {
        new ApplicationContextRunner()
                .withUserConfiguration(KafkaEndpointProducerTestImpl.class)
                .withPropertyValues("kafka.origin=test", "kafka.bootstrap.servers=b:1", "schema.registry.url=mock://r")
                .run(context -> assertThat(context.getBean(KafkaEndpointProducerTestImpl.class).getGroupId())
                        .isEqualTo("testGroup"));
    }
}
