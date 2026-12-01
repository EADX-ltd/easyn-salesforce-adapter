package com.eadx.salesforce.adapter.routes.processor;

import org.apache.camel.Exchange;
import org.apache.camel.impl.DefaultCamelContext;
import org.apache.camel.support.DefaultExchange;
import org.junit.jupiter.api.Test;

import java.util.concurrent.atomic.AtomicLong;

import static com.eadx.salesforce.adapter.util.AdapterConstants.FETCHED_COUNT;
import static org.assertj.core.api.Assertions.assertThat;

class IncrementFetchedCounterTest {

    private final IncrementFetchedCounter counter = new IncrementFetchedCounter();
    private final Exchange exchange = new DefaultExchange(new DefaultCamelContext());

    @Test
    void incrementsTheExistingCounterInPlace() {
        AtomicLong existing = new AtomicLong(5);
        exchange.setProperty(FETCHED_COUNT, existing);

        counter.process(exchange);

        assertThat(existing.get()).isEqualTo(6);
        assertThat(exchange.getProperty(FETCHED_COUNT)).isSameAs(existing);
    }

    @Test
    void addReturnsTheNewTotal() {
        assertThat(IncrementFetchedCounter.add(exchange, 3)).isEqualTo(3);
        assertThat(IncrementFetchedCounter.add(exchange, 2)).isEqualTo(5);
        assertThat(IncrementFetchedCounter.current(exchange)).isEqualTo(5);
    }

    @Test
    void currentIsZeroBeforeAnythingWasCounted() {
        assertThat(IncrementFetchedCounter.current(exchange)).isZero();
    }

    @Test
    void startsANewCounterWhenNoneIsPresent() {
        counter.process(exchange);

        assertThat(exchange.getProperty(FETCHED_COUNT, AtomicLong.class)).hasValue(1);
    }
}
