package com.eadx.salesforce.adapter.exceptions;

public class QueryProcessException extends RuntimeException {
    public QueryProcessException(String message) {
        super(message);
    }

    public QueryProcessException(String message, Throwable cause) {
        super(message, cause);
    }
}
