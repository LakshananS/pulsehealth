package lk.ousl.pulsehealth.model;

/**
 * One reading from a bedside monitor or wearable: the message contract on Event Hubs.
 *
 * Privacy by design: there is no name or medical record number here, only a
 * pseudonymous patientRef. The mapping to a real patient stays in the hospital EHR.
 *
 * Wrapper types (Integer, Double) are used on purpose: a wearable may not measure
 * blood pressure, and "not measured" (null) must not be confused with 0.
 */
public record VitalReading(
        String deviceId,
        String patientRef,
        String hospitalId,
        Long seq,          // per-device sequence number, used to drop duplicates
        String ts,         // ISO-8601 UTC time the device took the reading
        Integer hr,        // heart rate, beats/min
        Integer spo2,      // oxygen saturation, %
        Integer rr,        // respiration rate, breaths/min
        Integer sysBp,     // systolic blood pressure, mmHg
        Double tempC,      // temperature, Celsius
        String avpu,       // consciousness: A, C (new confusion), V, P, U
        Boolean onOxygen   // receiving supplemental oxygen
) {
}
