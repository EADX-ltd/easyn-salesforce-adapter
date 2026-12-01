package com.eadx.salesforce.app.extractor;

import com.eadx.salesforce.common.web.BasicAuthRestConfig;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.context.annotation.Import;
import org.springframework.kafka.annotation.EnableKafka;
import org.springframework.kafka.annotation.EnableKafkaStreams;
import org.springframework.scheduling.annotation.EnableScheduling;

/**
 * Salesforce -> Kafka. Camel routes (REST trigger on 8088, scheduler) from sf-adapter, plus everything in
 * sf-kafka: endpoint producers, serdes, watermark writer/controller and the watermark KTable.
 * Kafka Streams runs only the watermark KTable here, under its own application.id (see extractor.properties).
 */
@SpringBootApplication(scanBasePackages = {
        "com.eadx.salesforce.adapter",
        "com.eadx.salesforce.kafka"
})
@Import({BasicAuthRestConfig.class})
@EnableKafka
@EnableKafkaStreams
@EnableScheduling
public class SfExtractorApplication {
    public static void main(String[] args) {
        SpringApplication.run(SfExtractorApplication.class, args);
    }
}
