package com.eadx.salesforce.adapter.routes.processor;

import ch.qos.logback.classic.Level;
import com.eadx.salesforce.adapter.testsupport.LogCapture;
import com.eadx.salesforce.adapter.testsupport.TestRouteBuilderContext;
import org.apache.camel.Exchange;
import org.apache.camel.Message;
import org.apache.camel.impl.DefaultCamelContext;
import org.apache.camel.support.DefaultExchange;
import org.junit.jupiter.api.Test;

import java.util.Map;

import static com.eadx.salesforce.adapter.util.RouteUtils.QUERY_JOB_ID;
import static com.eadx.salesforce.adapter.util.RouteUtils.ROUTE_BUILDER_CONTEXT;
import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/** Logs the record count of a Bulk API result page and, when enabled, every message header. */
class SFLogProcessorTest {

    private final SFLogProcessor processor = new SFLogProcessor();
    private final Exchange exchange = new DefaultExchange(new DefaultCamelContext());

    @Test
    void logsTheNumberOfRecordsReportedBySalesforce() throws Exception {
        exchange.setProperty(ROUTE_BUILDER_CONTEXT, TestRouteBuilderContext.account());
        exchange.getIn().setHeader(QUERY_JOB_ID, "750JOB");
        exchange.getIn().setHeader("Sforce-NumberOfRecords", "42");

        try (LogCapture logs = LogCapture.of(SFLogProcessor.class)) {
            processor.process(exchange);

            assertThat(logs.messages(Level.INFO)).singleElement().asString()
                    .contains("PKEY: 750JOB", "Number of records received: 42", "OBJECT_TYPE: Account");
        }
    }

    @Test
    void logsNothingWhenTheRecordCountHeaderIsMissing() throws Exception {
        try (LogCapture logs = LogCapture.of(SFLogProcessor.class)) {
            processor.process(exchange);

            assertThat(logs.messages()).isEmpty();
        }
    }

    @Test
    void logsEveryHeaderAsJsonWhenHeaderLoggingIsEnabled() throws Exception {
        processor.logHeaders = true;
        exchange.getIn().setHeader("count", 3);
        exchange.getIn().setHeader("name", "x");

        try (LogCapture logs = LogCapture.of(SFLogProcessor.class)) {
            processor.process(exchange);

            assertThat(logs.messages(Level.INFO)).containsExactlyInAnyOrder(
                    "Header: count value: 3",
                    "Header: name value: \"x\"");
        }
    }

    @Test
    void headerThatCannotBeSerializedIsReportedAndSkipped() throws Exception {
        processor.logHeaders = true;
        exchange.getIn().setHeader("opaque", new Object());

        try (LogCapture logs = LogCapture.of(SFLogProcessor.class)) {
            processor.process(exchange);

            assertThat(logs.messages(Level.WARN)).singleElement().asString()
                    .startsWith("Failed to serialize header value for key opaque");
        }
    }

    @Test
    void messageWithoutHeaderMapIsToleratedWhenHeaderLoggingIsEnabled() throws Exception {
        // Camel's own messages always have a header map; this pins the defensive null check.
        processor.logHeaders = true;
        Exchange mockExchange = mock(Exchange.class);
        Message message = mock(Message.class);
        when(mockExchange.getIn()).thenReturn(message);
        when(message.getHeaders()).thenReturn(null, Map.of());

        try (LogCapture logs = LogCapture.of(SFLogProcessor.class)) {
            processor.process(mockExchange);

            assertThat(logs.messages()).isEmpty();
        }
    }
}
