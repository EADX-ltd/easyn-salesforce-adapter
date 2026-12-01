package com.eadx.salesforce.adapter.routes.context;

import com.eadx.salesforce.kafka.camel.KafkaEndpointProducer;
import com.eadx.mapper.base.AvroDtoMapper;
import lombok.Data;
import org.apache.avro.specific.SpecificRecordBase;
import org.apache.camel.component.salesforce.api.dto.AbstractDescribedSObjectBase;
import org.springframework.stereotype.Component;
import com.eadx.context.ModelContext;
import java.time.Instant;



import org.mapstruct.factory.Mappers;
import com.eadx.mappers.${dataModel.objectName}Mapper;

import org.apache.camel.salesforce.dto.${dataModel.objectName};

import com.eadx.salesforce.adapter.routes.base.RouteBuilderContext;



/**
* DTO class to hold all context data for route builders.
* This class encapsulates all the parameters needed for BaseRouteBuilder.
*/
@Data
@Component
public class ${dataModel.objectName}RouteBuilderContext implements RouteBuilderContext{

    private final AvroDtoMapper<? extends SpecificRecordBase, ? extends AbstractDescribedSObjectBase> mapper;
    private final String kafkaTopic;
    private final ModelContext modelContext;

    public ${dataModel.objectName}RouteBuilderContext(
            KafkaEndpointProducer endpointProducer){
        this.mapper = Mappers.getMapper(${dataModel.objectName}Mapper.class);
        this.kafkaTopic = "${dataModel.objectNameCamelCase}.raw.v1";
        this.modelContext = ModelContext.${dataModel.classNameUpper};
    }


}