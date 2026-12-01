package com.eadx.salesforce.adapter.routes;

import org.apache.camel.CamelContext;
import org.apache.camel.Endpoint;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.stereotype.Component;

/**
 * The Salesforce endpoints of the query and Bulk API 2.0 routes, on the API version of
 * {@code camel.component.salesforce.api-version} (default {@value #DEFAULT_API_VERSION}).
 */
@Component
public class SalesforceEndpointProducer {

    public static final String DEFAULT_API_VERSION = "56.0";

    @Autowired
    private CamelContext camelContext;

    @Value("${camel.component.salesforce.api-version:" + DEFAULT_API_VERSION + "}")
    private String apiVersion = DEFAULT_API_VERSION;

    @Bean(name = "salesforceQueryEndpoint")
    public Endpoint createQueryEndpoint() {
        return salesforce("query");
    }

    @Bean(name = "salesforceCreateJobEndpoint")
    public Endpoint salesforceCreateJobEndpoint() {
        return salesforce("bulk2CreateQueryJob");
    }

    @Bean(name = "salesforceQueryJobResultsEndpoint")
    public Endpoint salesforceQueryJobResultsEndpoint() {
        return salesforce("bulk2GetQueryJobResults");
    }

    @Bean(name = "salesforceQueryJobStatusEndpoint")
    public Endpoint salesforceQueryJobStatusEndpoint() {
        return salesforce("bulk2GetQueryJob");
    }

    private Endpoint salesforce(String operation) {
        return camelContext.getEndpoint(String.format("salesforce:%s?apiVersion=%s", operation, apiVersion));
    }
}
