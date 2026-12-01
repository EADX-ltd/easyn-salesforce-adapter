package com.eadx.salesforce.app.extractor;

import com.eadx.salesforce.kafka.camel.KafkaEndpointProducer;
import com.eadx.salesforce.kafka.camel.KafkaEndpointProducerTestImpl;
import com.eadx.salesforce.kafka.streams.StateStoreListener;
import com.eadx.salesforce.kafka.watermark.WatermarkController;
import com.eadx.salesforce.kafka.watermark.WatermarkStore;
import org.apache.camel.CamelContext;
import org.apache.camel.component.salesforce.SalesforceComponent;
import org.apache.camel.spring.boot.CamelContextConfiguration;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.ApplicationListener;
import org.springframework.context.ConfigurableApplicationContext;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.kafka.config.StreamsBuilderFactoryBean;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Starts the real extractor application through {@code main}, with its real property files, but without
 * Salesforce or a broker: the Salesforce component logs in lazily, Camel routes and Kafka Streams are not
 * auto-started (so there is no Salesforce call and no REST trigger port) and the web server uses a random port.
 */
class SfExtractorApplicationTest {

    /** Required settings with test values, plus the switches that keep the test off the network. */
    private static final String[] ARGS = {
            "--server.port=0",
            "--BASIC_AUTH_USERNAME=test-user",
            "--BASIC_AUTH_PASSWORD=test-password",
            "--SF_CLIENT_ID=test-client",
            "--SF_CLIENT_SECRET=test-secret",
            "--SF_LOGIN_URL=https://login.invalid",
            "--KAFKA_ORIGIN=test",
            "--spring.main.sources=" + LazySalesforceLogin.class.getName(),
            "--camel.springboot.auto-startup=false",
            // Camel starts the Kafka producers of the (stopped) routes with the context; create them on first use
            "--camel.component.kafka.lazy-start-producer=true",
            "--camel.springboot.main-run-controller=false",
            "--spring.kafka.streams.auto-startup=false",
            "--context.listener.classes=" + CaptureContext.class.getName()};

    private static volatile ConfigurableApplicationContext started;

    @AfterEach
    void closeContext() {
        if (started != null) {
            started.close();
            started = null;
        }
    }

    @Test
    void mainStartsTheExtractorWithCamelAndTheWatermarkStore() {
        SfExtractorApplication.main(ARGS);

        assertThat(started).as("application context").isNotNull();
        assertThat(started.isActive()).isTrue();
        assertThat(started.getBean(CamelContext.class).getRoutes()).isNotEmpty();
        assertThat(started.getBean(KafkaEndpointProducer.class)).isInstanceOf(KafkaEndpointProducerTestImpl.class);
        assertThat(started.getBeanNamesForType(WatermarkStore.class)).hasSize(1);
        assertThat(started.getBeanNamesForType(WatermarkController.class)).hasSize(1);
        assertThat(started.getBeanNamesForType(StateStoreListener.class)).hasSize(1);
        assertThat(started.getBean(StreamsBuilderFactoryBean.class).isRunning()).isFalse();
    }

    /**
     * Added via {@code spring.main.sources}. Without it the Salesforce component logs in when the CamelContext
     * starts (even with route auto-startup off). The starter's {@code camel.component.salesforce.lazy-login}
     * cannot be used: salesforce.properties disables the starter configuration
     * ({@code camel.component.salesforce.enabled=false}) because it fails to bind.
     */
    @Configuration(proxyBeanMethods = false)
    public static class LazySalesforceLogin {
        @Bean
        CamelContextConfiguration lazySalesforceLogin() {
            return new CamelContextConfiguration() {
                @Override
                public void beforeApplicationStart(CamelContext camelContext) {
                    camelContext.getComponent("salesforce", SalesforceComponent.class).setLazyLogin(true);
                }

                @Override
                public void afterApplicationStart(CamelContext camelContext) {
                }
            };
        }
    }

    /** Registered via {@code context.listener.classes}; keeps the context that {@code main} does not return. */
    public static class CaptureContext implements ApplicationListener<ApplicationReadyEvent> {
        @Override
        public void onApplicationEvent(ApplicationReadyEvent event) {
            started = event.getApplicationContext();
        }
    }
}
