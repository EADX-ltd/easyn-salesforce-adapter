package com.eadx.testdto.avroschema;

import com.fasterxml.jackson.annotation.JsonProperty;
import org.apache.camel.component.salesforce.api.dto.AbstractDescribedSObjectBase;
import org.apache.camel.component.salesforce.api.dto.SObjectDescription;

/**
 * Only plain columns: no {@code String[]} field to re-inject.
 */
public class Plain extends AbstractDescribedSObjectBase {

    private String Label;

    @JsonProperty("Label")
    public String getLabel() {
        return Label;
    }

    @Override
    public SObjectDescription description() {
        return new SObjectDescription();
    }
}
