package com.eadx.testdto.shared;

import com.fasterxml.jackson.annotation.JsonProperty;
import org.apache.camel.component.salesforce.api.dto.AbstractDescribedSObjectBase;
import org.apache.camel.component.salesforce.api.dto.SObjectDescription;

/**
 * A related SObject: fields of this type are relationship fields, not columns.
 */
public class Gear extends AbstractDescribedSObjectBase {

    private String Teeth;

    @JsonProperty("Teeth")
    public String getTeeth() {
        return Teeth;
    }

    @JsonProperty("Teeth")
    public void setTeeth(String teeth) {
        this.Teeth = teeth;
    }

    @Override
    public SObjectDescription description() {
        return new SObjectDescription();
    }
}
