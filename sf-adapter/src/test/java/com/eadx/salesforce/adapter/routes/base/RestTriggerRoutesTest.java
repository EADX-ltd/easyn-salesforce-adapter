package com.eadx.salesforce.adapter.routes.base;

import com.eadx.context.ModelContext;
import com.eadx.salesforce.adapter.salesforce.SOQLQueryGenerator;
import com.eadx.salesforce.adapter.salesforce.SalesforceQueryProperties;
import com.eadx.salesforce.adapter.testsupport.TestRouteBuilderContext;
import com.eadx.salesforce.common.json.JacksonConfig;
import com.eadx.salesforce.kafka.camel.KafkaEndpointProducerTestImpl;
import com.eadx.salesforce.kafka.watermark.WatermarkStore;
import org.apache.camel.Exchange;
import org.apache.camel.RoutesBuilder;
import org.apache.camel.builder.AdviceWith;
import org.apache.camel.component.mock.MockEndpoint;
import org.apache.camel.test.junit5.CamelTestSupport;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;

import java.net.ServerSocket;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.util.List;

import static com.eadx.salesforce.adapter.routes.base.QueryApiRouteBuilder.REST_TRIGGER_FLOW;
import static com.eadx.salesforce.adapter.util.RouteUtils.SOBJECT_QUERY_HEADER;
import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;

/**
 * The REST triggers on port 8088 end to end, over HTTP: path to SObject, id validation, the query sent to
 * Salesforce (mocked) and the records sent to Kafka (mocked).
 */
@Timeout(value = 30, threadMode = Timeout.ThreadMode.SEPARATE_THREAD)
class RestTriggerRoutesTest extends CamelTestSupport {

    private static final String VALID_ID = "001000000000001AAA";
    private static final String ONE_RECORD = """
            {"totalSize":1,"done":true,
             "records":[{"attributes":{"type":"Account"},"Id":"001000000000001AAA","Name":"Acme"}]}""";
    private static final String NO_RECORDS = """
            {"totalSize":0,"done":true,"records":[]}""";

    private final HttpClient http = HttpClient.newHttpClient();
    private int port;

    @Override
    public boolean isUseAdviceWith() {
        return true;
    }

    @Override
    public String isMockEndpointsAndSkip() {
        return "kafka:*";
    }

    @Override
    protected RoutesBuilder createRouteBuilder() {
        return new QueryApiRouteBuilder(
                new JacksonConfig().defaultObjectMapper(),
                mock(WatermarkStore.class),
                new KafkaEndpointProducerTestImpl("rest", "localhost:1", "mock://rest"), "salesforce.watermarks",
                new RestBasicAuth("api", "secret"),
                new SOQLQueryGenerator(new SalesforceQueryProperties()),
                List.of(TestRouteBuilderContext.account(),
                        new TestRouteBuilderContext(ModelContext.EVENT, null, "event.raw.v1")));
    }

    @BeforeEach
    void startWithMockedSalesforce() throws Exception {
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
        port = freePort();
        context.getRestConfiguration().setPort(port);
        context.start();
    }

    @Test
    void triggerFlowFetchesTheRecordOfThatSObjectAndSendsItToKafka() throws Exception {
        MockEndpoint query = getMockEndpoint("mock:sfQuery");
        query.whenAnyExchangeReceived(e -> e.getIn().setBody(ONE_RECORD));

        HttpResponse<String> response = get("/api/trigger-flow/Account/" + VALID_ID);

        assertThat(response.statusCode()).isEqualTo(200);
        assertThat(response.body()).isEqualTo("1");
        assertThat(query.getReceivedExchanges()).singleElement()
                .extracting(e -> e.getIn().getHeader(SOBJECT_QUERY_HEADER, String.class)).asString()
                .endsWith(" FROM Account where Id = '" + VALID_ID + "'");
        assertThat(kafkaMessages("account.raw.v1")).isEqualTo(1);
    }

    @Test
    void triggerFlowRejectsAnythingThatIsNotASalesforceId() throws Exception {
        HttpResponse<String> injection = get("/api/trigger-flow/Account/001000000000001%27%20OR%20Id%20!%3D%20%27");
        HttpResponse<String> tooShort = get("/api/trigger-flow/Account/001C");

        assertThat(injection.statusCode()).isEqualTo(400);
        assertThat(injection.body()).isEqualTo(SOQLQueryGenerator.INVALID_ID_MESSAGE);
        assertThat(tooShort.statusCode()).isEqualTo(400);
        assertThat(getMockEndpoint("mock:sfQuery").getReceivedCounter()).isZero();
    }

    @Test
    void triggerFlowAnswers404ForAnUnknownSObject() throws Exception {
        HttpResponse<String> response = get("/api/trigger-flow/Invoice__c/" + VALID_ID);

        assertThat(response.statusCode()).isEqualTo(404);
        assertThat(response.body()).isEqualTo("Unknown SObject. Known: Account, Event");
        assertThat(getMockEndpoint("mock:sfQuery").getReceivedCounter()).isZero();
    }

    @Test
    void triggerFlowAnswers502WithTheErrorSummaryWhenSalesforceFails() throws Exception {
        getMockEndpoint("mock:sfQuery").whenAnyExchangeReceived(e -> e.getIn().setBody("{}"));

        HttpResponse<String> response = get("/api/trigger-flow/Account/" + VALID_ID);

        assertThat(response.statusCode()).isEqualTo(502);
        assertThat(response.body()).contains("\"status\":\"FAILED\"", "\"entity\":\"Account\"");
    }

    @Test
    void triggerFlowWithoutSObjectIsRejected() {
        Exchange result = template.send("direct:" + REST_TRIGGER_FLOW, e -> e.getIn().setBody(null));

        assertThat(result.getMessage().getHeader(Exchange.HTTP_RESPONSE_CODE)).isEqualTo(404);
    }

    @Test
    void initialFlowStartsAFullLoadOfEverySObjectInTheBackground() throws Exception {
        MockEndpoint queryAll = getMockEndpoint("mock:sfQueryAll");
        // the first SObject fails, the second still runs
        queryAll.whenExchangeReceived(1, e -> e.getIn().setBody("{}"));
        queryAll.whenExchangeReceived(2, e -> e.getIn().setBody(NO_RECORDS));
        queryAll.expectedMessageCount(2);

        HttpResponse<String> response = get("/api/trigger-initial-flow");

        assertThat(response.statusCode()).isEqualTo(202);
        assertThat(response.body()).isEqualTo("Full load started for 2 SObject(s): Account, Event");
        queryAll.assertIsSatisfied();
        assertThat(queryAll.getReceivedExchanges())
                .extracting(e -> e.getIn().getHeader(SOBJECT_QUERY_HEADER, String.class))
                .satisfiesExactly(
                        q -> assertThat(q).endsWith(" FROM Account"),
                        q -> assertThat(q).endsWith(" FROM Event"));
    }

    @Test
    void initialFlowForOneSObjectLoadsOnlyThatSObject() throws Exception {
        MockEndpoint queryAll = getMockEndpoint("mock:sfQueryAll");
        queryAll.whenAnyExchangeReceived(e -> e.getIn().setBody(NO_RECORDS));
        queryAll.expectedMessageCount(1);

        HttpResponse<String> response = get("/api/trigger-initial-flow/Event");

        assertThat(response.statusCode()).isEqualTo(202);
        assertThat(response.body()).isEqualTo("Full load started for 1 SObject(s): Event");
        queryAll.assertIsSatisfied();
        assertThat(queryAll.getReceivedExchanges().get(0).getIn().getHeader(SOBJECT_QUERY_HEADER, String.class))
                .endsWith(" FROM Event");
    }

    @Test
    void initialFlowAnswers404ForAnUnknownSObject() throws Exception {
        HttpResponse<String> response = get("/api/trigger-initial-flow/Invoice__c");

        assertThat(response.statusCode()).isEqualTo(404);
        assertThat(getMockEndpoint("mock:sfQueryAll").getReceivedCounter()).isZero();
    }

    private HttpResponse<String> get(String path) throws Exception {
        HttpRequest request = HttpRequest.newBuilder(URI.create("http://localhost:" + port + path))
                .timeout(Duration.ofSeconds(10))
                .header("Authorization", RestBasicAuthTest.basic("api:secret"))
                .GET()
                .build();
        return http.send(request, HttpResponse.BodyHandlers.ofString());
    }

    private int kafkaMessages(String topic) {
        return context.getEndpoints().stream()
                .filter(MockEndpoint.class::isInstance)
                .map(MockEndpoint.class::cast)
                .filter(m -> m.getEndpointUri().startsWith("mock://kafka:" + topic))
                .mapToInt(MockEndpoint::getReceivedCounter)
                .sum();
    }

    private static int freePort() throws Exception {
        try (ServerSocket socket = new ServerSocket(0)) {
            return socket.getLocalPort();
        }
    }
}
