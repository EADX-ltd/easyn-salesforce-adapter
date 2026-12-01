package com.eadx.salesforce.adapter.salesforce;

import com.eadx.salesforce.common.error.AdapterRuntimeException;
import org.apache.camel.component.salesforce.api.dto.AbstractDescribedSObjectBase;
import org.apache.camel.component.salesforce.api.dto.AbstractQueryRecordsBase;
import org.apache.camel.component.salesforce.api.dto.SObjectDescription;
import org.apache.camel.salesforce.dto.Account;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import org.springframework.boot.context.properties.bind.Binder;
import org.springframework.boot.context.properties.source.MapConfigurationPropertySource;

import java.util.Arrays;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;
import java.util.stream.Stream;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.junit.jupiter.params.provider.Arguments.arguments;

/**
 * Which DTO fields end up in the SELECT list, and which are dropped per SObject: the built-in exclusions for
 * standard objects plus the configured ones. Uses a synthetic DTO, so every rule can be observed independently of
 * the Salesforce org.
 */
class SOQLQueryGeneratorFieldSelectionTest {

    private static final List<String> SHARED_FIELDS = List.of("Id", "OwnerId", "IsDeleted", "Name", "CreatedDate",
            "CreatedById", "LastModifiedDate", "LastModifiedById", "SystemModstamp", "LastActivityDate",
            "LastViewedDate", "LastReferencedDate");

    private SOQLQueryGenerator generator = new SOQLQueryGenerator(new SalesforceQueryProperties());

    private void configure(Map<String, List<String>> excludeFields) {
        SalesforceQueryProperties properties = new SalesforceQueryProperties();
        properties.setExcludeFields(excludeFields);
        generator = new SOQLQueryGenerator(properties);
    }

    private Set<String> selected(String sObject) {
        return new LinkedHashSet<>(fields(generator.generateSOQLQuery(ExclusionDto.class, sObject)));
    }

    private Set<String> dropped(String sObject) {
        Set<String> result = selected("ObjectWithoutRules");
        result.removeAll(selected(sObject));
        return result;
    }

    @Test
    void selectsSharedFieldsFollowedByScalarDtoFieldsAndSkipsRelationshipsAndDescriptions() {
        List<String> fields = fields(generator.generateSOQLQuery(RelationshipDto.class, "Opportunity"));

        assertThat(fields).containsExactlyElementsOf(concat(SHARED_FIELDS, List.of("Plain__c")));
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("builtInExclusions")
    void dropsFieldsThatStandardObjectsDoNotSupport(String sObject, Set<String> expectedDropped) {
        assertThat(dropped(sObject)).isEqualTo(expectedDropped);
    }

    static Stream<Arguments> builtInExclusions() {
        return Stream.of(
                arguments("Account", Set.of("BillingAddress", "ShippingAddress")),
                arguments("AccountTeamMember", Set.of("OwnerId", "Name", "LastActivityDate", "LastViewedDate", "LastReferencedDate")),
                arguments("Contact", Set.of("MailingAddress")),
                arguments("Event", Set.of("Name", "LastActivityDate", "LastViewedDate", "LastReferencedDate")),
                arguments("Lead", Set.of("Address")),
                arguments("OpportunityContactRole", Set.of("Name", "OwnerId", "LastActivityDate", "LastViewedDate", "LastReferencedDate")),
                arguments("OpportunityLineItem", Set.of("OwnerId", "LastActivityDate")),
                arguments("OpportunityTeamMember", Set.of("OwnerId", "LastActivityDate", "LastViewedDate", "LastReferencedDate")),
                arguments("Product2", Set.of("OwnerId", "LastActivityDate")),
                arguments("Quote", Set.of("LastActivityDate", "AdditionalAddress", "QuoteToAddress", "ShippingAddress", "BillingAddress")),
                arguments("Task", Set.of("Name", "LastActivityDate", "LastViewedDate", "LastReferencedDate")),
                arguments("User", Set.of("OwnerId", "IsDeleted", "LastActivityDate", "Address")),
                arguments("Opportunity", Set.of()));
    }

    @Test
    void everyBuiltInRuleIsListedAbove() {
        Set<String> tested = builtInExclusions().map(a -> (String) a.get()[0]).collect(Collectors.toSet());

        assertThat(tested).containsAll(SOQLQueryGenerator.STANDARD_OBJECT_EXCLUSIONS.keySet());
    }

    @Test
    void configuredExclusionsAreAddedToTheBuiltInOnes() {
        configure(Map.of("Account", List.of("Secret__c", "Plain__c")));

        assertThat(dropped("Account")).containsExactlyInAnyOrder("BillingAddress", "ShippingAddress", "Secret__c", "Plain__c");
    }

    @Test
    void configuredExclusionsWorkForCustomObjects() {
        configure(Map.of("Invoice__c", List.of("OwnerId", "Secret__c")));

        assertThat(dropped("Invoice__c")).containsExactlyInAnyOrder("OwnerId", "Secret__c");
        assertThat(dropped("Other__c")).isEmpty();
    }

    @Test
    void exclusionsBindFromPropertiesWithBracketNotation() {
        // the format of an org-specific exclusions file
        Map<String, String> source = Map.of(
                "salesforce.query.exclude-fields[Invoice__c]", "Secret__c,Plain__c",
                "salesforce.query.exclude-fields[Account]", "Phone");

        SalesforceQueryProperties properties = new Binder(new MapConfigurationPropertySource(source))
                .bind("salesforce.query", SalesforceQueryProperties.class).get();

        assertThat(properties.getExcludeFields()).isEqualTo(Map.of(
                "Invoice__c", List.of("Secret__c", "Plain__c"),
                "Account", List.of("Phone")));
    }

    @Test
    void rejectsNullDtoClass() {
        assertThatThrownBy(() -> generator.generateSOQLQuery(null, "Account"))
                .isInstanceOf(AdapterRuntimeException.class)
                .hasMessage("DTO class and object name must not be null or empty.");
    }

    @Test
    void rejectsNullObjectName() {
        assertThatThrownBy(() -> generator.generateSOQLQuery(Account.class, null))
                .isInstanceOf(AdapterRuntimeException.class)
                .hasMessage("DTO class and object name must not be null or empty.");
    }

    @Test
    void rejectsEmptyObjectName() {
        assertThatThrownBy(() -> generator.generateSOQLQuery(Account.class, ""))
                .isInstanceOf(AdapterRuntimeException.class)
                .hasMessage("DTO class and object name must not be null or empty.");
    }

    @ParameterizedTest(name = "{0} -> {1}")
    @MethodSource("salesforceIds")
    void recognisesSalesforceRecordIds(String id, boolean valid) {
        assertThat(SOQLQueryGenerator.isSalesforceId(id)).isEqualTo(valid);
    }

    static Stream<Arguments> salesforceIds() {
        return Stream.of(
                arguments("001000000000001", true),
                arguments("001000000000001AAA", true),
                arguments(null, false),
                arguments("", false),
                arguments("001C", false),
                arguments("0010000000000010", false),
                arguments("001000000000001' OR Id != '", false),
                arguments("001000000000001&rawPayload=false", false));
    }

    @Test
    void queryByIdRefusesAnythingThatIsNotARecordId() {
        assertThatThrownBy(() -> generator.generateSOQLQueryById(Account.class, "Account", "x' OR Id != '"))
                .isInstanceOf(AdapterRuntimeException.class)
                .hasMessage(SOQLQueryGenerator.INVALID_ID_MESSAGE);
    }

    /** A field whose type has no superclass (a primitive or an interface) is selected like any scalar field. */
    @Test
    void selectsFieldsWithoutSuperclass() {
        assertThat(fields(generator.generateSOQLQuery(PrimitiveFieldDto.class, "Opportunity")))
                .containsExactlyElementsOf(concat(SHARED_FIELDS, List.of("NumberOfEmployees")));
    }

    private static List<String> fields(String query) {
        String select = query.substring("SELECT ".length(), query.indexOf(" FROM "));
        return Arrays.asList(select.split(", "));
    }

    private static List<String> concat(List<String> first, List<String> second) {
        return Stream.concat(first.stream(), second.stream()).toList();
    }

    // ---- synthetic DTOs -------------------------------------------------------------------------

    static class RelatedRecords extends AbstractQueryRecordsBase<Account> {
    }

    @SuppressWarnings("unused")
    static class RelationshipDto extends AbstractDescribedSObjectBase {
        private AbstractDescribedSObjectBase AnyParent;   // the base type itself
        private Account Parent;                            // a concrete related SObject
        private RelatedRecords Contacts;                   // a child relationship (query records)
        private SObjectDescription Description;            // describe metadata
        private String Plain__c;                           // a scalar field: selected

        @Override
        public SObjectDescription description() {
            return null;
        }
    }

    /** Has every field that a built-in rule removes, plus two neutral custom fields. */
    @SuppressWarnings("unused")
    static class ExclusionDto extends AbstractDescribedSObjectBase {
        private String BillingAddress;
        private String ShippingAddress;
        private String MailingAddress;
        private String Address;
        private String AdditionalAddress;
        private String QuoteToAddress;
        private String Plain__c;
        private String Secret__c;

        @Override
        public SObjectDescription description() {
            return null;
        }
    }

    @SuppressWarnings("unused")
    static class PrimitiveFieldDto extends AbstractDescribedSObjectBase {
        private int NumberOfEmployees;

        @Override
        public SObjectDescription description() {
            return null;
        }
    }
}
