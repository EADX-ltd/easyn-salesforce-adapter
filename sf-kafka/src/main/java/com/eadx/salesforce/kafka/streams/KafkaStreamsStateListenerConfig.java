package com.eadx.salesforce.kafka.streams;

import org.springframework.beans.factory.ObjectProvider;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.kafka.config.StreamsBuilderFactoryBeanConfigurer;

/**
 * Registers a {@link org.apache.kafka.streams.KafkaStreams.StateListener} on the app's
 * {@link org.springframework.kafka.config.StreamsBuilderFactoryBean} that forwards every state change to all
 * {@link KafkaStreamsStateListener} beans (e.g. {@link StateStoreListener}, which attaches the queryable stores).
 *
 * <p>Without it, no listener is ever called: the watermark store is never attached, {@code WatermarkStore.get} stays
 * empty, and every scheduled run starts from {@code INITIAL_WATERMARK} (a full load).
 *
 * <p>The listeners are looked up lazily on each state change, not injected, because {@link StateStoreListener}
 * itself depends on the {@code StreamsBuilderFactoryBean} this configurer customizes.
 */
@Configuration
public class KafkaStreamsStateListenerConfig {

    @Bean
    public StreamsBuilderFactoryBeanConfigurer stateListenerConfigurer(ObjectProvider<KafkaStreamsStateListener> listeners) {
        return factoryBean -> factoryBean.setStateListener((newState, oldState) ->
                listeners.orderedStream().forEach(listener -> listener.onChange(newState, oldState)));
    }
}
