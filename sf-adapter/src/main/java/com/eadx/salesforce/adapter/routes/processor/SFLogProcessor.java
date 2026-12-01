package com.eadx.salesforce.adapter.routes.processor;

import com.eadx.salesforce.adapter.routes.base.RouteBuilderContext;
import com.eadx.salesforce.common.logging.FlowLogFormatter;
import com.eadx.salesforce.common.logging.FlowInterface;
import com.eadx.salesforce.common.logging.State;
import com.eadx.salesforce.common.logging.Step;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.extern.slf4j.Slf4j;
import org.apache.camel.Exchange;
import org.apache.camel.Processor;
import org.apache.commons.lang3.StringUtils;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import static com.eadx.salesforce.adapter.util.RouteUtils.ROUTE_BUILDER_CONTEXT;

@Component
@Slf4j
public class SFLogProcessor implements Processor {


    /** Log every header of the Bulk API results response at INFO ({@code salesforce.log.headers}). */
    @Value("${salesforce.log.headers:false}")
    boolean logHeaders;

    @Override
    public void process(Exchange exchange) throws Exception {
        RouteBuilderContext routeBuilderContext = (RouteBuilderContext) exchange.getProperty(ROUTE_BUILDER_CONTEXT);

        if (logHeaders) {
            if (exchange.getIn().getHeaders() != null) {
                ObjectMapper objectMapper = new ObjectMapper();
                exchange.getIn()
                        .getHeaders()
                        .forEach((k, v) -> {
                            try {
                                log.info("Header: {} value: {}", k, objectMapper.writeValueAsString(v));
                            } catch (JsonProcessingException e) {
                                log.warn("Failed to serialize header value for key {}: {}", k, e.getMessage());
                            }
                        });
            }
        }
        String jobId = exchange.getIn().getHeader("jobId", String.class);
        String records = (String) exchange.getIn().getHeaders().get("Sforce-NumberOfRecords");
        if (StringUtils.isNoneEmpty(records)) {
            log.info(FlowLogFormatter.withDefaults()
                    .iface(FlowInterface.SALESFORCE_ADAPTER)
                    .step(Step.RECEIVE_FROM_SF)
                    .pkey(jobId)
                    .state(State.IN_PROGRESS)
                    .message("Number of records received: " + records)
                    .toProperties()
                    .addProperty("OBJECT_TYPE", routeBuilderContext.getModelContext().getSObjectName())
                    .done(exchange));
        }
    }

}
