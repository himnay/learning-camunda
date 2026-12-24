package com.learning.camunda8.worker;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import io.camunda.client.api.response.ActivatedJob;
import java.util.Map;
import org.junit.jupiter.api.Test;

class ChargePaymentWorkerTest {

    private final ChargePaymentWorker worker = new ChargePaymentWorker();

    @Test
    void aRepeatedJobGetsTheSamePaymentId() {
        ActivatedJob job = job(4711);

        assertThat(worker.chargePayment(job)).isEqualTo(worker.chargePayment(job));
        assertThat(worker.chargePayment(job)).isNotEqualTo(worker.chargePayment(job(4712)));
    }

    private static ActivatedJob job(long key) {
        ActivatedJob job = mock(ActivatedJob.class);
        when(job.getKey()).thenReturn(key);
        when(job.getVariablesAsMap()).thenReturn(Map.of("orderId", "order-1", "amount", 42.0));
        return job;
    }
}
