package com.eadx.salesforce.common.error;

import org.junit.jupiter.api.Test;

import java.io.IOException;

import static org.assertj.core.api.Assertions.assertThat;

class AdapterRuntimeExceptionTest {

    @Test
    void withMessageHasNoCause() {
        AdapterRuntimeException e = AdapterRuntimeException.withMessage("bad input");

        assertThat(e).hasMessage("bad input").hasNoCause();
    }

    @Test
    void wrapKeepsTheMessageAndTheCause() {
        IOException cause = new IOException("disk full");

        assertThat(AdapterRuntimeException.wrap(cause)).hasMessage("disk full").hasCause(cause);
    }

    @Test
    void canBeCreatedWithMessageAndCause() {
        IOException cause = new IOException("x");

        assertThat(new AdapterRuntimeException("y", cause)).hasMessage("y").hasCause(cause);
    }
}
