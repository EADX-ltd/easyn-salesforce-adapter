package com.eadx.salesforce.kafka.watermark;

import org.apache.kafka.clients.producer.ProducerConfig;
import org.apache.kafka.common.serialization.LongSerializer;
import org.apache.kafka.common.serialization.StringSerializer;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.core.ResolvableType;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.kafka.core.ProducerFactory;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.entry;

class WatermarkKafkaProducerConfigTest {

    private final ApplicationContextRunner runner = new ApplicationContextRunner()
            .withUserConfiguration(WatermarkKafkaProducerConfig.class)
            .withPropertyValues("kafka.bootstrap.servers=broker:9092");

    @Test
    void producerFactoryWritesStringKeysAndLongValuesToTheConfiguredBrokers() {
        runner.run(context -> {
            ProducerFactory<?, ?> factory = context.getBean("watermarkProducerFactory", ProducerFactory.class);

            assertThat(factory.getConfigurationProperties()).containsOnly(
                    entry(ProducerConfig.BOOTSTRAP_SERVERS_CONFIG, "broker:9092"),
                    entry(ProducerConfig.KEY_SERIALIZER_CLASS_CONFIG, StringSerializer.class),
                    entry(ProducerConfig.VALUE_SERIALIZER_CLASS_CONFIG, LongSerializer.class));
        });
    }

    @Test
    void templateUsesTheWatermarkProducerFactory() {
        runner.run(context -> {
            KafkaTemplate<?, ?> template = context.getBean("watermarkKafkaTemplate", KafkaTemplate.class);

            assertThat(template.getProducerFactory()).isSameAs(context.getBean("watermarkProducerFactory"));
            assertThat(context.getBeanNamesForType(
                    ResolvableType.forClassWithGenerics(KafkaTemplate.class, String.class, Long.class)))
                    .containsExactly("watermarkKafkaTemplate");
        });
    }
}
