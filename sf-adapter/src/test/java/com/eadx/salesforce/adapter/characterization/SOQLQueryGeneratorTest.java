package com.eadx.salesforce.adapter.characterization;

import com.eadx.salesforce.adapter.salesforce.SOQLQueryGenerator;
import com.eadx.salesforce.adapter.salesforce.SalesforceQueryProperties;
import com.eadx.salesforce.adapter.testsupport.Golden;
import com.eadx.salesforce.adapter.testsupport.TestRouteBuilderContext;
import org.apache.camel.Exchange;
import org.apache.camel.impl.DefaultCamelContext;
import org.apache.camel.support.DefaultExchange;
import org.junit.jupiter.api.Test;

import java.time.OffsetDateTime;
import java.util.Arrays;
import java.util.List;

import static com.eadx.salesforce.adapter.util.RouteUtils.LIST_OF_SOBJECT_FIELD_NAMES;
import static com.eadx.salesforce.adapter.util.RouteUtils.ROUTE_BUILDER_CONTEXT;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/** Pins the SOQL produced for the real generated DTOs (golden files). */
class SOQLQueryGeneratorTest {

    private final SOQLQueryGenerator generator = new SOQLQueryGenerator(new SalesforceQueryProperties());

    @Test
    void fullQueryForAccountMatchesSnapshot() {
        String query = generator.generateSOQLQuery(org.apache.camel.salesforce.dto.Account.class, "Account");

        assertThat(query).startsWith("SELECT Id, OwnerId, IsDeleted, Name, CreatedDate, CreatedById, LastModifiedDate, "
                + "LastModifiedById, SystemModstamp, LastActivityDate, LastViewedDate, LastReferencedDate");
        assertThat(query).endsWith(" FROM Account");
        assertThat(fields(query)).doesNotContain("BillingAddress", "ShippingAddress");
        Golden.assertMatches("soql-account-full.txt", query);
    }

    @Test
    void fullQueryForUserDropsUserSpecificFields() {
        String query = generator.generateSOQLQuery(org.apache.camel.salesforce.dto.User.class, "User");

        assertThat(fields(query)).doesNotContain("OwnerId", "IsDeleted", "LastActivityDate", "Address");
        Golden.assertMatches("soql-user-full.txt", query);
    }

    @Test
    void queryByIdAddsWhereClause() {
        String query = generator.generateSOQLQueryById(org.apache.camel.salesforce.dto.Account.class, "Account", "001000000000001AAA");

        assertThat(query).endsWith(" FROM Account where Id = '001000000000001AAA'");
    }

    @Test
    void watermarkQueryFiltersAndOrdersBySystemModstampAndStoresFieldList() {
        Exchange exchange = new DefaultExchange(new DefaultCamelContext());
        exchange.setProperty(ROUTE_BUILDER_CONTEXT, TestRouteBuilderContext.account());

        String query = generator.generateSOQLQueryWithWatermark(exchange, OffsetDateTime.parse("2024-01-02T03:04:05Z"));

        assertThat(query).endsWith(" FROM Account WHERE SystemModstamp > 2024-01-02T03:04:05Z ORDER BY SystemModstamp ASC");
        @SuppressWarnings("unchecked")
        List<String> fieldList = exchange.getProperty(LIST_OF_SOBJECT_FIELD_NAMES, List.class);
        // The Bulk API CSV is mapped back to fields by position, using exactly this list
        assertThat(fieldList).containsExactlyElementsOf(fields(query));
    }

    @Test
    void configuredExclusionsOnlyRemoveFields() {
        List<String> all = fields(generator.generateSOQLQuery(org.apache.camel.salesforce.dto.Account.class, "Account"));
        SalesforceQueryProperties properties = new SalesforceQueryProperties();
        properties.getExcludeFields().put("Account", List.of("Phone", "Website"));

        List<String> withExclusions = fields(new SOQLQueryGenerator(properties).generateSOQLQuery(org.apache.camel.salesforce.dto.Account.class, "Account"));

        assertThat(all).contains("Phone", "Website");
        assertThat(withExclusions).isEqualTo(all.stream().filter(f -> !f.equals("Phone") && !f.equals("Website")).toList());
    }

    @Test
    void rejectsMissingObjectName() {
        assertThatThrownBy(() -> generator.generateSOQLQuery(org.apache.camel.salesforce.dto.Account.class, ""))
                .isInstanceOf(RuntimeException.class);
    }

    private static List<String> fields(String query) {
        String select = query.substring("SELECT ".length(), query.indexOf(" FROM "));
        return Arrays.asList(select.split(", "));
    }
}
