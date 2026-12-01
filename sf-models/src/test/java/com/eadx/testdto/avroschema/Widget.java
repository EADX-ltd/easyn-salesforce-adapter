package com.eadx.testdto.avroschema;

import com.eadx.testdto.shared.Gear;
import com.eadx.testdto.shared.GearDescription;
import com.eadx.testdto.shared.QueryRecordsGear;
import com.fasterxml.jackson.annotation.JsonProperty;
import org.apache.camel.component.salesforce.api.dto.AbstractDescribedSObjectBase;
import org.apache.camel.component.salesforce.api.dto.SObjectDescription;

import java.time.LocalDate;
import java.time.ZonedDateTime;

/**
 * One field of every kind {@code GenerateAvroSchema} treats differently.
 */
public class Widget extends AbstractDescribedSObjectBase {

    private static final SObjectDescription DESCRIPTION = new SObjectDescription();

    // columns
    private String Colour__c;
    private Integer Quantity;
    private String[] Tags;
    private LocalDate DueDate;
    private ZonedDateTime DueAt;

    // relationships and metadata: not columns
    private AbstractDescribedSObjectBase Who;
    private Gear Gear;
    private QueryRecordsGear Gears;
    private GearDescription Info;

    @JsonProperty("Colour__c")
    public String getColour__c() {
        return Colour__c;
    }

    @JsonProperty("Quantity")
    public Integer getQuantity() {
        return Quantity;
    }

    @JsonProperty("Tags")
    public String[] getTags() {
        return Tags;
    }

    @JsonProperty("DueDate")
    public LocalDate getDueDate() {
        return DueDate;
    }

    @JsonProperty("DueAt")
    public ZonedDateTime getDueAt() {
        return DueAt;
    }

    @JsonProperty("Who")
    public AbstractDescribedSObjectBase getWho() {
        return Who;
    }

    @JsonProperty("Gear")
    public Gear getGear() {
        return Gear;
    }

    @JsonProperty("Gears")
    public QueryRecordsGear getGears() {
        return Gears;
    }

    @JsonProperty("Info")
    public GearDescription getInfo() {
        return Info;
    }

    @Override
    public SObjectDescription description() {
        return DESCRIPTION;
    }
}
