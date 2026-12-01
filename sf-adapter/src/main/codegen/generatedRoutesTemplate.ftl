package com.eadx.salesforce.adapter.routes.base;

import org.apache.camel.builder.endpoint.EndpointRouteBuilder;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;

import java.time.Instant;
import java.util.List;
import java.util.Map;

import static com.eadx.salesforce.adapter.util.AdapterConstants.FETCHED_COUNT;
import static com.eadx.salesforce.adapter.util.RouteUtils.ROUTE_BUILDER_CONTEXT;
import static com.eadx.salesforce.adapter.util.RouteUtils.WATERMARK_ROUTE;
import static com.eadx.salesforce.adapter.util.RouteUtils.START_ROUTE_INIT_ALL_WITH_WATERMARK;

/**
 * Generated routes for Salesforce objects.
 * This class is auto-generated.
 */
@Component
public class GeneratedRoutes extends EndpointRouteBuilder {

<#list dataModel.dataModels as model>
    public final String ROUTE_INIT_${model.classNameUpper} = "init/${model.objectNameCamelCase}";
</#list>

    @Autowired
    List<com.eadx.salesforce.adapter.routes.base.RouteBuilderContext> contexts;

    @Override
    public void configure() throws Exception {
        Map<String, com.eadx.salesforce.adapter.routes.base.RouteBuilderContext> contextMap = contexts.stream()
                .collect(java.util.stream.Collectors.toMap(
                        context -> context.getModelContext().name(),
                        context -> context
                ));

        from(direct(START_ROUTE_INIT_ALL_WITH_WATERMARK))
            .routeId("StartRouteInitAllEntities")
            .log("Triggering initial load for all entities...")
            .multicast().parallelProcessing().timeout(1200000)
            <#list dataModel.dataModels as model>
            .to(direct(ROUTE_INIT_${model.classNameUpper}))
            </#list>
            .end();
            // optionally send to another route or system

<#list dataModel.dataModels as model>
        from(direct(ROUTE_INIT_${model.classNameUpper}))
                .routeId(ROUTE_INIT_${model.classNameUpper})
                .process(exchange -> {
                    exchange.setProperty("startTime", Instant.now());
                    exchange.setProperty(FETCHED_COUNT, new java.util.concurrent.atomic.AtomicLong(0L)); // <-- init once
                 })
                .removeHeaders("*")
                .setProperty(ROUTE_BUILDER_CONTEXT, constant(contextMap.get("${model.classNameUpper}")))
                .to(direct(WATERMARK_ROUTE))
                .end();

</#list>
    }
}
