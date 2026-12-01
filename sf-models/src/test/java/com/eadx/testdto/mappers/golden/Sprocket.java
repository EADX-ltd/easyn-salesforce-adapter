package com.eadx.testdto.mappers.golden;

import org.apache.camel.component.salesforce.api.dto.AbstractDescribedSObjectBase;
import org.apache.camel.component.salesforce.api.dto.SObjectDescription;

/**
 * One column and one relationship, so the generated mapper has a single, predictable order.
 */
public class Sprocket extends AbstractDescribedSObjectBase {

    private String Colour__c;
    private AbstractDescribedSObjectBase Who;

    @Override
    public SObjectDescription description() {
        return new SObjectDescription();
    }
}
