package com.eadx.salesforce.adapter.routes.base;

import ch.qos.logback.classic.Level;
import com.eadx.salesforce.adapter.exceptions.QueryProcessException;
import com.eadx.salesforce.adapter.testsupport.LogCapture;
import com.eadx.salesforce.adapter.testsupport.TestRouteBuilderContext;
import org.apache.camel.Exchange;
import org.apache.camel.RoutesBuilder;
import org.apache.camel.component.kafka.KafkaConstants;
import org.apache.camel.test.junit5.CamelTestSupport;
import org.junit.jupiter.api.Test;

import java.util.List;

import static com.eadx.salesforce.adapter.util.RouteUtils.QUERY_JOB_ID;
import static com.eadx.salesforce.adapter.util.RouteUtils.ROUTE_BUILDER_CONTEXT;
import static org.assertj.core.api.Assertions.assertThat;

/**
 * The shared error handling of the Bulk API routes: any exception is handled (the exchange completes
 * without an exception) and logged as FINAL_FAILURE, keyed by the record id, else the job id, else UNKNOWN.
 */
class BaseRouteBuilderTest extends CamelTestSupport {

    @Override
    protected RoutesBuilder createRouteBuilder() {
        return new FailingRouteBuilder();
    }

    @Test
    void failureIsHandledAndLoggedWithTheRecordIdAsKey() {
        List<String> errors = sendFailingExchange("001A", "750JOB");

        assertThat(errors).singleElement().asString()
                .contains("PKEY: 001A", "STATE: FINAL_FAILURE", "TYPE: Account",
                        "Critical exception: " + QueryProcessException.class.getName() + ": boom");
    }

    @Test
    void failureWithoutRecordIdIsLoggedWithTheJobIdAsKey() {
        List<String> errors = sendFailingExchange(null, "750JOB");

        assertThat(errors).singleElement().asString().contains("PKEY: 750JOB");
    }

    @Test
    void failureWithoutAnyIdIsLoggedAsUnknown() {
        List<String> errors = sendFailingExchange(null, null);

        assertThat(errors).singleElement().asString().contains("PKEY: UNKNOWN");
    }

    @Test
    void failureWithoutRouteContextIsLoggedWithUnknownType() {
        List<String> errors = sendFailingExchange("001A", null, null);

        assertThat(errors).singleElement().asString().contains("PKEY: 001A", "STATE: FINAL_FAILURE", "TYPE: UNKNOWN");
    }

    private List<String> sendFailingExchange(String recordId, String jobId) {
        return sendFailingExchange(recordId, jobId, TestRouteBuilderContext.account());
    }

    private List<String> sendFailingExchange(String recordId, String jobId, RouteBuilderContext context) {
        try (LogCapture logs = LogCapture.of(FailingRouteBuilder.class)) {
            Exchange result = template.send("direct:fail", exchange -> {
                exchange.setProperty(ROUTE_BUILDER_CONTEXT, context);
                exchange.getIn().setHeader(KafkaConstants.KEY, recordId);
                exchange.getIn().setHeader(QUERY_JOB_ID, jobId);
            });

            assertThat(result.getException()).as("handled by onException(Exception)").isNull();
            return logs.messages(Level.ERROR);
        }
    }

    static class FailingRouteBuilder extends BaseRouteBuilder {
        @Override
        public void configure() throws Exception {
            super.configure();
            from("direct:fail").throwException(new QueryProcessException("boom"));
        }
    }
}
