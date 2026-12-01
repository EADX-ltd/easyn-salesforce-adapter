package com.eadx.testdto.primitive;

import com.fasterxml.jackson.annotation.JsonProperty;
import org.apache.camel.component.salesforce.api.dto.AbstractDescribedSObjectBase;
import org.apache.camel.component.salesforce.api.dto.SObjectDescription;

/**
 * A DTO with a primitive field. camel-salesforce never generates one, but hand-written DTOs might.
 */
public class Counter extends AbstractDescribedSObjectBase {

    private int Count;

    @JsonProperty("Count")
    public int getCount() {
        return Count;
    }

    @Override
    public SObjectDescription description() {
        return new SObjectDescription();
    }
}
