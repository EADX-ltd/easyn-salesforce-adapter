package com.eadx.testdto.shared;

import org.apache.camel.component.salesforce.api.dto.SObjectDescription;

/**
 * A subclass of {@link SObjectDescription}; fields of this type are metadata, not columns.
 */
public class GearDescription extends SObjectDescription {
}
