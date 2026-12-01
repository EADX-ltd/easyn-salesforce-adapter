package com.eadx.salesforce.adapter.salesforce;

import lombok.Getter;
import lombok.Setter;
import org.springframework.boot.context.properties.ConfigurationProperties;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * SOQL query settings ({@code salesforce.query.*}).
 *
 * <p>{@code exclude-fields}: per SObject, DTO fields to leave out of the SELECT list, in addition to the built-in
 * exclusions for standard objects ({@link SOQLQueryGenerator#STANDARD_OBJECT_EXCLUSIONS}). Use it for fields that exist
 * in the org the models were generated from but not in the org the adapter queries, or that the API user may not read.
 * Use bracket notation so that SObject names keep their case and underscores:
 *
 * <pre>
 * salesforce.query.exclude-fields[Account]=Duns_Number__c,Tax_number__c
 * salesforce.query.exclude-fields[Invoice__c]=Internal_Note__c
 * </pre>
 */
@Getter
@Setter
@ConfigurationProperties(prefix = "salesforce.query")
public class SalesforceQueryProperties {

    private Map<String, List<String>> excludeFields = new LinkedHashMap<>();
}
