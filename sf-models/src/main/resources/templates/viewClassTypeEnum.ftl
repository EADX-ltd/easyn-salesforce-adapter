package com.eadx.context;

import lombok.Getter;
import org.apache.avro.specific.SpecificRecordBase;
import org.apache.camel.component.salesforce.api.dto.AbstractDescribedSObjectBase;
@Getter
public enum ModelContext {

<#list dataModels as dataModel>
    ${dataModel.classNameUpper}("${dataModel.objectName}","${dataModel.dtoName}", "${dataModel.avroName}", ${dataModel.dtoClassType}, ${dataModel.avroClassType})<#sep>, </#sep>
</#list>;

    private final String sObjectName;
    private final String dtoName;
    private final String avroName;
    private final Class<? extends AbstractDescribedSObjectBase> dtoClassType;
    private final Class<? extends SpecificRecordBase> avroClassType;

    ModelContext(String sObjectName, String dtoName, String avroName, Class<? extends AbstractDescribedSObjectBase> dtoClassType, Class<? extends SpecificRecordBase> avroClassType) {
        this.sObjectName = sObjectName;
        this.dtoName = dtoName;
        this.avroName = avroName;
        this.dtoClassType = dtoClassType;
        this.avroClassType = avroClassType;
    }
}
