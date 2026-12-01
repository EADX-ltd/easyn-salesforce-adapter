package com.eadx.testdto.mappers.branches;

import org.apache.camel.component.salesforce.api.dto.AbstractDescribedSObjectBase;
import org.apache.camel.component.salesforce.api.dto.SObjectDescription;

/**
 * A DTO without an Avro class: the generator skips it.
 */
public class Orphan extends AbstractDescribedSObjectBase {

    private String Colour;

    @Override
    public SObjectDescription description() {
        return new SObjectDescription();
    }
}
