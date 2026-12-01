package com.eadx.salesforce.adapter.routes.base;

import com.eadx.salesforce.adapter.salesforce.SOQLQueryGenerator;
import com.eadx.salesforce.adapter.salesforce.SalesforceQueryProperties;

import com.eadx.avro.sf.Account;
import com.eadx.salesforce.kafka.camel.KafkaEndpointProducerTestImpl;
import com.eadx.salesforce.kafka.watermark.WatermarkStore;
import com.eadx.salesforce.common.json.JacksonConfig;
import com.eadx.salesforce.common.error.AdapterRuntimeException;
import org.apache.avro.AvroRuntimeException;
import org.apache.avro.specific.SpecificRecordBase;
import org.apache.camel.Exchange;
import org.apache.camel.component.kafka.KafkaConstants;
import org.apache.camel.impl.DefaultCamelContext;
import org.apache.camel.model.ModelCamelContext;
import org.apache.camel.model.rest.RestDefinition;
import org.apache.camel.spi.RestConfiguration;
import org.apache.camel.support.DefaultExchange;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

import java.net.ServerSocket;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;

import org.apache.camel.builder.AdviceWith;
import org.apache.camel.component.mock.MockEndpoint;
import org.apache.camel.component.salesforce.SalesforceComponent;

import static com.eadx.salesforce.adapter.util.RouteUtils.INITIAL_LOAD_ROUTE_ID;
import static org.apache.camel.builder.Builder.constant;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.tuple;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/**
 * Parts of {@link QueryApiRouteBuilder} that are not observable through the routes in
 * {@code QueryApiRouteTest}: the REST trigger endpoints (and their basic auth) and the Kafka key preparation.
 */
class QueryApiRouteBuilderTest {

    private final ModelCamelContext camel = new DefaultCamelContext();
    private final QueryApiRouteBuilder builder = new QueryApiRouteBuilder(
            new JacksonConfig().defaultObjectMapper(),
            mock(WatermarkStore.class),
            new KafkaEndpointProducerTestImpl("test", "localhost:1", "mock://registry"), "salesforce.watermarks",
            new RestBasicAuth("api", "secret"),
            new SOQLQueryGenerator(new SalesforceQueryProperties()),
            java.util.List.of(com.eadx.salesforce.adapter.testsupport.TestRouteBuilderContext.account()));

    @AfterEach
    void tearDown() throws Exception {
        camel.close();
    }

    @Test
    void exposesTriggerEndpointsOnNettyHttpPort8088UnderApi() throws Exception {
        camel.addRoutes(builder); // the context is not started, so no HTTP server is opened

        RestConfiguration rest = camel.getRestConfiguration();
        assertThat(rest.getComponent()).isEqualTo("netty-http");
        assertThat(rest.getContextPath()).isEqualTo("/api");
        assertThat(rest.getPort()).isEqualTo(8088);
        assertThat(camel.getRestDefinitions())
                .extracting(RestDefinition::getPath, r -> r.getVerbs().get(0).asVerb(), r -> r.getVerbs().get(0).getTo().getUri())
                .containsExactly(
                        tuple("/trigger-flow/{sobject}/{salesforceId}", "get", "direct://restTriggerFlow"),
                        tuple("/trigger-initial-flow", "get", "direct://restTriggerInitialFlow"),
                        tuple("/trigger-initial-flow/{sobject}", "get", "direct://restTriggerInitialFlow"));
    }

    @Test
    void restEndpointsRequireBasicAuthAndDoNotPassTheCredentialsOn() throws Exception {
        SalesforceComponent salesforce = new SalesforceComponent(); // never logs in: no Salesforce call is made
        salesforce.setLoginUrl("https://login.invalid");
        salesforce.setClientId("test");
        salesforce.setClientSecret("test");
        salesforce.setLazyLogin(true);
        camel.addComponent("salesforce", salesforce);
        camel.addRoutes(builder);
        int port = freePort();
        camel.getRestConfiguration().setPort(port);
        AdviceWith.adviceWith(camel, INITIAL_LOAD_ROUTE_ID,
                a -> a.weaveAddFirst().to("mock:initialLoad").setBody(constant("started")).stop());
        camel.start();
        MockEndpoint initialLoad = camel.getEndpoint("mock:initialLoad", MockEndpoint.class);
        URI uri = URI.create("http://localhost:" + port + "/api/trigger-initial-flow");

        HttpResponse<String> anonymous = get(uri, null);
        HttpResponse<String> wrongPassword = get(uri, RestBasicAuthTest.basic("api:wrong"));

        assertThat(anonymous.statusCode()).isEqualTo(401);
        assertThat(anonymous.headers().firstValue("WWW-Authenticate")).hasValue("Basic realm=\"salesforce-adapter\"");
        assertThat(wrongPassword.statusCode()).isEqualTo(401);
        assertThat(initialLoad.getReceivedCounter()).isZero();

        initialLoad.expectedMessageCount(1);
        HttpResponse<String> authorized = get(uri, RestBasicAuthTest.basic("api:secret"));

        assertThat(authorized.statusCode()).isEqualTo(202);
        initialLoad.assertIsSatisfied(); // the load runs in the background
        assertThat(initialLoad.getExchanges().get(0).getIn().getHeaders()).doesNotContainKey("Authorization");
    }

    private static HttpResponse<String> get(URI uri, String authorization) throws Exception {
        HttpRequest.Builder request = HttpRequest.newBuilder(uri).timeout(Duration.ofSeconds(10)).GET();
        if (authorization != null) {
            request.header("Authorization", authorization);
        }
        return HttpClient.newHttpClient().send(request.build(), HttpResponse.BodyHandlers.ofString());
    }

    private static int freePort() throws Exception {
        try (ServerSocket socket = new ServerSocket(0)) {
            return socket.getLocalPort();
        }
    }

    @Test
    void avroRecordIdBecomesTheKafkaKey() {
        Exchange exchange = new DefaultExchange(camel);
        exchange.getIn().setBody(Account.newBuilder().setId("001A").build());

        builder.prepareForKafka(exchange);

        assertThat(exchange.getIn().getHeader(KafkaConstants.KEY)).isEqualTo("001A");
        assertThat(exchange.getException()).isNull();
    }

    @Test
    void nonAvroBodyIsSentWithoutAKafkaKey() {
        Exchange exchange = new DefaultExchange(camel);
        exchange.getIn().setBody("not an avro record");

        builder.prepareForKafka(exchange);

        assertThat(exchange.getIn().getHeader(KafkaConstants.KEY)).isNull();
        assertThat(exchange.getException()).isNull();
    }

    @Test
    void avroRecordWithoutIdFieldFailsTheExchange() {
        SpecificRecordBase recordWithoutId = mock(SpecificRecordBase.class);
        when(recordWithoutId.get("Id")).thenThrow(new AvroRuntimeException("Not a valid schema field: Id"));
        Exchange exchange = new DefaultExchange(camel);
        exchange.getIn().setBody(recordWithoutId);

        builder.prepareForKafka(exchange);

        assertThat(exchange.getException())
                .isInstanceOf(AdapterRuntimeException.class)
                .hasMessage("Error preparing object for Kafka")
                .hasCauseInstanceOf(AvroRuntimeException.class);
    }
}
