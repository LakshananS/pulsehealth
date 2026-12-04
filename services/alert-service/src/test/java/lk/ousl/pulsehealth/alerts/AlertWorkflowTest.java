package lk.ousl.pulsehealth.alerts;

import org.junit.jupiter.api.Test;

import java.time.Instant;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class AlertWorkflowTest {

    @Test
    void endToEndLatencyIsMeasuredFromReadingTime() {
        long ms = AlertWorkflow.endToEndMs(Instant.now().minusMillis(250).toString());
        assertTrue(ms >= 250 && ms < 5_000, "latency was " + ms);
    }

    @Test
    void unparseableTimeGivesUnknownLatency() {
        assertEquals(-1L, AlertWorkflow.endToEndMs("not-a-time"));
        assertEquals(-1L, AlertWorkflow.endToEndMs(null));
    }
}
