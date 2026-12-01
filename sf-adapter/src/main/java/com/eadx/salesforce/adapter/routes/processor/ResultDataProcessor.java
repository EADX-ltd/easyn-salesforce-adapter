package com.eadx.salesforce.adapter.routes.processor;

import com.eadx.salesforce.adapter.exceptions.QueryProcessException;
import com.eadx.salesforce.adapter.routes.base.RouteBuilderContext;
import com.eadx.mapper.base.AvroDtoMapper;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.extern.slf4j.Slf4j;
import org.apache.avro.specific.SpecificRecordBase;
import org.apache.camel.Exchange;
import org.apache.camel.Processor;
import org.apache.camel.component.kafka.KafkaConstants;
import org.apache.camel.component.salesforce.api.dto.AbstractDescribedSObjectBase;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.stereotype.Component;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

import static com.eadx.salesforce.adapter.util.RouteUtils.LIST_OF_SOBJECT_FIELD_NAMES;
import static com.eadx.salesforce.adapter.util.RouteUtils.ROUTE_BUILDER_CONTEXT;
import static com.eadx.salesforce.common.json.JacksonConfig.DEFAULT_MAPPER;

@Slf4j
@Component
public class ResultDataProcessor implements Processor {

    private final ObjectMapper objectMapper;

    ResultDataProcessor(@Qualifier(DEFAULT_MAPPER)
                        ObjectMapper objectMapper) {
        this.objectMapper = objectMapper;
    }

    @Override
    public void process(Exchange exchange) throws Exception {
        List<String> response = (List<String>) exchange.getIn().getBody();


        RouteBuilderContext routeBuilderContext = (RouteBuilderContext) exchange.getProperty(ROUTE_BUILDER_CONTEXT);
        @SuppressWarnings("unchecked")
        List<String> fieldNames = (List<String>) exchange.getProperty(LIST_OF_SOBJECT_FIELD_NAMES);


        // Map fields to DTO
        Map<String, String> record = new HashMap<>();
        for (int i = 0; i < fieldNames.size(); i++) {
            try {
                String value = response.get(i);
                record.put(fieldNames.get(i), value.isEmpty() ? null : value);
            } catch (RuntimeException e) {
                // counts only: the row holds Salesforce record data
                String message = String.format("Bulk result row has %d columns for %d fields",
                        response.size(), fieldNames.size());
                log.error(message);
                throw new QueryProcessException(message, e);
            }
        }

        AbstractDescribedSObjectBase recordDTO = objectMapper.convertValue(record, routeBuilderContext.getModelContext().getDtoClassType());

        @SuppressWarnings("unchecked")
        AvroDtoMapper<SpecificRecordBase, AbstractDescribedSObjectBase> typedMapper =
                (AvroDtoMapper<SpecificRecordBase, AbstractDescribedSObjectBase>) routeBuilderContext.getMapper();
        SpecificRecordBase specificRecordBase = typedMapper.dtoToAvro(recordDTO);
        String id = (String) specificRecordBase.get("Id");
        exchange.getIn().setHeader(KafkaConstants.KEY, id);
        exchange.getIn().setBody(specificRecordBase);



    }

}


