package com.eadx.salesforce.adapter.routes.processor;

import com.eadx.salesforce.adapter.exceptions.QueryProcessException;
import com.eadx.salesforce.common.logging.FlowLogFormatter;
import com.eadx.salesforce.common.logging.FlowInterface;
import com.eadx.salesforce.common.logging.State;
import com.eadx.salesforce.common.logging.Step;
import lombok.extern.slf4j.Slf4j;
import org.apache.camel.Exchange;
import org.apache.camel.Processor;
import org.apache.camel.component.salesforce.api.dto.bulkv2.JobStateEnum;
import org.apache.camel.component.salesforce.api.dto.bulkv2.QueryJob;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import static com.eadx.salesforce.adapter.routes.base.BaseRouteBuilder.sObjectName;
import static com.eadx.salesforce.adapter.util.RouteUtils.QUERY_JOB_ID;

/**
 * Judges one Bulk API 2.0 job-status response. The route calls the job-status endpoint, runs this processor, and
 * while {@link #JOB_PENDING} is {@code true} waits {@code retry.call.delay} ms (an asynchronous delay, so no thread is
 * blocked) and polls again with the job id as body. At most {@code max.short.retry} status responses are judged; a
 * failed or aborted job fails at once. A completed job is left as the body.
 */
@Slf4j
@Component
public class ValidationProcessor implements Processor {

    /** Exchange property: {@code true} while the job should be polled again. */
    public static final String JOB_PENDING = "bulkJobPending";
    /** Exchange property: the number of the status response being judged, starting at 1. */
    static final String STATUS_ATTEMPT = "bulkJobStatusAttempt";

    @Value("${max.short.retry}")
    int maxShortRetry;

    @Value("${retry.call.delay}")
    int retryCallDelay;

    /** The delay between two status polls, in milliseconds. */
    public long getRetryCallDelay() {
        return retryCallDelay;
    }

    @Override
    public void process(Exchange exchange) throws Exception {
        Object jobId = exchange.getIn().getHeader(QUERY_JOB_ID);
        int attempt = exchange.getProperty(STATUS_ATTEMPT, 1, Integer.class);
        exchange.setProperty(JOB_PENDING, false);

        QueryJob queryJob = null;
        if (attempt == 1) {
            // the response of the route's own status call
            if (exchange.getIn().getBody() == null) {
                throw new QueryProcessException("JobId: " + jobId + " Body is null");
            }
            queryJob = exchange.getIn().getBody(QueryJob.class);
            if (queryJob == null) {
                return; // not a status response: leave it alone
            }
        } else if (exchange.getIn().getBody() != null) {
            queryJob = exchange.getIn().getBody(QueryJob.class); // an empty poll response still counts as an attempt
        }

        if (queryJob != null) {
            if (attempt > 1) {
                log.info(statusLog(exchange, queryJob.getId(), State.IN_PROGRESS,
                        String.format("Job status: %s attempt: %d", queryJob.getState(), attempt)));
            }
            if (queryJob.getState() == JobStateEnum.JOB_COMPLETE) {
                return;
            }
            failIfTerminal(queryJob);
            if (attempt == 1) {
                log.warn(statusLog(exchange, queryJob.getId(), State.IN_PROGRESS,
                        String.format("Job status: %s and will be retried!", queryJob.getState())));
            }
        }

        if (attempt >= maxShortRetry) {
            String message = "JobId: " + jobId + " max attempts was reached.";
            log.error(statusLog(exchange, String.valueOf(jobId), State.IN_PROGRESS, message));
            throw new QueryProcessException(message);
        }
        if (jobId == null) {
            throw new IllegalArgumentException("JobId must not be null");
        }
        exchange.setProperty(STATUS_ATTEMPT, attempt + 1);
        exchange.setProperty(JOB_PENDING, true);
        exchange.getIn().setBody(jobId.toString());
    }

    /** A failed or aborted job never completes: fail at once instead of polling until max.short.retry. */
    private static void failIfTerminal(QueryJob job) throws QueryProcessException {
        if (job.getState() == JobStateEnum.FAILED || job.getState() == JobStateEnum.ABORTED) {
            throw new QueryProcessException("JobId: " + job.getId() + " ended in state " + job.getState());
        }
    }

    private static String statusLog(Exchange exchange, String pkey, State state, String message) {
        return FlowLogFormatter.withDefaults()
                .iface(FlowInterface.SALESFORCE_ADAPTER)
                .step(Step.RECEIVE_FROM_SF)
                .pkey(pkey)
                .state(state)
                .message(message)
                .toProperties()
                .addProperty("OBJECT_TYPE", sObjectName(exchange))
                .done(exchange);
    }
}
