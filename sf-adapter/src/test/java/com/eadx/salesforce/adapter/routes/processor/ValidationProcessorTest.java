package com.eadx.salesforce.adapter.routes.processor;

import com.eadx.salesforce.adapter.exceptions.QueryProcessException;
import com.eadx.salesforce.adapter.testsupport.TestRouteBuilderContext;
import org.apache.camel.CamelContext;
import org.apache.camel.Exchange;
import org.apache.camel.builder.RouteBuilder;
import org.apache.camel.component.mock.MockEndpoint;
import org.apache.camel.component.salesforce.api.dto.bulkv2.JobStateEnum;
import org.apache.camel.component.salesforce.api.dto.bulkv2.QueryJob;
import org.apache.camel.impl.DefaultCamelContext;
import org.apache.camel.support.DefaultExchange;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;

import static com.eadx.salesforce.adapter.util.RouteUtils.QUERY_JOB_ID;
import static com.eadx.salesforce.adapter.util.RouteUtils.ROUTE_BUILDER_CONTEXT;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * The Bulk API 2.0 job-status check: a job that is not yet {@code JobComplete} is polled on the
 * job-status endpoint (mocked here) up to {@code max.short.retry} attempts; a failed or aborted job fails at once.
 * The processor judges one response; {@link #check()} runs it in the same loop as {@code BulkQueryRouteBuilder}.
 */
class ValidationProcessorTest {

    private static final String JOB_ID = "750JOB";

    private CamelContext camel;
    private MockEndpoint jobStatus;
    private ValidationProcessor processor;
    private Exchange exchange;

    @BeforeEach
    void setUp() throws Exception {
        camel = new DefaultCamelContext();
        processor = new ValidationProcessor();
        processor.maxShortRetry = 3;
        processor.retryCallDelay = 1;
        camel.addRoutes(new RouteBuilder() {
            @Override
            public void configure() {
                from("direct:check")
                        .process(processor)
                        .loopDoWhile(exchangeProperty(ValidationProcessor.JOB_PENDING).isEqualTo(true))
                            .to("direct:poll")
                        .end();
                from("direct:poll")
                        .delay(method(processor, "getRetryCallDelay")).asyncDelayed()
                        .to("mock:jobStatus")
                        .process(processor);
            }
        });
        camel.start();
        jobStatus = camel.getEndpoint("mock:jobStatus", MockEndpoint.class);

        exchange = new DefaultExchange(camel);
        exchange.setProperty(ROUTE_BUILDER_CONTEXT, TestRouteBuilderContext.account());
        exchange.getIn().setHeader(QUERY_JOB_ID, JOB_ID);
    }

    @AfterEach
    void tearDown() throws Exception {
        camel.close();
    }

    /** Runs the check; rethrows the exception the exchange failed with. */
    private void check() throws Exception {
        Exchange result = camel.createProducerTemplate().send("direct:check", exchange);
        if (result.getException() != null) {
            throw result.getException();
        }
    }

    @Test
    void completedJobPassesThroughWithoutPolling() throws Exception {
        QueryJob complete = job(JobStateEnum.JOB_COMPLETE);
        exchange.getIn().setBody(complete);

        check();

        assertThat(exchange.getIn().getBody()).isSameAs(complete);
        assertThat(jobStatus.getReceivedCounter()).isZero();
    }

    @Test
    void incompleteJobIsPolledByJobIdUntilItCompletes() throws Exception {
        exchange.getIn().setBody(job(JobStateEnum.UPLOAD_COMPLETE));
        QueryJob complete = job(JobStateEnum.JOB_COMPLETE);
        jobStatus.whenExchangeReceived(1, e -> e.getIn().setBody(job(JobStateEnum.IN_PROGRESS)));
        jobStatus.whenExchangeReceived(2, e -> e.getIn().setBody(complete));

        check();

        assertThat(jobStatus.getReceivedCounter()).isEqualTo(2);
        assertThat(jobStatus.getReceivedExchanges())
                .extracting(e -> e.getIn().getBody())
                .containsOnly(JOB_ID);
        assertThat(exchange.getIn().getBody()).as("the completed job replaces the original body").isSameAs(complete);
    }

    @Test
    void emptyStatusResponseCountsAsAnAttemptAndPollingContinues() throws Exception {
        exchange.getIn().setBody(job(JobStateEnum.IN_PROGRESS));
        jobStatus.whenExchangeReceived(1, e -> e.getIn().setBody(null));
        jobStatus.whenExchangeReceived(2, e -> e.getIn().setBody(job(JobStateEnum.JOB_COMPLETE)));

        check();

        assertThat(jobStatus.getReceivedCounter()).isEqualTo(2);
        assertThat(exchange.getIn().getBody(QueryJob.class).getState()).isEqualTo(JobStateEnum.JOB_COMPLETE);
    }

    @Test
    void jobThatNeverCompletesFailsAfterMaxShortRetryAttempts() {
        exchange.getIn().setBody(job(JobStateEnum.IN_PROGRESS));
        jobStatus.whenAnyExchangeReceived(e -> e.getIn().setBody(job(JobStateEnum.IN_PROGRESS)));

        assertThatThrownBy(() -> check())
                .isInstanceOf(QueryProcessException.class)
                .hasMessage("JobId: 750JOB max attempts was reached.");
        // attempt 1 is the original status call made by the route; attempts 2..maxShortRetry are polls
        assertThat(jobStatus.getReceivedCounter()).isEqualTo(2);
    }

    @Test
    void maxShortRetryBelowTwoFailsWithoutPolling() {
        processor.maxShortRetry = 1;
        exchange.getIn().setBody(job(JobStateEnum.IN_PROGRESS));

        assertThatThrownBy(() -> check())
                .isInstanceOf(QueryProcessException.class)
                .hasMessageContaining("max attempts was reached");
        assertThat(jobStatus.getReceivedCounter()).isZero();
    }

    @Test
    void emptyLastStatusResponseFailsWithTheJobIdFromTheHeader() {
        exchange.getIn().setBody(job(JobStateEnum.IN_PROGRESS));
        jobStatus.whenAnyExchangeReceived(e -> e.getIn().setBody(null));

        assertThatThrownBy(() -> check())
                .isInstanceOf(QueryProcessException.class)
                .hasMessage("JobId: 750JOB max attempts was reached.");
    }

    @ParameterizedTest
    @EnumSource(value = JobStateEnum.class, names = {"FAILED", "ABORTED"})
    void failedOrAbortedJobFailsAtOnceWithoutPolling(JobStateEnum state) {
        exchange.getIn().setBody(job(state));

        assertThatThrownBy(() -> check())
                .isInstanceOf(QueryProcessException.class)
                .hasMessage("JobId: 750JOB ended in state " + state);
        assertThat(jobStatus.getReceivedCounter()).isZero();
    }

    @ParameterizedTest
    @EnumSource(value = JobStateEnum.class, names = {"FAILED", "ABORTED"})
    void jobThatFailsWhilePolledStopsPolling(JobStateEnum state) {
        processor.maxShortRetry = 5;
        exchange.getIn().setBody(job(JobStateEnum.IN_PROGRESS));
        jobStatus.whenAnyExchangeReceived(e -> e.getIn().setBody(job(state)));

        assertThatThrownBy(() -> check())
                .isInstanceOf(QueryProcessException.class)
                .hasMessage("JobId: 750JOB ended in state " + state);
        assertThat(jobStatus.getReceivedCounter()).isEqualTo(1);
    }

    @Test
    void missingJobIdHeaderFailsBeforeCallingSalesforce() {
        exchange.getIn().removeHeader(QUERY_JOB_ID);
        exchange.getIn().setBody(job(JobStateEnum.IN_PROGRESS));

        assertThatThrownBy(() -> check())
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessage("JobId must not be null");
        assertThat(jobStatus.getReceivedCounter()).isZero();
    }

    @Test
    void nullBodyFailsWithTheJobIdInTheMessage() {
        exchange.getIn().setBody(null);

        assertThatThrownBy(() -> check())
                .isInstanceOf(QueryProcessException.class)
                .hasMessage("JobId: 750JOB Body is null");
    }

    @Test
    void bodyThatIsNotAQueryJobIsLeftUntouched() throws Exception {
        exchange.getIn().setBody(42);

        check();

        assertThat(exchange.getIn().getBody()).isEqualTo(42);
        assertThat(jobStatus.getReceivedCounter()).isZero();
    }

    @Test
    void pollsWithoutRouteContext() throws Exception {
        exchange.removeProperty(ROUTE_BUILDER_CONTEXT);
        exchange.getIn().setBody(job(JobStateEnum.IN_PROGRESS));
        jobStatus.whenAnyExchangeReceived(e -> e.getIn().setBody(job(JobStateEnum.JOB_COMPLETE)));

        check();

        assertThat(exchange.getIn().getBody(QueryJob.class).getState()).isEqualTo(JobStateEnum.JOB_COMPLETE);
    }

    private static QueryJob job(JobStateEnum state) {
        QueryJob job = new QueryJob();
        job.setId(JOB_ID);
        job.setState(state);
        return job;
    }
}
