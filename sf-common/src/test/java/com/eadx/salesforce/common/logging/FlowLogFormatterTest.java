package com.eadx.salesforce.common.logging;

import com.eadx.salesforce.common.error.AdapterRuntimeException;
import org.apache.camel.Exchange;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/**
 * The expected lines are exactly what the previous implementation of this format produced for the same input, so
 * log parsers that rely on the {@code #HLS# ... #HLE#} format keep working.
 */
class FlowLogFormatterTest {

    private static FlowLogFormatter upToMessage(Step step, String pkey, State state, String message) {
        return FlowLogFormatter.withDefaults()
                .iface(FlowInterface.SALESFORCE_ADAPTER)
                .step(step)
                .pkey(pkey)
                .state(state)
                .message(message);
    }

    @Test
    void writesTheExchangeIdAndAllProperties() {
        Exchange exchange = mock(Exchange.class);
        when(exchange.getExchangeId()).thenReturn("EX-1");

        String line = upToMessage(Step.RECEIVE_FROM_SF, "001A", State.IN_PROGRESS, "Fetched 3 records")
                .toProperties()
                .addProperty("TYPE", "Account")
                .addProperty("COUNT", "3")
                .done(exchange);

        assertThat(line).isEqualTo("flowInfo=PROCESSING, exchangeId=EX-1, message=\"#HLS# "
                + "IID: SALESFORCE_ADAPTER, STEP: RECEIVE_FROM_SF, PKEY: 001A, STATE: IN_PROGRESS, "
                + "MSG0: Fetched 3 records, PROPS: TYPE: Account, COUNT: 3 #HLE#\"");
    }

    @Test
    void withoutAnExchangeLeavesTheExchangeIdForCamelToResolve() {
        String line = upToMessage(Step.SEND_TO_KAFKA, "750B", State.FINAL_SUCCESS, "done")
                .toProperties()
                .addProperty("TYPE", "Event")
                .done();

        assertThat(line).isEqualTo("flowInfo=SUCCESS, exchangeId=${exchangeId}, message=\"#HLS# IID: SALESFORCE_ADAPTER, "
                + "STEP: SEND_TO_KAFKA, PKEY: 750B, STATE: FINAL_SUCCESS, MSG0: done, PROPS: TYPE: Event #HLE#\"");
    }

    @Test
    void aNullExchangeIsTheSameAsNoExchange() {
        String line = upToMessage(Step.SEND_TO_SF, "UNKNOWN", State.FINAL_FAILURE, "Critical exception: boom")
                .toProperties()
                .addProperty("TYPE", "User")
                .done(null);

        assertThat(line).isEqualTo("flowInfo=FAILURE, exchangeId=${exchangeId}, message=\"#HLS# IID: SALESFORCE_ADAPTER, "
                + "STEP: SEND_TO_SF, PKEY: UNKNOWN, STATE: FINAL_FAILURE, MSG0: Critical exception: boom, "
                + "PROPS: TYPE: User #HLE#\"");
    }

    @Test
    void withoutPropertiesThePropsLabelLosesItsColon() {
        // Not reachable through the old staged API (it required a property); kept identical to its internals.
        String line = upToMessage(Step.SEND_TO_SF, "1", State.STARTED, "m").toProperties().done();

        assertThat(line).endsWith("MSG0: m, PROPS #HLE#\"");
    }

    @ParameterizedTest
    @CsvSource({
            "STARTED, START",
            "IN_PROGRESS, PROCESSING",
            "FINAL_FAILURE, FAILURE",
            "FINAL_SUCCESS, SUCCESS",
            "IN_SHORT_RETRY, RETRY",
            "IN_LONG_RETRY, RETRY"})
    void eachStateMapsToItsFlowInfo(State state, FlowInfo flowInfo) {
        assertThat(state.getFlowInfo()).isEqualTo(flowInfo);
        assertThat(upToMessage(Step.SEND_TO_SF, "1", state, "m").toProperties().addProperty("a", "b").done())
                .startsWith("flowInfo=" + flowInfo + ", ");
    }

    @Test
    void rejectsABlankPrimaryKey() {
        FlowLogFormatter formatter = FlowLogFormatter.withDefaults().iface(FlowInterface.SALESFORCE_ADAPTER).step(Step.SEND_TO_SF);

        assertThatThrownBy(() -> formatter.pkey(" "))
                .isInstanceOf(AdapterRuntimeException.class)
                .hasMessage("Primary key can not be blank");
    }

    @Test
    void rejectsABlankMessage() {
        FlowLogFormatter formatter = FlowLogFormatter.withDefaults().pkey("x").state(State.STARTED);

        assertThatThrownBy(() -> formatter.message(""))
                .isInstanceOf(AdapterRuntimeException.class)
                .hasMessage("Message can not be blank");
    }

    @Test
    void rejectsABlankPropertyName() {
        assertThatThrownBy(() -> FlowLogFormatter.withDefaults().addProperty("", "v"))
                .isInstanceOf(AdapterRuntimeException.class)
                .hasMessage("Property name can not be blank");
    }

    @Test
    void rejectsABlankPropertyValue() {
        assertThatThrownBy(() -> FlowLogFormatter.withDefaults().addProperty("n", " "))
                .isInstanceOf(AdapterRuntimeException.class)
                .hasMessage("Property value can not be blank");
    }

    @Test
    void rejectsNullEnums() {
        assertThatThrownBy(() -> FlowLogFormatter.withDefaults().iface(null)).isInstanceOf(NullPointerException.class);
        assertThatThrownBy(() -> FlowLogFormatter.withDefaults().step(null)).isInstanceOf(NullPointerException.class);
        assertThatThrownBy(() -> FlowLogFormatter.withDefaults().state(null)).isInstanceOf(NullPointerException.class);
    }

    @Test
    void aLineWithoutAStateCannotBeFinished() {
        FlowLogFormatter formatter = FlowLogFormatter.withDefaults().pkey("x").message("m");

        assertThatThrownBy(formatter::done)
                .isInstanceOf(NullPointerException.class)
                .hasMessage("state(...) was not called");
    }
}
