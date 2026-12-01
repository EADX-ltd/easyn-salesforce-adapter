package com.eadx.salesforce.adapter.routes.processor;

import com.eadx.salesforce.adapter.exceptions.QueryProcessException;
import org.apache.camel.Exchange;
import org.apache.camel.component.salesforce.api.dto.bulkv2.QueryJob;
import org.apache.camel.impl.DefaultCamelContext;
import org.apache.camel.support.DefaultExchange;
import org.junit.jupiter.api.Test;

import static com.eadx.salesforce.adapter.util.RouteUtils.QUERY_JOB_ID;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class CreateJobPostProcessorTest {

    private final CreateJobPostProcessor processor = new CreateJobPostProcessor();
    private final Exchange exchange = new DefaultExchange(new DefaultCamelContext());

    @Test
    void copiesTheCreatedJobIdToTheJobIdHeader() throws Exception {
        QueryJob job = new QueryJob();
        job.setId("750JOB");
        exchange.getIn().setBody(job);

        processor.process(exchange);

        assertThat(exchange.getIn().getHeader(QUERY_JOB_ID)).isEqualTo("750JOB");
    }

    @Test
    void missingCreateJobResponseFails() {
        exchange.getIn().setBody(null);

        assertThatThrownBy(() -> processor.process(exchange))
                .isInstanceOf(QueryProcessException.class)
                .hasMessage("QueryJob body is null.");
    }
}
