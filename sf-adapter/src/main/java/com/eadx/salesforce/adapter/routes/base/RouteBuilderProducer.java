package com.eadx.salesforce.adapter.routes.base;

import org.apache.camel.CamelContext;
import org.apache.camel.ProducerTemplate;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import java.util.concurrent.TimeUnit;

import static com.eadx.salesforce.adapter.util.RouteUtils.START_ROUTE_INIT_ALL_WITH_WATERMARK;


@Component
public class RouteBuilderProducer {


    protected CamelContext camelContext;

    protected ProducerTemplate producerTemplate;

    @Autowired
    public RouteBuilderProducer(CamelContext camelContext) {
        this.camelContext = camelContext;
        this.producerTemplate = camelContext.createProducerTemplate();
    }

    @Scheduled(initialDelay = 60, fixedDelayString = "300", timeUnit = TimeUnit.SECONDS)
    protected void callWatermarkRoute() {
        producerTemplate.send("direct:" + START_ROUTE_INIT_ALL_WITH_WATERMARK, exchange -> {});
    }


}