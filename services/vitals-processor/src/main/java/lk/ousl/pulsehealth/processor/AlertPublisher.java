package lk.ousl.pulsehealth.processor;

import lk.ousl.pulsehealth.model.Alert;

/**
 * Where the alert path hands off an alert. The handler doesn't know or care
 * whether that means Service Bus, Redis or a test list.
 */
public interface AlertPublisher {
    void publish(Alert alert);
}
