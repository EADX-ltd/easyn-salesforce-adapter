package com.eadx.salesforce.adapter.characterization;

import com.eadx.avro.sf.Account;
import com.eadx.salesforce.kafka.camel.KafkaEndpointProducerTestImpl;
import com.eadx.salesforce.adapter.exceptions.QueryProcessException;
import com.eadx.salesforce.adapter.routes.base.BulkQueryRouteBuilder;
import com.eadx.salesforce.adapter.routes.processor.CreateJobPostProcessor;
import com.eadx.salesforce.adapter.routes.processor.IncrementFetchedCounter;
import com.eadx.salesforce.adapter.routes.processor.SFLogProcessor;
import com.eadx.salesforce.adapter.routes.processor.TestProcessors;
import com.eadx.salesforce.adapter.routes.processor.ValidationProcessor;
import com.eadx.salesforce.adapter.testsupport.LogCapture;
import com.eadx.salesforce.adapter.testsupport.TestRouteBuilderContext;
import ch.qos.logback.classic.Level;
import com.eadx.salesforce.common.json.JacksonConfig;
import org.apache.camel.Endpoint;
import org.apache.camel.Exchange;
import org.apache.camel.RoutesBuilder;
import org.apache.camel.component.kafka.KafkaConstants;
import org.apache.camel.component.mock.MockEndpoint;
import org.apache.camel.component.salesforce.api.dto.bulkv2.JobStateEnum;
import org.apache.camel.component.salesforce.api.dto.bulkv2.OperationEnum;
import org.apache.camel.component.salesforce.api.dto.bulkv2.QueryJob;
import org.apache.camel.test.junit5.CamelTestSupport;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;
import org.springframework.test.util.ReflectionTestUtils;

import java.time.Instant;
import java.util.List;
import java.util.concurrent.atomic.AtomicLong;

import static com.eadx.salesforce.adapter.util.AdapterConstants.FETCHED_COUNT;
import static com.eadx.salesforce.adapter.util.RouteUtils.BULK_QUERY_ROUTE;
import static com.eadx.salesforce.adapter.util.RouteUtils.LIST_OF_SOBJECT_FIELD_NAMES;
import static com.eadx.salesforce.adapter.util.RouteUtils.ROUTE_BUILDER_CONTEXT;
import static com.eadx.salesforce.adapter.util.RouteUtils.SOBJECT_QUERY_HEADER;
import static org.assertj.core.api.Assertions.assertThat;

/**
 * Phase 0: pins the Bulk API 2.0 flow (create job -> status -> results CSV -> Avro -> Kafka + watermark),
 * with the three Salesforce endpoints and all Kafka endpoints mocked.
 */
@Timeout(value = 30, threadMode = Timeout.ThreadMode.SEPARATE_THREAD)
class BulkQueryRouteTest extends CamelTestSupport {

    private static final String QUERY = "SELECT Id, Name, SystemModstamp FROM Account WHERE SystemModstamp > x";
    private static final String CSV = "\"Id\",\"Name\",\"SystemModstamp\"\n"
            + "\"001A\",\"Acme\",\"2024-05-01T10:00:00.000Z\"\n"
            + "\"001B\",\"\",\"2024-05-01T11:00:00.000Z\"\n";

    private ValidationProcessor validationProcessor;

    @Override
    public String isMockEndpointsAndSkip() {
        return "kafka:*";
    }

    @Override
    protected RoutesBuilder createRouteBuilder() {
        Endpoint createJob = context.getEndpoint("mock:sfCreateJob");
        Endpoint jobResults = context.getEndpoint("mock:sfJobResults");
        Endpoint jobStatus = context.getEndpoint("mock:sfJobStatus");
        validationProcessor = new ValidationProcessor();
        BulkQueryRouteBuilder builder = new BulkQueryRouteBuilder(
                new CreateJobPostProcessor(),
                validationProcessor,
                new SFLogProcessor(),
                TestProcessors.resultDataProcessor(new JacksonConfig().defaultObjectMapper()),
                new IncrementFetchedCounter(),
                createJob, jobResults, jobStatus,
                new KafkaEndpointProducerTestImpl("phase0", "localhost:1", "mock://phase0"));
        // Spring injects ${kafka.topics.watermark}; default in runtime.properties is salesforce.watermarks
        ReflectionTestUtils.setField(builder, "watermarkTopic", "salesforce.watermarks");
        return builder;
    }

    @Test
    void bulkJobRowsAreSentToRawTopicAndEachRowWritesAWatermark() throws Exception {
        MockEndpoint createJob = getMockEndpoint("mock:sfCreateJob");
        createJob.whenAnyExchangeReceived(e -> e.getIn().setBody(job("750JOB", JobStateEnum.UPLOAD_COMPLETE)));
        MockEndpoint status = getMockEndpoint("mock:sfJobStatus");
        status.whenAnyExchangeReceived(e -> e.getIn().setBody(job("750JOB", JobStateEnum.JOB_COMPLETE)));
        MockEndpoint results = getMockEndpoint("mock:sfJobResults");
        results.whenAnyExchangeReceived(e -> e.getIn().setBody(CSV));

        AtomicLong fetched = new AtomicLong();
        template.send("direct:" + BULK_QUERY_ROUTE, exchange -> {
            exchange.getIn().setHeader(SOBJECT_QUERY_HEADER, QUERY);
            exchange.setProperty(ROUTE_BUILDER_CONTEXT, TestRouteBuilderContext.account());
            exchange.setProperty(LIST_OF_SOBJECT_FIELD_NAMES, List.of("Id", "Name", "SystemModstamp"));
            exchange.setProperty("startTime", Instant.now());
            exchange.setProperty(FETCHED_COUNT, fetched);
        });

        MockEndpoint rawTopic = kafkaMock("account.raw.v1");
        MockEndpoint watermarks = kafkaMock("salesforce.watermarks");
        assertThat(rawTopic.getReceivedCounter()).isEqualTo(2);
        assertThat(watermarks.getReceivedCounter()).isEqualTo(2);

        QueryJob created = createJob.getReceivedExchanges().get(0).getIn().getBody(QueryJob.class);
        assertThat(created.getOperation()).isEqualTo(OperationEnum.QUERY_ALL);
        assertThat(created.getQuery()).isEqualTo(QUERY);
        assertThat(status.getReceivedCounter()).isEqualTo(1);
        assertThat(results.getReceivedCounter()).as("no Sforce-Locator header -> one results page").isEqualTo(1);

        Exchange first = rawTopic.getReceivedExchanges().get(0);
        Account firstAccount = first.getIn().getBody(Account.class);
        assertThat(first.getIn().getHeader(KafkaConstants.KEY)).isEqualTo("001A");
        assertThat(firstAccount.getId()).isEqualTo("001A");
        assertThat(firstAccount.getName()).isEqualTo("Acme");
        assertThat(firstAccount.getSystemModstamp()).isEqualTo(Instant.parse("2024-05-01T10:00:00Z"));
        Account second = rawTopic.getReceivedExchanges().get(1).getIn().getBody(Account.class);
        assertThat(second.getName()).as("empty CSV cell becomes null").isNull();

        // Watermark: one message per record, key = SObject name, value = record SystemModstamp (epoch millis)
        assertThat(watermarks.getReceivedExchanges())
                .extracting(e -> e.getIn().getHeader(KafkaConstants.KEY), e -> e.getIn().getBody())
                .containsExactly(
                        org.assertj.core.groups.Tuple.tuple("Account", Instant.parse("2024-05-01T10:00:00Z").toEpochMilli()),
                        org.assertj.core.groups.Tuple.tuple("Account", Instant.parse("2024-05-01T11:00:00Z").toEpochMilli()));
        assertThat(fetched.get()).isEqualTo(2);
    }

    @Test
    void summaryIsLoggedWithoutDurationWhenStartTimeIsMissing() {
        getMockEndpoint("mock:sfCreateJob").whenAnyExchangeReceived(e -> e.getIn().setBody(job("750JOB", JobStateEnum.UPLOAD_COMPLETE)));
        getMockEndpoint("mock:sfJobStatus").whenAnyExchangeReceived(e -> e.getIn().setBody(job("750JOB", JobStateEnum.JOB_COMPLETE)));
        getMockEndpoint("mock:sfJobResults").whenAnyExchangeReceived(e -> e.getIn().setBody(CSV));

        try (LogCapture logs = LogCapture.of(BulkQueryRouteBuilder.class)) {
            Exchange result = template.send("direct:" + BULK_QUERY_ROUTE, exchange -> {
                exchange.getIn().setHeader(SOBJECT_QUERY_HEADER, QUERY);
                exchange.setProperty(ROUTE_BUILDER_CONTEXT, TestRouteBuilderContext.account());
                exchange.setProperty(LIST_OF_SOBJECT_FIELD_NAMES, List.of("Id", "Name", "SystemModstamp"));
            });

            assertThat(result.getException()).isNull();
            assertThat(logs.messages(Level.INFO)).anySatisfy(m -> assertThat(m)
                    .contains("STATE: FINAL_SUCCESS", "Account records to account.raw.v1 topic, for :unknown"));
            assertThat(logs.messages(Level.ERROR)).isEmpty();
        }
    }

    @Test
    void pollsTheJobStatusUntilTheJobCompletes() {
        ReflectionTestUtils.setField(validationProcessor, "maxShortRetry", 5);
        ReflectionTestUtils.setField(validationProcessor, "retryCallDelay", 1);
        getMockEndpoint("mock:sfCreateJob").whenAnyExchangeReceived(e -> e.getIn().setBody(job("750JOB", JobStateEnum.UPLOAD_COMPLETE)));
        MockEndpoint status = getMockEndpoint("mock:sfJobStatus");
        status.whenExchangeReceived(1, e -> e.getIn().setBody(job("750JOB", JobStateEnum.IN_PROGRESS)));
        status.whenExchangeReceived(2, e -> e.getIn().setBody(job("750JOB", JobStateEnum.IN_PROGRESS)));
        status.whenExchangeReceived(3, e -> e.getIn().setBody(job("750JOB", JobStateEnum.JOB_COMPLETE)));
        MockEndpoint results = getMockEndpoint("mock:sfJobResults");
        results.whenAnyExchangeReceived(e -> e.getIn().setBody(CSV));

        Exchange result = template.send("direct:" + BULK_QUERY_ROUTE, exchange -> {
            exchange.getIn().setHeader(SOBJECT_QUERY_HEADER, QUERY);
            exchange.setProperty(ROUTE_BUILDER_CONTEXT, TestRouteBuilderContext.account());
            exchange.setProperty(LIST_OF_SOBJECT_FIELD_NAMES, List.of("Id", "Name", "SystemModstamp"));
        });

        assertThat(result.getProperty(Exchange.EXCEPTION_CAUGHT)).isNull();
        assertThat(status.getReceivedCounter()).isEqualTo(3);
        assertThat(results.getReceivedCounter()).isEqualTo(1);
        assertThat(kafkaMock("account.raw.v1").getReceivedCounter()).isEqualTo(2);
    }

    @Test
    void followsSforceLocatorUntilNoMorePages() throws Exception {
        getMockEndpoint("mock:sfCreateJob").whenAnyExchangeReceived(e -> e.getIn().setBody(job("750JOB", JobStateEnum.UPLOAD_COMPLETE)));
        getMockEndpoint("mock:sfJobStatus").whenAnyExchangeReceived(e -> e.getIn().setBody(job("750JOB", JobStateEnum.JOB_COMPLETE)));
        MockEndpoint results = getMockEndpoint("mock:sfJobResults");
        results.whenExchangeReceived(1, e -> {
            e.getIn().setBody(CSV);
            e.getIn().setHeader("Sforce-Locator", "LOC2");
        });
        results.whenExchangeReceived(2, e -> {
            e.getIn().setBody("\"Id\",\"Name\",\"SystemModstamp\"\n\"001C\",\"Third\",\"2024-05-01T12:00:00.000Z\"\n");
            e.getIn().setHeader("Sforce-Locator", "null");
        });
        template.send("direct:" + BULK_QUERY_ROUTE, exchange -> {
            exchange.getIn().setHeader(SOBJECT_QUERY_HEADER, QUERY);
            exchange.setProperty(ROUTE_BUILDER_CONTEXT, TestRouteBuilderContext.account());
            exchange.setProperty(LIST_OF_SOBJECT_FIELD_NAMES, List.of("Id", "Name", "SystemModstamp"));
            exchange.setProperty("startTime", Instant.now());
            exchange.setProperty(FETCHED_COUNT, new AtomicLong());
        });

        assertThat(kafkaMock("account.raw.v1").getReceivedCounter()).isEqualTo(3);
        assertThat(results.getReceivedCounter()).isEqualTo(2);
        assertThat(results.getReceivedExchanges().get(1).getIn().getHeader("locator")).isEqualTo("LOC2");
    }

    @Test
    void jobThatDoesNotCompleteIsLoggedAsFailureAndNoResultsAreFetched() throws Exception {
        // max.short.retry is not injected here (0), so the first non-complete status fails the job
        getMockEndpoint("mock:sfCreateJob").whenAnyExchangeReceived(e -> e.getIn().setBody(job("750JOB", JobStateEnum.UPLOAD_COMPLETE)));
        getMockEndpoint("mock:sfJobStatus").whenAnyExchangeReceived(e -> e.getIn().setBody(job("750JOB", JobStateEnum.FAILED)));
        MockEndpoint results = getMockEndpoint("mock:sfJobResults");

        Exchange result = template.send("direct:" + BULK_QUERY_ROUTE, exchange -> {
            exchange.getIn().setHeader(SOBJECT_QUERY_HEADER, QUERY);
            exchange.setProperty(ROUTE_BUILDER_CONTEXT, TestRouteBuilderContext.account());
        });

        assertThat(result.getException()).as("handled by BaseRouteBuilder").isNull();
        assertThat(result.getProperty(Exchange.EXCEPTION_CAUGHT)).isInstanceOf(QueryProcessException.class);
        assertThat(results.getReceivedCounter()).isZero();
        assertThat(context.getEndpoints()).filteredOn(MockEndpoint.class::isInstance)
                .map(MockEndpoint.class::cast)
                .filteredOn(m -> m.getEndpointUri().contains("kafka"))
                .allSatisfy(kafka -> assertThat(kafka.getReceivedCounter()).isZero());
    }

    private MockEndpoint kafkaMock(String topic) {
        return context.getEndpoints().stream()
                .filter(MockEndpoint.class::isInstance)
                .map(MockEndpoint.class::cast)
                .filter(m -> m.getEndpointUri().contains("kafka") && m.getEndpointUri().contains(topic))
                .findFirst()
                .orElseThrow(() -> new AssertionError("No mocked kafka endpoint for " + topic + " in "
                        + context.getEndpoints().stream().map(Endpoint::getEndpointUri).toList()));
    }

    private static QueryJob job(String id, JobStateEnum state) {
        QueryJob job = new QueryJob();
        job.setId(id);
        job.setState(state);
        return job;
    }
}
