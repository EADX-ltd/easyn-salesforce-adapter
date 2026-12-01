package com.eadx.salesforce.adapter.routes.processor;

import com.eadx.salesforce.adapter.exceptions.QueryProcessException;

import lombok.extern.slf4j.Slf4j;
import org.apache.camel.Exchange;
import org.apache.camel.Processor;
import org.apache.camel.component.salesforce.api.dto.bulkv2.QueryJob;
import org.springframework.stereotype.Component;

import static com.eadx.salesforce.adapter.util.RouteUtils.QUERY_JOB_ID;

@Slf4j
@Component
public class CreateJobPostProcessor implements Processor {

    @Override
    public void process(Exchange exchange) throws Exception {
        QueryJob body = exchange.getIn().getBody(QueryJob.class);
        if (body != null) {
            exchange.getIn().setHeader(QUERY_JOB_ID, body.getId());
        } else {
            throw new QueryProcessException("QueryJob body is null.");
        }
    }

}
