package com.eadx.salesforce.adapter.routes.base;

import org.apache.camel.CamelContext;
import org.apache.camel.Exchange;
import org.apache.camel.Processor;
import org.apache.camel.ProducerTemplate;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

/** The scheduler that periodically starts the watermark-based load of every SObject. */
class RouteBuilderProducerTest {

    private final CamelContext camel = mock(CamelContext.class);
    private final ProducerTemplate template = mock(ProducerTemplate.class);

    @Test
    void scheduledTickTriggersTheInitAllEntitiesRouteWithAnEmptyExchange() throws Exception {
        when(camel.createProducerTemplate()).thenReturn(template);
        RouteBuilderProducer producer = new RouteBuilderProducer(camel);

        producer.callWatermarkRoute();

        ArgumentCaptor<Processor> exchangeCustomizer = ArgumentCaptor.forClass(Processor.class);
        verify(template).send(eq("direct:StartRouteInitAllEntities"), exchangeCustomizer.capture());
        Exchange exchange = mock(Exchange.class);
        exchangeCustomizer.getValue().process(exchange);
        verifyNoInteractions(exchange);
    }

    @Test
    void producerTemplateIsCreatedOnceAtConstruction() {
        when(camel.createProducerTemplate()).thenReturn(template);

        RouteBuilderProducer producer = new RouteBuilderProducer(camel);

        assertThat(producer.producerTemplate).isSameAs(template);
        verify(camel).createProducerTemplate();
        verify(template, org.mockito.Mockito.never()).send(any(String.class), any(Processor.class));
    }
}
