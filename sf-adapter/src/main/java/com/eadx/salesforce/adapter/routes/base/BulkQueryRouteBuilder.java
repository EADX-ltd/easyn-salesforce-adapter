package com.eadx.salesforce.adapter.routes.base;

import com.eadx.salesforce.kafka.camel.KafkaEndpointProducer;
import com.eadx.salesforce.adapter.routes.processor.CreateJobPostProcessor;
import com.eadx.salesforce.adapter.routes.processor.IncrementFetchedCounter;
import com.eadx.salesforce.adapter.routes.processor.ResultDataProcessor;
import com.eadx.salesforce.adapter.routes.processor.SFLogProcessor;
import com.eadx.salesforce.adapter.routes.processor.ValidationProcessor;
import com.eadx.salesforce.common.logging.FlowLogFormatter;
import com.eadx.salesforce.common.logging.FlowInterface;
import com.eadx.salesforce.common.logging.State;
import com.eadx.salesforce.common.logging.Step;
import lombok.extern.slf4j.Slf4j;
import org.apache.avro.specific.SpecificRecordBase;
import org.apache.camel.Endpoint;
import org.apache.camel.builder.endpoint.dsl.KafkaEndpointBuilderFactory;
import org.apache.camel.component.kafka.KafkaConstants;
import org.apache.camel.component.salesforce.api.dto.bulkv2.OperationEnum;
import org.apache.camel.component.salesforce.api.dto.bulkv2.QueryJob;
import org.apache.camel.dataformat.csv.CsvDataFormat;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import java.time.Duration;
import java.time.Instant;

import static com.eadx.salesforce.adapter.util.RouteUtils.BULK_QUERY_ROUTE;
import static com.eadx.salesforce.adapter.util.RouteUtils.ROUTE_BUILDER_CONTEXT;
import static com.eadx.salesforce.adapter.util.RouteUtils.SOBJECT_QUERY_HEADER;
import static org.apache.camel.builder.endpoint.StaticEndpointBuilders.direct;

@Component
@Slf4j
public class BulkQueryRouteBuilder extends BaseRouteBuilder {
    @Value("${kafka.topics.watermark}")
    private String watermarkTopic;
    private final CreateJobPostProcessor createJobPostProcessor;
    private final ValidationProcessor validationProcessor;
    private final SFLogProcessor logProcessor;
    private final ResultDataProcessor resultDataProcessor;
    private final IncrementFetchedCounter incrementFetchedCounter;

    @Value("${query.job.delay}")
    private long delay;
    @Value("${max.records.returned}")
    private Integer maxRecords;
    private String KAFKA_ROUTE = "kafkaRoute";


    Endpoint salesforceCreateJobEndpoint;


    Endpoint salesforceQueryJobResultsEndpoint;


    Endpoint salesforceQueryJobStatusEndpoint;

    private final KafkaEndpointProducer endpointProducer;

    static final String POLL_JOB_STATUS_ROUTE = "pollBulkJobStatus";

    @Autowired
    public BulkQueryRouteBuilder(
            CreateJobPostProcessor createJobPostProcessor,
            ValidationProcessor validationProcessor,
            SFLogProcessor logProcessor,
            ResultDataProcessor resultDataProcessor, IncrementFetchedCounter incrementFetchedCounter,
            @Qualifier("salesforceCreateJobEndpoint") Endpoint salesforceCreateJobEndpoint,
            @Qualifier("salesforceQueryJobResultsEndpoint") Endpoint salesforceQueryJobResultsEndpoint,
            @Qualifier("salesforceQueryJobStatusEndpoint") Endpoint salesforceQueryJobStatusEndpoint,
            KafkaEndpointProducer endpointProducer) {
        this.createJobPostProcessor = createJobPostProcessor;
        this.validationProcessor = validationProcessor;
        this.logProcessor = logProcessor;
        this.resultDataProcessor = resultDataProcessor;
        this.incrementFetchedCounter = incrementFetchedCounter;
        this.salesforceCreateJobEndpoint = salesforceCreateJobEndpoint;
        this.salesforceQueryJobResultsEndpoint = salesforceQueryJobResultsEndpoint;
        this.salesforceQueryJobStatusEndpoint = salesforceQueryJobStatusEndpoint;
        this.endpointProducer = endpointProducer;
    }

    @Override
    public void configure() throws Exception {
        super.configure();

        from(direct(BULK_QUERY_ROUTE))
                .process(exchange -> {
                    QueryJob job = new QueryJob();

                    job.setOperation(OperationEnum.QUERY_ALL);
                    String finalQuery = (String) exchange.getIn().getHeader(SOBJECT_QUERY_HEADER);
                    job.setQuery(finalQuery);
                    exchange.getIn().setBody(job);
                })
                .to(salesforceCreateJobEndpoint)
                .process(createJobPostProcessor)
                .delay(delay)
                .to(salesforceQueryJobStatusEndpoint)
                .process(validationProcessor)
                // poll until the job completes; the delay is asynchronous, so no thread waits
                .loopDoWhile(exchangeProperty(ValidationProcessor.JOB_PENDING).isEqualTo(true))
                    .to(direct(POLL_JOB_STATUS_ROUTE))
                .end()
                .setHeader("maxRecords", constant(maxRecords))
                .to(salesforceQueryJobResultsEndpoint)
                .process(logProcessor)
                .to(direct(KAFKA_ROUTE))
                .to(direct("getNextData"));

        from(direct("getNextData"))
                .loopDoWhile(simple("${header.Sforce-Locator} != null && ${header.Sforce-Locator} != 'null'"))
                .setHeader("jobId", simple("${header.jobId}"))
                .setHeader("locator", simple("${header.Sforce-Locator}"))
                .process(exchange -> {
                    log.info(String.format("Getting next part of data with jobId: %s and locator: %s", exchange.getIn().getHeader("jobId", String.class), exchange.getIn().getHeader("locator", String.class)));
                })
                .to(salesforceQueryJobResultsEndpoint)
                .to(direct(KAFKA_ROUTE))
                .end()
                .process(exchange -> {
                    Instant startTime = exchange.getProperty("startTime", Instant.class);
                    // only the generated routes set startTime
                    String duration = startTime == null ? "unknown" : Duration.between(startTime, Instant.now()).toMillis() + "ms";
                    long totalCountOfEntities = IncrementFetchedCounter.current(exchange);
                    RouteBuilderContext context = (RouteBuilderContext) exchange.getProperty(ROUTE_BUILDER_CONTEXT);
                    String sObjectName = context.getModelContext().getSObjectName();
                    log.info(FlowLogFormatter.withDefaults()
                            .iface(FlowInterface.SALESFORCE_ADAPTER)
                            .step(Step.SEND_TO_KAFKA)
                            .pkey(sObjectName)
                            .state(State.FINAL_SUCCESS)
                            .message("Sent " + totalCountOfEntities + " " + sObjectName + " records to " + context.getKafkaTopic() + " topic, for :" + duration)
                            .toProperties()
                            .addProperty("OBJECT_TYPE", sObjectName)
                            .done(exchange));
                });

        // one poll: wait (asynchronously, no thread is blocked), ask for the job status, judge it
        from(direct(POLL_JOB_STATUS_ROUTE))
                .delay(method(validationProcessor, "getRetryCallDelay")).asyncDelayed()
                .to(salesforceQueryJobStatusEndpoint)
                .process(validationProcessor);

        CsvDataFormat csv = new CsvDataFormat();
        csv.setSkipHeaderRecord(true);

        from(direct(KAFKA_ROUTE))
                .unmarshal(csv)
                .split(body()).streaming()
                .process(resultDataProcessor)
                .choice()
                .when(simple("${body} != ''"))
                .process(exchange -> {
                    RouteBuilderContext routeBuilderContext = (RouteBuilderContext) exchange.getProperty(ROUTE_BUILDER_CONTEXT);
                    String kafkaTopic = routeBuilderContext.getKafkaTopic();
                    KafkaEndpointBuilderFactory.KafkaEndpointProducerBuilder kafkaEndpointProducerBuilder = endpointProducer.writeEndpoint(kafkaTopic);
                    exchange.getIn().setHeader("kafkaEndpoint", kafkaEndpointProducerBuilder);
                })
                .process(incrementFetchedCounter)
                .toD("${header.kafkaEndpoint}")
                .process(exchange -> {
                    RouteBuilderContext routeBuilderContext = (RouteBuilderContext) exchange.getProperty(ROUTE_BUILDER_CONTEXT);
                    SpecificRecordBase body =(SpecificRecordBase) exchange.getIn().getBody();
                    Instant systemModstamp =(Instant) body.get("SystemModstamp");
                    exchange.getIn().setHeader(KafkaConstants.KEY, routeBuilderContext.getModelContext().getSObjectName());
                    exchange.getIn().setBody(systemModstamp.toEpochMilli());
                })
                .to(endpointProducer.writeWatermarkEndpoint(watermarkTopic))
                .end()
                .removeHeaders(KafkaConstants.KEY)
                .end();
    }
}
