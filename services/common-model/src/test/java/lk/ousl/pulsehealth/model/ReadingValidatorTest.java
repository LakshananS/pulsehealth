package lk.ousl.pulsehealth.model;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ReadingValidatorTest {

    @Test
    void validReadingHasNoErrors() {
        VitalReading r = new VitalReading("bm-1", "p-1", "h01", 5L, "2026-12-04T08:15:03.120Z",
                80, 97, 16, 120, 36.9, "A", false);
        assertTrue(ReadingValidator.schemaErrors(r).isEmpty());
        assertTrue(ReadingValidator.plausibilityErrors(r).isEmpty());
    }

    @Test
    void missingIdsAndBadTimeAreSchemaErrors() {
        VitalReading r = new VitalReading("", null, "h01", 5L, "yesterday",
                80, 97, 16, null, null, "A", false);
        assertEquals(3, ReadingValidator.schemaErrors(r).size());
    }

    @Test
    void zeroHeartRateIsImplausibleNotClinical() {
        VitalReading r = new VitalReading("bm-1", "p-1", "h01", 5L, "2026-12-04T08:15:03Z",
                0, 97, 16, 120, 36.9, "A", false);
        assertTrue(ReadingValidator.schemaErrors(r).isEmpty());
        assertEquals(1, ReadingValidator.plausibilityErrors(r).size());
    }
}
