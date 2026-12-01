package com.eadx.testdto.context;

import org.apache.camel.component.salesforce.api.dto.AbstractDescribedSObjectBase;
import org.apache.camel.component.salesforce.api.dto.SObjectDescription;

public class Thing extends AbstractDescribedSObjectBase {

    @Override
    public SObjectDescription description() {
        return new SObjectDescription();
    }
}
