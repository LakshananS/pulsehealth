package lk.ousl.pulsehealth.processor.alerts;

import lk.ousl.pulsehealth.model.Alert;

/** One destination for alerts. FanOutAlertPublisher calls every sink in @Order. */
public interface AlertSink {
    void accept(Alert alert);
}
