package com.eadx.salesforce.common.util;

import lombok.extern.slf4j.Slf4j;
import org.apache.commons.lang3.exception.ExceptionUtils;

import java.util.concurrent.Callable;
import java.util.function.Supplier;

/** Small helpers for calling code that throws checked exceptions. */
@Slf4j
public final class Execution {

    private Execution() {
    }

    /**
     * Returns {@code callable.call()}, or {@code fallback.get()} if it throws. The exception is logged at ERROR
     * with its message ("Exception in callCatching : ...") and not rethrown.
     */
    public static <T> T callCatching(Callable<T> callable, Supplier<T> fallback) {
        try {
            return callable.call();
        } catch (Exception e) {
            log.error("Exception in callCatching : {}", ExceptionUtils.getMessage(e));
            return fallback.get();
        }
    }
}
