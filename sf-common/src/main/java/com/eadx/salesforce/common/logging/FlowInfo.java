package com.eadx.salesforce.common.logging;

/** Coarse flow status written as {@code flowInfo=...} at the start of every flow log line. */
public enum FlowInfo {
    START,
    SUCCESS,
    PROCESSING,
    FAILURE,
    RETRY
}
