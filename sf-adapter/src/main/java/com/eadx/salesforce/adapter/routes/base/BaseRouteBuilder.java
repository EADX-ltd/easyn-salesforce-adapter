package com.eadx.salesforce.adapter.routes.base;

import com.eadx.salesforce.common.logging.FlowLogFormatter;
import com.eadx.salesforce.common.logging.FlowInterface;
import com.eadx.salesforce.common.logging.State;
import com.eadx.salesforce.common.logging.Step;
import org.apache.camel.Exchange;
import org.apache.camel.LoggingLevel;
import org.apache.camel.builder.RouteBuilder;
import org.apache.camel.component.kafka.KafkaConstants;
import org.apache.commons.lang3.exception.ExceptionUtils;

import static com.eadx.salesforce.adapter.util.RouteUtils.QUERY_JOB_ID;
import static com.eadx.salesforce.adapter.util.RouteUtils.ROUTE_BUILDER_CONTEXT;


/**
 * Abstract base class for route builders that integrate with external systems
 * and send data to Kafka.
 */

public abstract class BaseRouteBuilder extends RouteBuilder {

    @Override
    public void configure() throws Exception {
        configureExceptionHandling();
    }

    /**
     * Configures global exception handling for the routes
     */
    protected void configureExceptionHandling() {

        onException(java.util.concurrent.TimeoutException.class)
                .maximumRedeliveries(3)
                .redeliveryDelay(10000)
                .log(LoggingLevel.ERROR, "Salesforce request timed out. Attempt #${exchangeProperty.CamelRedeliveryCounter}")
                .continued(true);   // after retries -> continue

        onException(Exception.class)
                .handled(true)
                .process(e -> {
                            Exception exception = e.getProperty(Exchange.EXCEPTION_CAUGHT, Exception.class);
                            String id = (String) e.getIn().getHeader(KafkaConstants.KEY);
                            String jobId = (String) e.getIn().getHeader(QUERY_JOB_ID);
                            log.error(FlowLogFormatter.withDefaults()
                                    .iface(FlowInterface.SALESFORCE_ADAPTER)
                                    .step(Step.RECEIVE_FROM_SF)
                                    .pkey(id != null ? id : jobId != null ? jobId : "UNKNOWN")
                                    .state(State.FINAL_FAILURE)
                                    .message("Critical exception: " + ExceptionUtils.getStackTrace(exception))
                                    .toProperties()
                                    .addProperty("TYPE", sObjectName(e))
                                    .done(e));
                        }
                );


    }

    /** The SObject of the exchange's route, or {@code UNKNOWN} when the route context is missing. */
    public static String sObjectName(Exchange exchange) {
        RouteBuilderContext context = (RouteBuilderContext) exchange.getProperty(ROUTE_BUILDER_CONTEXT);
        return context == null ? "UNKNOWN" : context.getModelContext().getSObjectName();
    }
}
