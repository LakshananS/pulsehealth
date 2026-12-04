package lk.ousl.pulsehealth.model;

import java.time.Instant;
import java.util.UUID;

/**
 * A patient-safety alert. In phase 1 it is logged to Redis; in phase 2 it is
 * published to the Service Bus topic "alerts" for alert-service.
 *
 * @param latencyMs time from the device taking the reading to the processor raising
 *                  the alert. This is the number the sub-second SLO is judged on.
 */
public record Alert(
        String id,
        AlertType type,
        Severity severity,
        String patientRef,
        String deviceId,
        String hospitalId,
        int news2Total,
        String detail,
        String readingTs,
        String detectedAt,
        long latencyMs
) {

    public static Alert of(AlertType type, Severity severity, VitalReading r, int news2Total, String detail) {
        Instant now = Instant.now();
        long latency = -1;
        String readingTs = r == null ? null : r.ts();
        if (readingTs != null) {
            try {
                latency = now.toEpochMilli() - Instant.parse(readingTs).toEpochMilli();
            } catch (RuntimeException ignored) {
                // leave latency unknown
            }
        }
        return new Alert(UUID.randomUUID().toString(), type, severity,
                r == null ? null : r.patientRef(),
                r == null ? null : r.deviceId(),
                r == null ? null : r.hospitalId(),
                news2Total, detail, readingTs, now.toString(), latency);
    }
}
