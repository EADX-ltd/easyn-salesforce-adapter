package com.eadx.salesforce.adapter.routes.base;

/**
 * A REST trigger request that cannot be served, e.g. an unknown SObject or an invalid record id. Answered with
 * {@link #getStatus()} and the message as plain text; the message never repeats the request values.
 */
public class TriggerRequestException extends RuntimeException {

    private final int status;

    public TriggerRequestException(int status, String message) {
        super(message);
        this.status = status;
    }

    public int getStatus() {
        return status;
    }
}
