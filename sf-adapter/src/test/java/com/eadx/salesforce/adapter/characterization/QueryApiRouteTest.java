package com.eadx.salesforce.adapter.characterization;

import com.eadx.avro.sf.Account;
import com.eadx.salesforce.kafka.camel.KafkaEndpointProducerTestImpl;
import com.eadx.salesforce.kafka.watermark.WatermarkStore;
import com.eadx.salesforce.adapter.routes.base.QueryApiRouteBuilder;
import com.eadx.salesforce.adapter.routes.base.RestBasicAuth;
import com.eadx.salesforce.adapter.salesforce.SOQLQueryGenerator;
import com.eadx.salesforce.adapter.salesforce.SalesforceQueryProperties;
import com.eadx.salesforce.adapter.testsupport.LogCapture;
import com.eadx.salesforce.common.error.AdapterRuntimeException;
import com.eadx.salesforce.adapter.testsupport.TestRouteBuilderContext;
import com.eadx.context.ModelContext;
import com.eadx.mapper.base.AvroDtoMapper;
import ch.qos.logback.classic.Level;
import com.eadx.salesforce.kafka.watermark.WatermarkConstants;
import com.eadx.salesforce.common.json.JacksonConfig;
import org.apache.camel.Endpoint;
import org.apache.camel.Exchange;
import org.apache.camel.RoutesBuilder;
import org.apache.camel.builder.AdviceWith;
import org.apache.camel.builder.RouteBuilder;
import org.apache.camel.component.kafka.KafkaConstants;
import org.apache.camel.component.mock.MockEndpoint;
import org.apache.camel.test.junit5.CamelTestSupport;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;

import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import static com.eadx.salesforce.adapter.util.RouteUtils.BULK_QUERY_ROUTE;
import static com.eadx.salesforce.adapter.util.RouteUtils.IS_SINGLE_QUERY_HEADER;
import static com.eadx.salesforce.adapter.util.RouteUtils.QUERY_BY_SALESFORCE_ID;
import static com.eadx.salesforce.adapter.util.RouteUtils.ROUTE_BUILDER_CONTEXT;
import static com.eadx.salesforce.adapter.util.RouteUtils.SALESFORCE_ID_HEADER;
import static com.eadx.salesforce.adapter.util.RouteUtils.SOBJECT_QUERY_HEADER;
import static com.eadx.salesforce.adapter.util.RouteUtils.WATERMARK_ROUTE;
import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/**
 * Phase 0: pins the Query API flow (queryAll / queryMore pagination / single query by Id) and the
 * watermark lookup that feeds the bulk route. REST endpoints (netty-http on 8088) are not started here.
 */
@Timeout(value = 30, threadMode = Timeout.ThreadMode.SEPARATE_THREAD)
class QueryApiRouteTest extends CamelTestSupport {

    private static final String PROCESS_QUERY = "direct:processSalesforceQuery";
    private static final String PAGE_1 = """
            {"totalSize":3,"done":false,"nextRecordsUrl":"/services/data/v56.0/query/01gNEXT-2000",
             "records":[{"attributes":{"type":"Account"},"Id":"001A","Name":"Acme"},
                        {"attributes":{"type":"Account"},"Id":"001B","Name":"Beta"}]}""";
    private static final String PAGE_2 = """
            {"totalSize":3,"done":true,
             "records":[{"attributes":{"type":"Account"},"Id":"001C","Name":"Gamma"}]}""";

    private final WatermarkStore watermarkStore = mock(WatermarkStore.class);

    @Override
    public boolean isUseAdviceWith() {
        return true;
    }

    @Override
    public String isMockEndpointsAndSkip() {
        return "kafka:*";
    }

    @Override
    protected RoutesBuilder[] createRouteBuilders() {
        QueryApiRouteBuilder queryApi = new QueryApiRouteBuilder(
                new JacksonConfig().defaultObjectMapper(),
                watermarkStore,
                new KafkaEndpointProducerTestImpl("phase0", "localhost:1", "mock://phase0"), "salesforce.watermarks",
                new RestBasicAuth("api", "secret"),
            new SOQLQueryGenerator(new SalesforceQueryProperties()),
            List.of(TestRouteBuilderContext.account())) {
            @Override
            protected void configureRestEndpoints() {
                // the REST paths are covered by RestTriggerRoutesTest
            }
        };
        RouteBuilder bulkStub = new RouteBuilder() {
            @Override
            public void configure() {
                from("direct:" + BULK_QUERY_ROUTE).to("mock:bulk");
            }
        };
        return new RoutesBuilder[]{queryApi, bulkStub};
    }

    @BeforeEach
    void replaceSalesforceCalls() throws Exception {
        AdviceWith.adviceWith(context, "ProcessSalesforceQueryRoute", a -> {
            a.weaveByToUri("salesforce:queryAll*").replace().to("mock:sfQueryAll");
            a.weaveByToUri("salesforce:queryMore*").replace().to("mock:sfQueryMore");
            a.weaveByToUri("salesforce:query?*").replace().to("mock:sfQuery");
        });
        var globalObjectsRoute = context.getRouteDefinitions().stream()
                .filter(r -> r.getInput().getEndpointUri().equals("direct:getGlobalObjects"))
                .findFirst()
                .orElseThrow();
        AdviceWith.adviceWith(context, globalObjectsRoute,
                a -> a.weaveByToUri("salesforce:*").replace().to("mock:sfGlobal"));
        context.start();
    }

    @Test
    void queryAllFollowsNextRecordsUrlAndSendsEveryRecordToKafka() {
        MockEndpoint queryAll = getMockEndpoint("mock:sfQueryAll");
        queryAll.whenAnyExchangeReceived(e -> e.getIn().setBody(PAGE_1));
        MockEndpoint queryMore = getMockEndpoint("mock:sfQueryMore");
        queryMore.whenAnyExchangeReceived(e -> e.getIn().setBody(PAGE_2));

        Exchange result = template.send(PROCESS_QUERY, exchange -> {
            exchange.getIn().setHeader(SOBJECT_QUERY_HEADER, "SELECT Id, Name FROM Account");
            exchange.setProperty(ROUTE_BUILDER_CONTEXT, TestRouteBuilderContext.account());
        });

        assertThat(result.getException()).isNull();
        assertThat(queryAll.getReceivedCounter()).isEqualTo(1);
        assertThat(queryMore.getReceivedCounter()).isEqualTo(1);
        assertThat(queryMore.getReceivedExchanges().get(0).getIn().getHeader(SOBJECT_QUERY_HEADER))
                .as("queryMore is called with the nextRecordsUrl in the query header")
                .isEqualTo("/services/data/v56.0/query/01gNEXT-2000");

        MockEndpoint rawTopic = kafkaMock("account.raw.v1");
        assertThat(rawTopic.getReceivedExchanges())
                .extracting(e -> e.getIn().getHeader(KafkaConstants.KEY), e -> e.getIn().getBody(Account.class).getName())
                .containsExactly(
                        org.assertj.core.groups.Tuple.tuple("001A", "Acme"),
                        org.assertj.core.groups.Tuple.tuple("001B", "Beta"),
                        org.assertj.core.groups.Tuple.tuple("001C", "Gamma"));
        assertThat(result.getMessage().getBody()).as("route returns fetched count").isEqualTo(3L);
        assertThat(kafkaEndpoints()).extracting(Endpoint::getEndpointUri)
                .as("the query route itself writes no watermark: only a successful full load does")
                .noneMatch(uri -> uri.contains("salesforce.watermarks"));
    }

    @Test
    void singleQueryUsesQueryInsteadOfQueryAll() {
        MockEndpoint query = getMockEndpoint("mock:sfQuery");
        query.whenAnyExchangeReceived(e -> e.getIn().setBody(PAGE_2));

        template.send(PROCESS_QUERY, exchange -> {
            exchange.getIn().setHeader(SOBJECT_QUERY_HEADER, "SELECT Id, Name FROM Account where Id = '001C'");
            exchange.getIn().setHeader(IS_SINGLE_QUERY_HEADER, true);
            exchange.setProperty(ROUTE_BUILDER_CONTEXT, TestRouteBuilderContext.account());
        });

        assertThat(query.getReceivedCounter()).isEqualTo(1);
        assertThat(getMockEndpoint("mock:sfQueryAll").getReceivedCounter()).isZero();
        assertThat(kafkaMock("account.raw.v1").getReceivedCounter()).isEqualTo(1);
    }

    @Test
    void missingWatermarkFallsBackToInitialWatermark() {
        when(watermarkStore.get("Account")).thenReturn(Optional.empty());

        template.send("direct:" + WATERMARK_ROUTE,
                exchange -> exchange.setProperty(ROUTE_BUILDER_CONTEXT, TestRouteBuilderContext.account()));

        String query = bulkQuery();
        assertThat(query).endsWith("WHERE SystemModstamp > " + WatermarkConstants.INITIAL_WATERMARK_STRING
                + " ORDER BY SystemModstamp ASC");
    }

    @Test
    void storedWatermarkIsUsedAsUtcIsoTimestamp() {
        when(watermarkStore.get("Account")).thenReturn(Optional.of(Instant.parse("2024-05-01T10:00:00Z").toEpochMilli()));

        template.send("direct:" + WATERMARK_ROUTE,
                exchange -> exchange.setProperty(ROUTE_BUILDER_CONTEXT, TestRouteBuilderContext.account()));

        assertThat(bulkQuery()).endsWith("WHERE SystemModstamp > 2024-05-01T10:00:00Z ORDER BY SystemModstamp ASC");
    }

    @Test
    void initialLoadQueriesAllFieldsOfTheSObjectWithQueryAll() {
        MockEndpoint queryAll = getMockEndpoint("mock:sfQueryAll");
        queryAll.whenAnyExchangeReceived(e -> e.getIn().setBody(PAGE_2));

        template.send("direct:startInitialRoute",
                exchange -> exchange.setProperty(ROUTE_BUILDER_CONTEXT, TestRouteBuilderContext.account()));

        assertThat(queryAll.getReceivedCounter()).isEqualTo(1);
        assertThat(queryAll.getReceivedExchanges().get(0).getIn().getHeader(SOBJECT_QUERY_HEADER, String.class))
                .isEqualTo(new SOQLQueryGenerator(new SalesforceQueryProperties()).generateSOQLQuery(org.apache.camel.salesforce.dto.Account.class, "Account"));
        assertThat(kafkaMock("account.raw.v1").getReceivedCounter()).isEqualTo(1);
    }

    @Test
    void initialLoadWritesTheNewestSystemModstampAsWatermark() {
        getMockEndpoint("mock:sfQueryAll").whenAnyExchangeReceived(e -> e.getIn().setBody("""
                {"totalSize":3,"done":false,"nextRecordsUrl":"/services/data/v56.0/query/01gNEXT-2000",
                 "records":[{"attributes":{"type":"Account"},"Id":"001A","SystemModstamp":"2024-05-01T10:00:00.000+0000"},
                            {"attributes":{"type":"Account"},"Id":"001B","SystemModstamp":"2024-07-01T10:00:00.000+0000"}]}"""));
        getMockEndpoint("mock:sfQueryMore").whenAnyExchangeReceived(e -> e.getIn().setBody("""
                {"totalSize":3,"done":true,
                 "records":[{"attributes":{"type":"Account"},"Id":"001C","SystemModstamp":"2024-06-01T10:00:00.000+0000"}]}"""));

        Exchange result = template.send("direct:startInitialRoute",
                exchange -> exchange.setProperty(ROUTE_BUILDER_CONTEXT, TestRouteBuilderContext.account()));

        assertThat(kafkaMock("salesforce.watermarks").getReceivedExchanges())
                .as("one watermark: the newest SystemModstamp of all pages, so the next Bulk run continues from there")
                .extracting(e -> e.getIn().getHeader(KafkaConstants.KEY), e -> e.getIn().getBody())
                .containsExactly(org.assertj.core.groups.Tuple.tuple("Account",
                        Instant.parse("2024-07-01T10:00:00Z").toEpochMilli()));
        assertThat(result.getMessage().getBody()).as("route still returns the fetched count").isEqualTo(3L);
    }

    @Test
    void initialLoadWithoutRecordsWritesNoWatermark() {
        getMockEndpoint("mock:sfQueryAll").whenAnyExchangeReceived(e -> e.getIn().setBody("{\"totalSize\":0,\"done\":true,\"records\":[]}"));

        Exchange result = template.send("direct:startInitialRoute",
                exchange -> exchange.setProperty(ROUTE_BUILDER_CONTEXT, TestRouteBuilderContext.account()));

        assertThat(result.getMessage().getBody()).isEqualTo(0L);
        assertThat(kafkaEndpoints()).isEmpty();
    }

    @Test
    void failedInitialLoadWritesNoWatermark() {
        // the full load query has no ORDER BY: after a failure, unread records may be older than the ones sent
        getMockEndpoint("mock:sfQueryAll").whenAnyExchangeReceived(e -> e.getIn().setBody("""
                {"totalSize":2,"done":false,"nextRecordsUrl":"/services/data/v56.0/query/01gNEXT-2000",
                 "records":[{"attributes":{"type":"Account"},"Id":"001A","SystemModstamp":"2024-07-01T10:00:00.000+0000"}]}"""));
        getMockEndpoint("mock:sfQueryMore").whenAnyExchangeReceived(e -> e.getIn().setBody("{\"done\":true}"));

        Exchange result = template.send("direct:startInitialRoute",
                exchange -> exchange.setProperty(ROUTE_BUILDER_CONTEXT, TestRouteBuilderContext.account()));

        assertThat(result.getMessage().getBody()).isEqualTo(
                Map.of("entity", "Account", "status", "FAILED", "fetchedCountBeforeFailure", 1L));
        assertThat(kafkaEndpoints()).extracting(Endpoint::getEndpointUri)
                .noneMatch(uri -> uri.contains("salesforce.watermarks"));
    }

    @Test
    void singleRecordQueryWritesNoWatermark() {
        // one record says nothing about the others: its SystemModstamp must not move the watermark
        getMockEndpoint("mock:sfQuery").whenAnyExchangeReceived(e -> e.getIn().setBody("""
                {"totalSize":1,"done":true,
                 "records":[{"attributes":{"type":"Account"},"Id":"001C","SystemModstamp":"2024-07-01T10:00:00.000+0000"}]}"""));

        template.send("direct:" + QUERY_BY_SALESFORCE_ID, exchange -> {
            exchange.getIn().setHeader(SALESFORCE_ID_HEADER, "001000000000001AAA");
            exchange.setProperty(ROUTE_BUILDER_CONTEXT, TestRouteBuilderContext.account());
        });

        assertThat(kafkaMock("account.raw.v1").getReceivedCounter()).isEqualTo(1);
        assertThat(kafkaEndpoints()).extracting(Endpoint::getEndpointUri)
                .noneMatch(uri -> uri.contains("salesforce.watermarks"));
    }

    @Test
    void queryBySalesforceIdRunsASingleQueryForThatRecord() {
        MockEndpoint query = getMockEndpoint("mock:sfQuery");
        query.whenAnyExchangeReceived(e -> e.getIn().setBody(PAGE_2));

        template.send("direct:" + QUERY_BY_SALESFORCE_ID, exchange -> {
            exchange.getIn().setHeader(SALESFORCE_ID_HEADER, "001000000000001AAA");
            exchange.setProperty(ROUTE_BUILDER_CONTEXT, TestRouteBuilderContext.account());
        });

        assertThat(query.getReceivedCounter()).isEqualTo(1);
        assertThat(query.getReceivedExchanges().get(0).getIn().getHeader(SOBJECT_QUERY_HEADER, String.class))
                .endsWith(" FROM Account where Id = '001000000000001AAA'");
        assertThat(getMockEndpoint("mock:sfQueryAll").getReceivedCounter()).isZero();
    }

    @Test
    void getGlobalObjectsIsForwardedToSalesforce() {
        MockEndpoint global = getMockEndpoint("mock:sfGlobal");

        template.sendBody("direct:getGlobalObjects", null);

        assertThat(global.getReceivedCounter()).isEqualTo(1);
    }

    @Test
    void responseWithoutRecordsEndsTheFlowWithAFailedResultAndZeroCount() {
        getMockEndpoint("mock:sfQueryAll").whenAnyExchangeReceived(e -> e.getIn().setBody("{\"totalSize\":0,\"done\":true}"));

        Exchange result = template.send(PROCESS_QUERY, exchange -> {
            exchange.getIn().setHeader(SOBJECT_QUERY_HEADER, "SELECT Id, Name FROM Account");
            exchange.setProperty(ROUTE_BUILDER_CONTEXT, TestRouteBuilderContext.account());
        });

        assertThat(result.getException()).as("handled by onException(Exception)").isNull();
        assertThat(result.getMessage().getBody()).isEqualTo(
                Map.of("entity", "Account", "status", "FAILED", "fetchedCountBeforeFailure", 0L));
        assertThat(kafkaEndpoints()).isEmpty();
    }

    @Test
    void failureOnALaterPageReportsTheRecordsFetchedBeforeIt() {
        getMockEndpoint("mock:sfQueryAll").whenAnyExchangeReceived(e -> e.getIn().setBody(PAGE_1));
        getMockEndpoint("mock:sfQueryMore").whenAnyExchangeReceived(e -> e.getIn().setBody("{\"done\":true}"));

        Exchange result = template.send(PROCESS_QUERY, exchange -> {
            exchange.getIn().setHeader(SOBJECT_QUERY_HEADER, "SELECT Id, Name FROM Account");
            exchange.setProperty(ROUTE_BUILDER_CONTEXT, TestRouteBuilderContext.account());
        });

        assertThat(result.getMessage().getBody()).isEqualTo(
                Map.of("entity", "Account", "status", "FAILED", "fetchedCountBeforeFailure", 2L));
        assertThat(kafkaMock("account.raw.v1").getReceivedCounter()).as("first page was already sent").isEqualTo(2);
    }

    @Test
    void failureLogContainsTheExceptionAndItsStackTrace() {
        getMockEndpoint("mock:sfQueryAll").whenAnyExchangeReceived(e -> e.getIn().setBody("{}"));

        try (LogCapture logs = LogCapture.adapter()) {
            template.send(PROCESS_QUERY, exchange -> {
                exchange.getIn().setHeader(SOBJECT_QUERY_HEADER, "SELECT Id, Name FROM Account");
                exchange.setProperty(ROUTE_BUILDER_CONTEXT, TestRouteBuilderContext.account());
            });

            assertThat(logs.messages(Level.ERROR)).singleElement().asString()
                    .contains("PKEY: UNKNOWN", "TYPE: Account",
                            "Critical exception: " + AdapterRuntimeException.class.getName() + ": Error processing Salesforce query response",
                            "Caused by: java.lang.NullPointerException", "\tat ")
                    .doesNotContain("${", "exchangeId=${exchangeId}");
        }
    }

    @Test
    void failureLogUsesTheKafkaKeyOfTheFailedRecord() {
        getMockEndpoint("mock:sfQueryAll").whenAnyExchangeReceived(e -> e.getIn().setBody("{}"));

        try (LogCapture logs = LogCapture.adapter()) {
            template.send(PROCESS_QUERY, exchange -> {
                exchange.getIn().setHeader(SOBJECT_QUERY_HEADER, "SELECT Id, Name FROM Account");
                exchange.getIn().setHeader(KafkaConstants.KEY, "001Z");
                exchange.setProperty(ROUTE_BUILDER_CONTEXT, TestRouteBuilderContext.account());
            });

            assertThat(logs.messages(Level.ERROR)).singleElement().asString().contains("PKEY: 001Z");
        }
    }

    @Test
    void recordThatTheMapperTurnsIntoNullIsSkippedAndNotCounted() {
        getMockEndpoint("mock:sfQueryAll").whenAnyExchangeReceived(e -> e.getIn().setBody(PAGE_2));
        @SuppressWarnings("unchecked")
        AvroDtoMapper<Account, org.apache.camel.salesforce.dto.Account> nullMapper = mock(AvroDtoMapper.class);
        TestRouteBuilderContext context = new TestRouteBuilderContext(ModelContext.ACCOUNT, nullMapper, TestRouteBuilderContext.ACCOUNT_RAW_TOPIC);

        try (LogCapture logs = LogCapture.adapter()) {
            Exchange result = template.send(PROCESS_QUERY, exchange -> {
                exchange.getIn().setHeader(SOBJECT_QUERY_HEADER, "SELECT Id, Name FROM Account");
                exchange.setProperty(ROUTE_BUILDER_CONTEXT, context);
            });

            assertThat(result.getException()).isNull();
            assertThat(result.getMessage().getBody()).as("only records actually sent are counted").isEqualTo(0L);
            assertThat(kafkaEndpoints()).isEmpty();
            assertThat(logs.messages(Level.WARN)).singleElement().asString()
                    .contains("Skipped 1 records that the mapper turned into null", "OBJECT_TYPE: Account");
        }
    }

    private List<MockEndpoint> kafkaEndpoints() {
        return context.getEndpoints().stream()
                .filter(MockEndpoint.class::isInstance)
                .map(MockEndpoint.class::cast)
                .filter(m -> m.getEndpointUri().contains("kafka") && m.getReceivedCounter() > 0)
                .toList();
    }

    private String bulkQuery() {
        List<Exchange> received = getMockEndpoint("mock:bulk").getReceivedExchanges();
        assertThat(received).hasSize(1);
        return received.get(0).getIn().getHeader(SOBJECT_QUERY_HEADER, String.class);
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
}
