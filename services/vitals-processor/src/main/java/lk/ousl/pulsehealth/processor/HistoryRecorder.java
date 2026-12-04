package lk.ousl.pulsehealth.processor;

import lk.ousl.pulsehealth.model.Alert;
import lk.ousl.pulsehealth.model.VitalReading;

/**
 * Feeds the warm tier (Cosmos DB). Implementations must be memory-only on the
 * calling thread: the actual database write happens later, off the alert path.
 */
public interface HistoryRecorder {

    void record(VitalReading reading, int news2Total);

    /** Keep the full raw reading that triggered an alert, for clinical review. */
    void recordAlertContext(VitalReading reading, Alert alert);

    HistoryRecorder NONE = new HistoryRecorder() {
        @Override
        public void record(VitalReading reading, int news2Total) {
        }

        @Override
        public void recordAlertContext(VitalReading reading, Alert alert) {
        }
    };
}
