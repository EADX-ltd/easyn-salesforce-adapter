package com.eadx.salesforce.common.logging;

import com.eadx.salesforce.common.error.AdapterRuntimeException;
import org.apache.camel.Exchange;
import org.apache.commons.lang3.StringUtils;

import java.util.Objects;

/**
 * Builds one structured "flow" log line. Usage:
 *
 * <pre>
 * log.info(FlowLogFormatter.withDefaults()
 *         .iface(FlowInterface.SALESFORCE_ADAPTER)
 *         .step(Step.RECEIVE_FROM_SF)
 *         .pkey(id)
 *         .state(State.IN_PROGRESS)
 *         .message("...")
 *         .toProperties()
 *         .addProperty("TYPE", "Account")
 *         .done(exchange));
 * </pre>
 *
 * produces
 *
 * <pre>
 * flowInfo=PROCESSING, exchangeId=ID-1, message="#HLS# IID: SALESFORCE_ADAPTER, STEP: RECEIVE_FROM_SF, PKEY: 001,
 * STATE: IN_PROGRESS, MSG0: ..., PROPS: TYPE: Account #HLE#"
 * </pre>
 *
 * The {@code #HLS#}/{@code #HLE#} markers delimit the part meant for log parsing. {@link #done()} without an exchange
 * writes the literal {@code exchangeId=${exchangeId}} (for Camel's simple language in {@code .log(...)}).
 * Blank primary keys, messages and property names/values are rejected with {@link AdapterRuntimeException}.
 */
public final class FlowLogFormatter {

    private static final String SEPARATOR = ", ";
    private static final String KV_SEPARATOR = ": ";

    private final StringBuilder line = new StringBuilder("#HLS# ");
    private final StringBuilder properties = new StringBuilder();
    private State lastState;

    private FlowLogFormatter() {
    }

    public static FlowLogFormatter withDefaults() {
        return new FlowLogFormatter();
    }

    public FlowLogFormatter iface(FlowInterface iface) {
        return append("IID", Objects.requireNonNull(iface));
    }

    public FlowLogFormatter step(Step step) {
        return append("STEP", Objects.requireNonNull(step));
    }

    public FlowLogFormatter pkey(CharSequence pkey) {
        return append("PKEY", requireNotBlank(pkey, "Primary key can not be blank"));
    }

    public FlowLogFormatter state(State state) {
        lastState = Objects.requireNonNull(state);
        return append("STATE", state);
    }

    public FlowLogFormatter message(String message) {
        return append("MSG0", requireNotBlank(message, "Message can not be blank"));
    }

    /** Starts the {@code PROPS:} section; reads nicely in call chains, has no other effect. */
    public FlowLogFormatter toProperties() {
        return this;
    }

    public FlowLogFormatter addProperty(String name, String value) {
        requireNotBlank(name, "Property name can not be blank");
        requireNotBlank(value, "Property value can not be blank");
        properties.append(name).append(KV_SEPARATOR).append(value).append(SEPARATOR);
        return this;
    }

    /** The finished line, with {@code exchangeId=${exchangeId}} for Camel to resolve. */
    public String done() {
        return String.format("flowInfo=%s, exchangeId=${exchangeId}, message=\"%s\"", flowInfo(), body());
    }

    /** The finished line for the given exchange. */
    public String done(Exchange exchange) {
        if (exchange == null) {
            return done();
        }
        return String.format("flowInfo=%s, exchangeId=%s, message=\"%s\"", flowInfo(), exchange.getExchangeId(), body());
    }

    private FlowLogFormatter append(String key, Object value) {
        line.append(key).append(KV_SEPARATOR).append(value).append(SEPARATOR);
        return this;
    }

    private FlowInfo flowInfo() {
        // a line always has a state: the call chain is iface, step, pkey, state, message
        return Objects.requireNonNull(lastState, "state(...) was not called").getFlowInfo();
    }

    private String body() {
        // "..., PROPS: a: 1, b: 2, " -> drop the trailing separator (with no properties this also eats "PROPS: "'s
        // ": ", giving "..., PROPS #HLE#" - kept as-is, log parsers may rely on it)
        StringBuilder result = new StringBuilder(line).append("PROPS: ").append(properties);
        result.setLength(result.length() - SEPARATOR.length());
        return result.append(" #HLE#").toString();
    }

    private static <T extends CharSequence> T requireNotBlank(T value, String message) {
        if (StringUtils.isBlank(value)) {
            throw AdapterRuntimeException.withMessage(message);
        }
        return value;
    }
}
