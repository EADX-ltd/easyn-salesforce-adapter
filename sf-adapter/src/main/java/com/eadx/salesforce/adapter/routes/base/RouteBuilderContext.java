package com.eadx.salesforce.adapter.routes.base;

import com.eadx.context.ModelContext;
import com.eadx.mapper.base.AvroDtoMapper;
import org.apache.avro.specific.SpecificRecordBase;
import org.apache.camel.component.salesforce.api.dto.AbstractDescribedSObjectBase;

public interface RouteBuilderContext {
    AvroDtoMapper<? extends SpecificRecordBase, ? extends AbstractDescribedSObjectBase> getMapper();
    String getKafkaTopic();
    ModelContext getModelContext();

}