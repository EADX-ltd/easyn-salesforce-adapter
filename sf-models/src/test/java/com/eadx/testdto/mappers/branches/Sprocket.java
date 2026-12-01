package com.eadx.testdto.mappers.branches;

import com.eadx.testdto.shared.Gear;
import com.eadx.testdto.shared.QueryRecordsGear;
import org.apache.camel.component.salesforce.api.dto.AbstractDescribedSObjectBase;
import org.apache.camel.component.salesforce.api.dto.SObjectDescription;

/**
 * One field of every kind {@code GenerateMappers} treats differently.
 */
public class Sprocket extends AbstractDescribedSObjectBase {

    private String Colour__c;        // in the Avro class too: mapped
    private String Owner;            // in the Avro class too, but blacklisted
    private String OnlyInDto;        // no Avro counterpart
    private String odd$name;         // in the Avro class too, but not a valid property name
    private Gear Parent;             // relationship (subclass of AbstractDescribedSObjectBase)
    private QueryRecordsGear Gears;  // child relationship (subclass of AbstractQueryRecordsBase)

    @Override
    public SObjectDescription description() {
        return new SObjectDescription();
    }
}
