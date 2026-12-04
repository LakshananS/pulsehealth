package lk.ousl.pulsehealth.model;

import java.time.Instant;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.List;

/**
 * Two layers of validation, kept apart because they lead to different actions:
 *
 *  1. Schema errors (missing id, unparseable time) mean the message is unusable:
 *     it is dead-lettered and counted, never scored.
 *  2. Plausibility errors (heart rate 0 or 400) usually mean a loose sensor:
 *     they raise a DEVICE_CHECK alert for the nurse, not a clinical alert.
 */
public final class ReadingValidator {

    private ReadingValidator() {
    }

    public static List<String> schemaErrors(VitalReading r) {
        List<String> errors = new ArrayList<>();
        if (r == null) {
            errors.add("empty payload");
            return errors;
        }
        if (isBlank(r.deviceId())) errors.add("deviceId missing");
        if (isBlank(r.patientRef())) errors.add("patientRef missing");
        if (isBlank(r.hospitalId())) errors.add("hospitalId missing");
        if (r.seq() == null || r.seq() < 0) errors.add("seq missing or negative");
        if (isBlank(r.ts())) {
            errors.add("ts missing");
        } else {
            try {
                Instant.parse(r.ts());
            } catch (DateTimeParseException e) {
                errors.add("ts is not ISO-8601 UTC");
            }
        }
        if (r.hr() == null && r.spo2() == null && r.rr() == null) {
            errors.add("no core vital (hr, spo2, rr) present");
        }
        return errors;
    }

    public static List<String> plausibilityErrors(VitalReading r) {
        List<String> errors = new ArrayList<>();
        outOfRange(errors, "hr", r.hr(), 20, 300);
        outOfRange(errors, "spo2", r.spo2(), 50, 100);
        outOfRange(errors, "rr", r.rr(), 3, 80);
        outOfRange(errors, "sysBp", r.sysBp(), 40, 300);
        if (r.tempC() != null && (r.tempC() < 25.0 || r.tempC() > 45.0)) {
            errors.add("tempC " + r.tempC() + " outside 25-45");
        }
        return errors;
    }

    private static void outOfRange(List<String> errors, String name, Integer v, int lo, int hi) {
        if (v != null && (v < lo || v > hi)) {
            errors.add(name + " " + v + " outside " + lo + "-" + hi);
        }
    }

    private static boolean isBlank(String s) {
        return s == null || s.isBlank();
    }
}
