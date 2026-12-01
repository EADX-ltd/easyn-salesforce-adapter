package com.eadx.salesforce.common.error;

/** Unchecked exception for invalid input or state in the adapter. */
public class AdapterRuntimeException extends RuntimeException {

    private AdapterRuntimeException(String message) {
        super(message);
    }

    public AdapterRuntimeException(String message, Throwable cause) {
        super(message, cause);
    }

    public static AdapterRuntimeException withMessage(String message) {
        return new AdapterRuntimeException(message);
    }

    /** Wraps a checked or unchecked exception, keeping its message. */
    public static AdapterRuntimeException wrap(Throwable cause) {
        return new AdapterRuntimeException(cause.getMessage(), cause);
    }
}
