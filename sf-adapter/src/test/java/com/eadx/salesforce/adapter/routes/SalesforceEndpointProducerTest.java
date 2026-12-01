package com.eadx.salesforce.adapter.routes;

import org.apache.camel.CamelContext;
import org.apache.camel.Endpoint;
import org.apache.camel.component.salesforce.SalesforceEndpoint;
import org.apache.camel.component.salesforce.internal.OperationName;
import org.apache.camel.impl.DefaultCamelContext;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.test.util.ReflectionTestUtils;

import static org.assertj.core.api.Assertions.assertThat;

/** The Salesforce endpoints used by the Bulk API route. Endpoints are only resolved, never started. */
class SalesforceEndpointProducerTest {

    private final CamelContext camel = new DefaultCamelContext();
    private final SalesforceEndpointProducer producer = new SalesforceEndpointProducer();

    @BeforeEach
    void setUp() {
        ReflectionTestUtils.setField(producer, "camelContext", camel);
    }

    @AfterEach
    void tearDown() throws Exception {
        camel.close();
    }

    @Test
    void queryEndpoint() {
        assertEndpoint(producer.createQueryEndpoint(), "query", OperationName.QUERY);
    }

    @Test
    void createBulkQueryJobEndpoint() {
        assertEndpoint(producer.salesforceCreateJobEndpoint(), "bulk2CreateQueryJob", OperationName.BULK2_CREATE_QUERY_JOB);
    }

    @Test
    void bulkQueryJobResultsEndpoint() {
        assertEndpoint(producer.salesforceQueryJobResultsEndpoint(), "bulk2GetQueryJobResults", OperationName.BULK2_GET_QUERY_JOB_RESULTS);
    }

    @Test
    void bulkQueryJobStatusEndpoint() {
        assertEndpoint(producer.salesforceQueryJobStatusEndpoint(), "bulk2GetQueryJob", OperationName.BULK2_GET_QUERY_JOB);
    }

    @Test
    void apiVersionComesFromTheSalesforceComponentProperty() {
        ReflectionTestUtils.setField(producer, "apiVersion", "61.0");

        Endpoint endpoint = producer.createQueryEndpoint();

        assertThat(endpoint.getEndpointUri()).isEqualTo("salesforce://query?apiVersion=61.0");
        assertThat(((SalesforceEndpoint) endpoint).getConfiguration().getApiVersion()).isEqualTo("61.0");
    }

    private static void assertEndpoint(Endpoint endpoint, String operation, OperationName operationName) {
        assertThat(endpoint.getEndpointUri()).isEqualTo("salesforce://" + operation + "?apiVersion=56.0");
        SalesforceEndpoint sf = (SalesforceEndpoint) endpoint;
        assertThat(sf.getOperationName()).isEqualTo(operationName);
        assertThat(sf.getConfiguration().getApiVersion())
                .as("default when camel.component.salesforce.api-version is not set")
                .isEqualTo(SalesforceEndpointProducer.DEFAULT_API_VERSION);
    }
}
