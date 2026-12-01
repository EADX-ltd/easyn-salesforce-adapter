package com.eadx.salesforce.common.util;

import org.junit.jupiter.api.Test;

import java.io.IOException;

import static org.assertj.core.api.Assertions.assertThat;

class ExecutionTest {

    @Test
    void returnsTheResult() {
        assertThat(Execution.callCatching(() -> "value", () -> "fallback")).isEqualTo("value");
    }

    @Test
    void returnsTheFallbackWhenTheCallThrows() {
        assertThat(Execution.<String>callCatching(() -> {
            throw new IOException("boom");
        }, () -> "fallback")).isEqualTo("fallback");
    }
}
