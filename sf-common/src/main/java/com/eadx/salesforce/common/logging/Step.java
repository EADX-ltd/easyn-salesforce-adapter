package com.eadx.salesforce.common.logging;

/** Step of a flow ({@code STEP: ...}). */
public enum Step {
    RECEIVE_FROM_SF,
    SEND_TO_SF,
    SEND_TO_KAFKA
}
