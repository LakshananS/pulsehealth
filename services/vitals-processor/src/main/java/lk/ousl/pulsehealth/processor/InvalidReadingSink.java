package lk.ousl.pulsehealth.processor;

import lk.ousl.pulsehealth.model.VitalReading;

import java.util.List;

/** Where unusable readings go (Service Bus queue "telemetry-invalid" in phase 2+). */
public interface InvalidReadingSink {
    void reject(VitalReading reading, List<String> reasons);
}
