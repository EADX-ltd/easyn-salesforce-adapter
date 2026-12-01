package com.eadx.testdto.context;

import org.apache.camel.component.salesforce.api.dto.AbstractDescribedSObjectBase;
import org.apache.camel.component.salesforce.api.dto.SObjectDescription;

/**
 * Named like a query wrapper. (The real {@code QueryRecords*} classes extend {@code AbstractQueryRecordsBase} and are
 * never found by the scan; this one exists to show that the name alone excludes a class.)
 */
public class QueryRecordsThing extends AbstractDescribedSObjectBase {

    @Override
    public SObjectDescription description() {
        return new SObjectDescription();
    }
}
