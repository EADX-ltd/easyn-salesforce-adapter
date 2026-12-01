package com.eadx.salesforce.adapter.routes.processor;

import org.apache.camel.Exchange;
import org.springframework.stereotype.Component;

import java.util.concurrent.atomic.AtomicLong;

import static com.eadx.salesforce.adapter.util.AdapterConstants.FETCHED_COUNT;

/**
 * Counts the records sent to Kafka in the exchange property {@code fetchedCount}. The property is always an
 * {@link AtomicLong}, for the query routes, the Bulk routes and the generated routes alike; read it with
 * {@link #current(Exchange)}.
 */
@Component
public class IncrementFetchedCounter implements org.apache.camel.Processor {

    @Override
    public void process(Exchange exchange) {
        add(exchange, 1);
    }

    /** Adds {@code delta} to the count, creating it when missing, and returns the new count. */
    public static long add(Exchange exchange, long delta) {
        AtomicLong count = exchange.getProperty(FETCHED_COUNT, AtomicLong.class);
        if (count == null) {
            count = new AtomicLong();
            exchange.setProperty(FETCHED_COUNT, count);
        }
        return count.addAndGet(delta);
    }

    /** The current count; 0 when nothing was counted yet. */
    public static long current(Exchange exchange) {
        Number count = exchange.getProperty(FETCHED_COUNT, Number.class);
        return count == null ? 0L : count.longValue();
    }
}
