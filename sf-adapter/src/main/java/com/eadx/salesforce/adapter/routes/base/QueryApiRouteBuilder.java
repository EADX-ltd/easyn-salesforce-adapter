package com.eadx.salesforce.adapter.routes.base;

import com.eadx.salesforce.kafka.camel.KafkaEndpointProducer;
import com.eadx.salesforce.kafka.watermark.WatermarkStore;
import com.eadx.salesforce.adapter.salesforce.SOQLQueryGenerator;
import com.eadx.salesforce.common.error.AdapterRuntimeException;
import com.eadx.salesforce.common.logging.FlowLogFormatter;
import com.eadx.salesforce.common.logging.FlowInterface;
import com.eadx.salesforce.common.logging.State;
import com.eadx.salesforce.common.logging.Step;
import com.eadx.mapper.base.AvroDtoMapper;
import com.eadx.salesforce.adapter.routes.processor.IncrementFetchedCounter;
import org.apache.commons.lang3.exception.ExceptionUtils;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.apache.avro.specific.SpecificRecordBase;
import org.apache.camel.Exchange;
import org.apache.camel.LoggingLevel;
import org.apache.camel.support.builder.PredicateBuilder;
import org.apache.camel.builder.endpoint.dsl.KafkaEndpointBuilderFactory;
import org.apache.camel.component.kafka.KafkaConstants;
import org.apache.camel.component.salesforce.api.dto.AbstractDescribedSObjectBase;
import org.apache.camel.model.dataformat.JsonLibrary;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.TreeMap;
import java.util.concurrent.atomic.AtomicLong;

import static com.eadx.salesforce.kafka.watermark.WatermarkConstants.INITIAL_WATERMARK;
import static com.eadx.salesforce.adapter.util.AdapterConstants.FETCHED_COUNT;
import static com.eadx.salesforce.adapter.util.RouteUtils.BULK_QUERY_ROUTE;
import static com.eadx.salesforce.adapter.util.RouteUtils.HAS_NEXT_RECORDS_URL_PROPERTY;
import static com.eadx.salesforce.adapter.util.RouteUtils.INITIAL_LOAD_ROUTE_ID;
import static com.eadx.salesforce.adapter.util.RouteUtils.IS_NEXT_RECORDS_URL_PROPERTY;
import static com.eadx.salesforce.adapter.util.RouteUtils.IS_SINGLE_QUERY_HEADER;
import static com.eadx.salesforce.adapter.util.RouteUtils.NEXT_RECORDS_URL;
import static com.eadx.salesforce.adapter.util.RouteUtils.QUERY_BY_SALESFORCE_ID;
import static com.eadx.salesforce.adapter.util.RouteUtils.QUERY_BY_SALESFORCE_ID_ROUTE_ID;
import static com.eadx.salesforce.adapter.util.RouteUtils.ROUTE_BUILDER_CONTEXT;
import static com.eadx.salesforce.adapter.util.RouteUtils.SALESFORCE_ID_HEADER;
import static com.eadx.salesforce.adapter.util.RouteUtils.SOBJECT_QUERY_HEADER;
import static com.eadx.salesforce.adapter.util.RouteUtils.WATERMARK_ROUTE;
import static com.eadx.salesforce.adapter.util.RouteUtils.WATERMARK_ROUTE_ID;
import static com.eadx.salesforce.common.json.JacksonConfig.DEFAULT_MAPPER;
import static org.apache.camel.builder.endpoint.StaticEndpointBuilders.direct;
@Component
public class QueryApiRouteBuilder extends BaseRouteBuilder{

    private static final String SALESFORCE_QUERY_ERROR = "Error processing Salesforce query response";

    // REST configuration
    protected static final String REST_COMPONENT = "netty-http";
    protected static final String REST_CONTEXT_PATH = "/api";
    protected static final int REST_PORT = 8088;
    private static final String GET_WATERMARK = "getWatermark";
    private static final String PROCESS_SALESFORCE_QUERY = "processSalesforceQuery";
    private static final String START_INITIAL_ROUTE = "startInitialRoute";

    // REST trigger routes
    static final String REST_TRIGGER_FLOW = "restTriggerFlow";
    static final String REST_TRIGGER_INITIAL_FLOW = "restTriggerInitialFlow";
    static final String INITIAL_LOAD_SOBJECTS = "initialLoadSObjects";
    /** Path parameter: the SObject API name, e.g. {@code Account}. */
    static final String SOBJECT_PARAM = "sobject";
    /** Exchange property: the {@link RouteBuilderContext}s a full load runs for, in order. */
    static final String INITIAL_LOAD_CONTEXTS = "initialLoadContexts";
    /** Exchange property: the exchange answers a REST trigger, so a failure is answered with 502 and JSON. */
    static final String REST_RESPONSE = "restResponse";
    /** Exchange property: the newest {@code SystemModstamp} (epoch millis) among the records a query has sent. */
    static final String NEWEST_SYSTEM_MODSTAMP = "newestSystemModstamp";
    private static final String SYSTEM_MODSTAMP = "SystemModstamp";
    private static final String FETCHED_RESULT = "fetchedResult";

    // Common dependencies
    protected ObjectMapper objectMapper;
    protected final WatermarkStore watermarkStore;

    private final KafkaEndpointProducer endpointProducer;
    private final String watermarkTopic;
    private final RestBasicAuth restBasicAuth;
    private final SOQLQueryGenerator soqlQueryGenerator;
    /** The SObjects the REST triggers can address, by API name. */
    private final Map<String, RouteBuilderContext> contexts;


    public QueryApiRouteBuilder(@Qualifier(DEFAULT_MAPPER) ObjectMapper objectMapper, WatermarkStore watermarkStore,
                                KafkaEndpointProducer endpointProducer,
                                @Value("${kafka.topics.watermark}") String watermarkTopic, RestBasicAuth restBasicAuth,
                                SOQLQueryGenerator soqlQueryGenerator, List<RouteBuilderContext> contexts) {
        this.objectMapper = objectMapper;
        this.watermarkStore = watermarkStore;
        this.endpointProducer = endpointProducer;
        this.watermarkTopic = watermarkTopic;
        this.restBasicAuth = restBasicAuth;
        this.soqlQueryGenerator = soqlQueryGenerator;
        this.contexts = new TreeMap<>();
        contexts.forEach(c -> this.contexts.put(c.getModelContext().getSObjectName(), c));
    }

    @Override
    public void configure() throws Exception {
        super.configure();
        configureRestEndpoints();
        configureTriggerRoutes();
        configureSourceRoutes();
        configureProcessQueryRoute();
    }

    /**
     * Configures global exception handling for the routes
     */
    protected void configureExceptionHandling() {

        onException(java.util.concurrent.TimeoutException.class)
                .maximumRedeliveries(3)
                .redeliveryDelay(10000)
                .log(LoggingLevel.ERROR, "Salesforce request timed out. Attempt #${exchangeProperty.CamelRedeliveryCounter}")
                .handled(false);

        onException(org.apache.camel.component.salesforce.api.SalesforceException.class)
                .maximumRedeliveries(5)
                .redeliveryDelay(10000) // 10s between retries
                .retryAttemptedLogLevel(LoggingLevel.WARN)
                .log(LoggingLevel.WARN,
                        "Salesforce transient error (status ${exception.statusCode}). Retrying... Attempt #${exchangeProperty.CamelRedeliveryCounter}")
                .handled(false);

        // a REST trigger request that cannot be served (see configureTriggerRoutes)
        onException(TriggerRequestException.class)
                .handled(true)
                .process(e -> {
                    TriggerRequestException rejected = e.getProperty(Exchange.EXCEPTION_CAUGHT, TriggerRequestException.class);
                    e.getIn().removeHeaders("*");
                    e.getIn().setHeader(Exchange.HTTP_RESPONSE_CODE, rejected.getStatus());
                    e.getIn().setHeader(Exchange.CONTENT_TYPE, "text/plain");
                    e.getIn().setBody(rejected.getMessage());
                });

        onException(Exception.class)
                .handled(true)
                .process(e -> {
                            Exception exception = e.getProperty(Exchange.EXCEPTION_CAUGHT, Exception.class);
                            String kafkaKey = e.getIn().getHeader(KafkaConstants.KEY, String.class);

                            Map<String, Object> errorResult = new HashMap<>();
                            errorResult.put("entity", sObjectName(e));
                            errorResult.put("status", "FAILED");
                            // 0 if it failed before any records were fetched
                            errorResult.put("fetchedCountBeforeFailure", IncrementFetchedCounter.current(e));
                            e.getIn().setBody(errorResult);
                            if (Boolean.TRUE.equals(e.getProperty(REST_RESPONSE, Boolean.class))) {
                                // handled here, so the calling REST route does not continue: answer now
                                e.getIn().removeHeaders("*");
                                e.getIn().setHeader(Exchange.HTTP_RESPONSE_CODE, 502);
                                e.getIn().setHeader(Exchange.CONTENT_TYPE, "application/json");
                                e.getIn().setBody(objectMapper.writeValueAsString(errorResult));
                            }

                            log.error(FlowLogFormatter.withDefaults()
                                    .iface(FlowInterface.SALESFORCE_ADAPTER)
                                    .step(Step.SEND_TO_KAFKA)
                                    .pkey(kafkaKey != null ? kafkaKey : "UNKNOWN")
                                    .state(State.FINAL_FAILURE)
                                    .message("Critical exception: " + ExceptionUtils.getStackTrace(exception))
                                    .toProperties()
                                    .addProperty("TYPE", sObjectName(e))
                                    .done(e));
                        }
                );


    }

    /**
     * Configures REST endpoints for triggering flows, behind HTTP basic auth ({@link RestBasicAuth}).
     * This method should be overridden by subclasses to add specific endpoints
     */
    protected void configureRestEndpoints() {
        restConfiguration()
                .component(REST_COMPONENT)
                .contextPath(REST_CONTEXT_PATH)
                .port(REST_PORT);

        // the credentials never travel further (Camel would copy the header into the Kafka record headers)
        interceptFrom("rest:*")
                .filter(PredicateBuilder.not(restBasicAuth))
                    .removeHeader(RestBasicAuth.AUTHORIZATION)
                    .setHeader(Exchange.HTTP_RESPONSE_CODE, constant(401))
                    .setHeader("WWW-Authenticate", constant("Basic realm=\"salesforce-adapter\""))
                    .setBody(constant("Unauthorized"))
                    .stop()
                .end()
                .removeHeader(RestBasicAuth.AUTHORIZATION);

        rest("/trigger-flow/{" + SOBJECT_PARAM + "}/{" + SALESFORCE_ID_HEADER + "}")
                .get()
                .to(direct(REST_TRIGGER_FLOW).getUri());

        rest("/trigger-initial-flow")
                .get()
                .to(direct(REST_TRIGGER_INITIAL_FLOW).getUri());

        rest("/trigger-initial-flow/{" + SOBJECT_PARAM + "}")
                .get()
                .to(direct(REST_TRIGGER_INITIAL_FLOW).getUri());
    }

    /**
     * The routes behind the REST triggers. They resolve the SObject from the path (the other routes expect it in
     * {@link com.eadx.salesforce.adapter.util.RouteUtils#ROUTE_BUILDER_CONTEXT}) and reject invalid input with
     * {@link TriggerRequestException} before anything reaches Salesforce.
     */
    private void configureTriggerRoutes() {
        // one record, synchronously: answers the number of records sent to Kafka (0 or 1), or 502 with the error
        // summary when Salesforce or the mapping fails
        from(direct(REST_TRIGGER_FLOW))
                .routeId(REST_TRIGGER_FLOW)
                .process(exchange -> {
                    RouteBuilderContext context = contextFor(exchange.getIn().getHeader(SOBJECT_PARAM, String.class));
                    if (!SOQLQueryGenerator.isSalesforceId(exchange.getIn().getHeader(SALESFORCE_ID_HEADER, String.class))) {
                        throw new TriggerRequestException(400, SOQLQueryGenerator.INVALID_ID_MESSAGE);
                    }
                    exchange.setProperty(ROUTE_BUILDER_CONTEXT, context);
                    exchange.setProperty(REST_RESPONSE, true);
                })
                .to(direct(QUERY_BY_SALESFORCE_ID))
                // reached only on success; a failure is answered by onException(Exception)
                .removeHeaders("*")
                .setHeader(Exchange.HTTP_RESPONSE_CODE, constant(200))
                .marshal().json(JsonLibrary.Jackson);

        // full load of one or all SObjects: runs in the background, answers 202 right away
        from(direct(REST_TRIGGER_INITIAL_FLOW))
                .routeId(REST_TRIGGER_INITIAL_FLOW)
                .process(exchange -> {
                    String sObject = exchange.getIn().getHeader(SOBJECT_PARAM, String.class);
                    List<RouteBuilderContext> selected = sObject == null
                            ? List.copyOf(contexts.values())
                            : List.of(contextFor(sObject));
                    exchange.setProperty(INITIAL_LOAD_CONTEXTS, selected);
                })
                .wireTap(direct(INITIAL_LOAD_SOBJECTS))
                .process(exchange -> {
                    List<?> selected = exchange.getProperty(INITIAL_LOAD_CONTEXTS, List.class);
                    exchange.getIn().removeHeaders("*");
                    exchange.getIn().setHeader(Exchange.HTTP_RESPONSE_CODE, 202);
                    exchange.getIn().setHeader(Exchange.CONTENT_TYPE, "text/plain");
                    exchange.getIn().setBody("Full load started for " + selected.size() + " SObject(s): "
                            + String.join(", ", sObjectNames(selected)));
                });

        // one SObject after the other, each with its own count; a failing SObject does not stop the others
        from(direct(INITIAL_LOAD_SOBJECTS))
                .routeId(INITIAL_LOAD_SOBJECTS)
                .removeHeaders("*")
                .split(exchangeProperty(INITIAL_LOAD_CONTEXTS))
                    .process(exchange -> {
                        exchange.setProperty(ROUTE_BUILDER_CONTEXT, exchange.getIn().getBody());
                        exchange.setProperty("startTime", Instant.now());
                        exchange.setProperty(FETCHED_COUNT, new AtomicLong());
                        exchange.getIn().setBody(null);
                    })
                    .to(direct(START_INITIAL_ROUTE))
                    .process(exchange -> log.info("Full load of {} finished: {}", sObjectName(exchange),
                            exchange.getIn().getBody()))
                .end();
    }

    private RouteBuilderContext contextFor(String sObject) {
        RouteBuilderContext context = sObject == null ? null : contexts.get(sObject);
        if (context == null) {
            throw new TriggerRequestException(404, "Unknown SObject. Known: " + String.join(", ", contexts.keySet()));
        }
        return context;
    }

    private static List<String> sObjectNames(List<?> contexts) {
        return contexts.stream().map(c -> ((RouteBuilderContext) c).getModelContext().getSObjectName()).toList();
    }

    private void configureSourceRoutes() {
        from("direct:getGlobalObjects")
                .to("salesforce:getGlobalObjects");

        from(direct(START_INITIAL_ROUTE))
                .routeId(INITIAL_LOAD_ROUTE_ID)
                .process(exchange -> {
                    RouteBuilderContext routeBuilderContext = (RouteBuilderContext) exchange.getProperty(ROUTE_BUILDER_CONTEXT);
                    exchange.getIn().setHeader(SOBJECT_QUERY_HEADER, soqlQueryGenerator.generateSOQLQuery(routeBuilderContext.getModelContext().getDtoClassType(),
                            routeBuilderContext.getModelContext().getSObjectName()));
                })
                .to(direct(PROCESS_SALESFORCE_QUERY))
                // reached only when every page was sent (a failure is handled by onException(Exception)). The
                // newest SystemModstamp becomes the watermark, so the next Bulk run continues after the full load
                // instead of loading everything again. A failed load writes none: its query has no ORDER BY, so
                // records not yet read may be older than the ones sent.
                .filter(exchangeProperty(NEWEST_SYSTEM_MODSTAMP).isNotNull())
                    .setProperty(FETCHED_RESULT, body())
                    .process(exchange -> exchange.getIn().setHeader(KafkaConstants.KEY, sObjectName(exchange)))
                    .setBody(exchangeProperty(NEWEST_SYSTEM_MODSTAMP))
                    .to(endpointProducer.writeWatermarkEndpoint(watermarkTopic))
                    .removeHeader(KafkaConstants.KEY)
                    .setBody(exchangeProperty(FETCHED_RESULT))
                .end();


        from(direct(WATERMARK_ROUTE))
                .routeId(WATERMARK_ROUTE_ID)
                .to(direct(GET_WATERMARK))
                .process(exchange -> {
                    OffsetDateTime watermark = exchange.getIn().getBody(OffsetDateTime.class);

                    exchange.getIn().setHeader(SOBJECT_QUERY_HEADER,
                            soqlQueryGenerator.generateSOQLQueryWithWatermark(exchange,
                                    watermark));
                })
                .to(direct(BULK_QUERY_ROUTE));

        from(direct(QUERY_BY_SALESFORCE_ID))
                .routeId(QUERY_BY_SALESFORCE_ID_ROUTE_ID)
                .process(exchange -> {
                    String salesforceId = exchange.getIn().getHeader(SALESFORCE_ID_HEADER, String.class);
                    RouteBuilderContext routeBuilderContext = (RouteBuilderContext) exchange.getProperty(ROUTE_BUILDER_CONTEXT);

                    String soqlQuery = soqlQueryGenerator.generateSOQLQueryById(routeBuilderContext.getModelContext().getDtoClassType(),
                            routeBuilderContext.getModelContext().getSObjectName(), salesforceId);
                    exchange.getIn().setHeader(SOBJECT_QUERY_HEADER, soqlQuery);
                    exchange.getIn().setHeader(IS_SINGLE_QUERY_HEADER, true); // Mark this as a direct ID lookup
                })
                .to(direct(PROCESS_SALESFORCE_QUERY));

        from(direct(GET_WATERMARK))
                .routeId("getWatermarkRoute")
                .end()
                .process(exchange -> {
                    RouteBuilderContext routeBuilderContext = (RouteBuilderContext) exchange.getProperty(ROUTE_BUILDER_CONTEXT);
                    OffsetDateTime watermarkInstant = watermarkStore.get(routeBuilderContext.getModelContext().getSObjectName())
                            .map(watermark -> Instant.ofEpochMilli(watermark).atOffset(ZoneOffset.UTC))
                            .orElse(INITIAL_WATERMARK);
                    exchange.getIn().setBody(watermarkInstant);
                    log.info(FlowLogFormatter.withDefaults()
                            .iface(FlowInterface.SALESFORCE_ADAPTER)
                            .step(Step.SEND_TO_SF)
                            .pkey(routeBuilderContext.getModelContext().getSObjectName())
                            .state(State.STARTED)
                            .message("Fetched watermark for " + routeBuilderContext.getModelContext().getSObjectName() + ": " + watermarkInstant)
                            .toProperties()
                            .addProperty("OBJECT_TYPE", routeBuilderContext.getModelContext().getSObjectName())
                            .done(exchange));
                });
    }


    /**
     * Configures the route for processing queries
     * This method must be implemented by subclasses
     */
    protected void configureProcessQueryRoute() {
        from(direct(PROCESS_SALESFORCE_QUERY))
                .routeId("ProcessSalesforceQueryRoute")
                .process(this::initializeQueryProperties)
                .loopDoWhile(exchange -> (Boolean) exchange.getProperty(HAS_NEXT_RECORDS_URL_PROPERTY))
                .choice()
                // camel-salesforce reads the query (or the next records URL) from the sObjectQuery header; it is
                // kept out of the endpoint URI, where its text would be parsed as URI options
                .when(header(IS_SINGLE_QUERY_HEADER).isEqualTo(true))
                .to("salesforce:query?rawPayload=true")
                .when(exchangeProperty(IS_NEXT_RECORDS_URL_PROPERTY))
                .to("salesforce:queryMore?rawPayload=true")
                .otherwise()
                .to("salesforce:queryAll?rawPayload=true")
                .end()
                .unmarshal().json(JsonLibrary.Jackson, Map.class)
                .process(this::processSalesforceQueryResponse)
                // Store the original size before splitting
                .process(exchange -> {
                    RouteBuilderContext routeBuilderContext = (RouteBuilderContext) exchange.getProperty(ROUTE_BUILDER_CONTEXT);
                    exchange.setProperty("OBJECT_TYPE", routeBuilderContext.getModelContext().getSObjectName());
                    exchange.setProperty("KAFKA_TOPIC", routeBuilderContext.getKafkaTopic());
                })
                // Each element is already an Avro record: processSalesforceQueryResponse maps every DTO with dtoToAvro.
                .split(body())
                .process(this::prepareForKafka)
                .process(exchange -> {
                    RouteBuilderContext routeBuilderContext = (RouteBuilderContext) exchange.getProperty(ROUTE_BUILDER_CONTEXT);
                    String kafkaTopic = routeBuilderContext.getKafkaTopic();
                    KafkaEndpointBuilderFactory.KafkaEndpointProducerBuilder kafkaEndpointProducerBuilder = endpointProducer.writeEndpoint(kafkaTopic);
                    exchange.getIn().setHeader("kafkaEndpoint", kafkaEndpointProducerBuilder);
                })
                .toD("${header.kafkaEndpoint}")
                .end()
                // Log the count of records sent to Kafka
                .process(exchange -> {
                    exchange.getIn().setBody(IncrementFetchedCounter.current(exchange));
                });
    }

    /**
     * Processes the Salesforce query response, converting records to Avro format
     * and handling pagination via nextRecordsUrl
     */
    private void processSalesforceQueryResponse(org.apache.camel.Exchange exchange) {
        try {
            Map<String, Object> responseBody = exchange.getIn().getBody(Map.class);
            List<Map<String, Object>> currentRecords = (List<Map<String, Object>>) responseBody.get("records");
            RouteBuilderContext routeBuilderContext = (RouteBuilderContext) exchange.getProperty(ROUTE_BUILDER_CONTEXT);

            // Convert records to Avro format
            List<? extends SpecificRecordBase> accountAvroList = currentRecords.stream()
                    .map(record -> objectMapper.convertValue(record, routeBuilderContext.getModelContext().getDtoClassType()))
                    .map(dto -> {
                        // Cast mapper to AvroDtoMapper and call dtoToAvro
                        @SuppressWarnings("unchecked")
                        AvroDtoMapper<SpecificRecordBase, AbstractDescribedSObjectBase> typedMapper =
                                (AvroDtoMapper<SpecificRecordBase, AbstractDescribedSObjectBase>) routeBuilderContext.getMapper();
                        return typedMapper.dtoToAvro(dto);
                    })
                    .filter(Objects::nonNull)
                    .toList();
            int dropped = currentRecords.size() - accountAvroList.size();
            if (dropped > 0) {
                log.warn(FlowLogFormatter.withDefaults()
                        .iface(FlowInterface.SALESFORCE_ADAPTER)
                        .step(Step.RECEIVE_FROM_SF)
                        .pkey(routeBuilderContext.getModelContext().getSObjectName())
                        .state(State.IN_PROGRESS)
                        .message("Skipped " + dropped + " records that the mapper turned into null")
                        .toProperties()
                        .addProperty("OBJECT_TYPE", routeBuilderContext.getModelContext().getSObjectName())
                        .done(exchange));
            }

            // Handle pagination
            handlePagination(exchange, responseBody);

            // running total of the records that will be sent
            IncrementFetchedCounter.add(exchange, accountAvroList.size());
            recordNewestSystemModstamp(exchange, accountAvroList);

            // Log the count of records fetched from Salesforce
            log.debug(FlowLogFormatter.withDefaults()
                    .iface(FlowInterface.SALESFORCE_ADAPTER)
                    .step(Step.RECEIVE_FROM_SF)
                    .pkey("${header.kafka.KEY}")
                    .state(State.STARTED)
                    .message("Fetched " + accountAvroList.size() + " records from Salesforce")
                    .toProperties()
                    .addProperty("RECORD_COUNT", String.valueOf(accountAvroList.size()))
                    .addProperty("OBJECT_TYPE", routeBuilderContext.getModelContext().getSObjectName())
                    .done(exchange));

            exchange.getIn().setBody(accountAvroList);
        } catch (Exception e) {
            exchange.setException(new AdapterRuntimeException(SALESFORCE_QUERY_ERROR, e));
        }
    }


    /** Keeps the newest {@code SystemModstamp} seen so far in {@link #NEWEST_SYSTEM_MODSTAMP}. */
    private static void recordNewestSystemModstamp(Exchange exchange, List<? extends SpecificRecordBase> records) {
        records.stream()
                .map(r -> (Instant) r.get(SYSTEM_MODSTAMP))
                .filter(Objects::nonNull)
                .map(Instant::toEpochMilli)
                .max(Long::compare)
                .ifPresent(newest -> exchange.setProperty(NEWEST_SYSTEM_MODSTAMP,
                        Math.max(newest, exchange.getProperty(NEWEST_SYSTEM_MODSTAMP, Long.MIN_VALUE, Long.class))));
    }

    /**
     * Prepares an object for sending to Kafka
     * This is a convenience method that calls the abstract prepareForKafka method
     * which must be implemented by subclasses
     */
    protected void prepareForKafka(org.apache.camel.Exchange exchange) {
        Object body = exchange.getIn().getBody();
        try {
            if (body instanceof SpecificRecordBase) {
                // Already converted, no need to do anything
                String id = (String) ((SpecificRecordBase) body).get("Id");
                exchange.getIn().setHeader(KafkaConstants.KEY, id);
            }
        } catch (
                Exception e) {
            exchange.setException(new AdapterRuntimeException("Error preparing object for Kafka", e));
        }
    }

    /**
     * Initializes properties for query pagination
     */
    protected void initializeQueryProperties(org.apache.camel.Exchange exchange) {
        exchange.setProperty(HAS_NEXT_RECORDS_URL_PROPERTY, true);
        exchange.setProperty(IS_NEXT_RECORDS_URL_PROPERTY, false);
    }

    /**
     * Handles pagination for queries by checking for nextRecordsUrl
     */
    protected void handlePagination(org.apache.camel.Exchange exchange, Map<String, Object> responseBody) {
        String nextRecordsUrl = (String) responseBody.get(NEXT_RECORDS_URL);
        if (nextRecordsUrl != null) {
            exchange.getIn().setHeader(SOBJECT_QUERY_HEADER, nextRecordsUrl);
            exchange.setProperty(IS_NEXT_RECORDS_URL_PROPERTY, true);
        } else {
            exchange.setProperty(HAS_NEXT_RECORDS_URL_PROPERTY, false);
        }
    }
}
