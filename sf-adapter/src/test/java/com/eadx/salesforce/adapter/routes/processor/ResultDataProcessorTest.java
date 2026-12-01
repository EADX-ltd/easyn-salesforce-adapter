package com.eadx.salesforce.adapter.routes.processor;

import com.eadx.avro.sf.Account;
import com.eadx.salesforce.adapter.exceptions.QueryProcessException;
import com.eadx.salesforce.adapter.testsupport.TestRouteBuilderContext;
import com.eadx.salesforce.common.json.JacksonConfig;
import org.apache.camel.Exchange;
import org.apache.camel.component.kafka.KafkaConstants;
import org.apache.camel.impl.DefaultCamelContext;
import org.apache.camel.support.DefaultExchange;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.util.List;

import static com.eadx.salesforce.adapter.util.RouteUtils.LIST_OF_SOBJECT_FIELD_NAMES;
import static com.eadx.salesforce.adapter.util.RouteUtils.ROUTE_BUILDER_CONTEXT;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/** Turns one Bulk API CSV row into the SObject's Avro record, mapping columns to fields by position. */
class ResultDataProcessorTest {

    private final ResultDataProcessor processor = new ResultDataProcessor(new JacksonConfig().defaultObjectMapper());
    private final Exchange exchange = new DefaultExchange(new DefaultCamelContext());

    @BeforeEach
    void setUp() {
        exchange.setProperty(ROUTE_BUILDER_CONTEXT, TestRouteBuilderContext.account());
        exchange.setProperty(LIST_OF_SOBJECT_FIELD_NAMES, List.of("Id", "Name"));
    }

    @Test
    void mapsColumnsByPositionAndKeysTheMessageByRecordId() throws Exception {
        exchange.getIn().setBody(List.of("001A", "Acme"));

        processor.process(exchange);

        Account account = exchange.getIn().getBody(Account.class);
        assertThat(account.getId()).isEqualTo("001A");
        assertThat(account.getName()).isEqualTo("Acme");
        assertThat(exchange.getIn().getHeader(KafkaConstants.KEY)).isEqualTo("001A");
    }

    @Test
    void emptyCellBecomesNull() throws Exception {
        exchange.getIn().setBody(List.of("001A", ""));

        processor.process(exchange);

        assertThat(exchange.getIn().getBody(Account.class).getName()).isNull();
    }

    @Test
    void rowWithFewerColumnsThanFieldsFailsWithTheCountsAndTheCause() {
        exchange.getIn().setBody(List.of("001A"));

        assertThatThrownBy(() -> processor.process(exchange))
                .isInstanceOf(QueryProcessException.class)
                .hasMessage("Bulk result row has 1 columns for 2 fields")
                .hasCauseInstanceOf(IndexOutOfBoundsException.class);
    }
}
