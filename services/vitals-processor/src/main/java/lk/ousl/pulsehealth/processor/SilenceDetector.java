package lk.ousl.pulsehealth.processor;

import lk.ousl.pulsehealth.model.Alert;
import lk.ousl.pulsehealth.model.AlertType;
import lk.ousl.pulsehealth.model.Severity;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import java.time.Clock;
import java.time.Instant;
import java.util.UUID;

/**
 * A monitor that stops sending is a safety event: the patient might be fine,
 * or the patient might have pulled the sensor off while deteriorating.
 * Every 5 s we look for devices silent longer than the threshold (15 s = 5 missed readings).
 *
 * With several replicas, each one runs this sweep; the "silent:flagged" set in Redis
 * makes sure only one SIGNAL_LOST alert is raised per silence.
 */
@Component
public class SilenceDetector {

    private final HotStateStore store;
    private final AlertPublisher alerts;
    private final Clock clock;
    private final long thresholdMs;

    public SilenceDetector(HotStateStore store, AlertPublisher alerts, Clock clock,
                           @Value("${pulse.silence-threshold-ms:15000}") long thresholdMs) {
        this.store = store;
        this.alerts = alerts;
        this.clock = clock;
        this.thresholdMs = thresholdMs;
    }

    @Scheduled(fixedDelayString = "${pulse.silence-sweep-ms:5000}")
    public void sweep() {
        long cutoff = clock.millis() - thresholdMs;
        for (String deviceId : store.devicesSilentSince(cutoff)) {
            if (store.flagSilent(deviceId)) {
                String patient = store.patientOf(deviceId);
                alerts.publish(new Alert(UUID.randomUUID().toString(), AlertType.SIGNAL_LOST, Severity.MEDIUM,
                        patient, deviceId, store.hospitalOf(deviceId), 0,
                        "No reading for more than " + thresholdMs / 1000 + " s",
                        null, Instant.now(clock).toString(), -1));
            }
        }
    }
}
