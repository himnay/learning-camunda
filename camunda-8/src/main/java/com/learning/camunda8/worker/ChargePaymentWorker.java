package com.learning.camunda8.worker;

import io.camunda.client.api.response.ActivatedJob;
import io.camunda.client.annotation.JobWorker;
import java.util.Map;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

/**
 * Worker for the "charge-payment" task type.
 *
 * Demonstrates the auto-complete style: the returned map is merged into the
 * process variables and the job is completed by the SDK.
 *
 * Camunda delivers a job again if the worker fails or doesn't answer in time, so the same order
 * may be charged twice. The job key stays the same on every attempt. Used as the payment id, it
 * lets a payment provider recognise the repeated request and not charge again.
 */
@Component
public class ChargePaymentWorker {

    private static final Logger log = LoggerFactory.getLogger(ChargePaymentWorker.class);

    @JobWorker(type = "charge-payment")
    public Map<String, Object> chargePayment(final ActivatedJob job) {
        final Map<String, Object> variables = job.getVariablesAsMap();
        final String paymentId = "payment-" + job.getKey();

        log.info("[charge-payment] job {} charging {} for order {} -> paymentId {}",
                job.getKey(), variables.get("amount"), variables.get("orderId"), paymentId);

        return Map.of("paymentId", paymentId);
    }
}
