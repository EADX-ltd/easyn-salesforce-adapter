package com.eadx.salesforce.common.logging;

/** State of a record or job in a flow ({@code STATE: ...}); each state maps to a {@link FlowInfo}. */
public enum State {
    STARTED(FlowInfo.START),
    IN_PROGRESS(FlowInfo.PROCESSING),
    FINAL_FAILURE(FlowInfo.FAILURE),
    FINAL_SUCCESS(FlowInfo.SUCCESS),
    IN_SHORT_RETRY(FlowInfo.RETRY),
    IN_LONG_RETRY(FlowInfo.RETRY);

    private final FlowInfo flowInfo;

    State(FlowInfo flowInfo) {
        this.flowInfo = flowInfo;
    }

    public FlowInfo getFlowInfo() {
        return flowInfo;
    }
}
