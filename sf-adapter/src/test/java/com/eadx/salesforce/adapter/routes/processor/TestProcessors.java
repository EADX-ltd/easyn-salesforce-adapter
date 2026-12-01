package com.eadx.salesforce.adapter.routes.processor;

import com.fasterxml.jackson.databind.ObjectMapper;

/** Exposes the package-private {@link ResultDataProcessor} constructor to tests in other packages. */
public final class TestProcessors {

    private TestProcessors() {
    }

    public static ResultDataProcessor resultDataProcessor(ObjectMapper objectMapper) {
        return new ResultDataProcessor(objectMapper);
    }
}
