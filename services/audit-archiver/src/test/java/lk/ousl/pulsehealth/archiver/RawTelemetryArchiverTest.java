package lk.ousl.pulsehealth.archiver;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;

class RawTelemetryArchiverTest {

    @Test
    void extractsHospitalForThePath() {
        assertEquals("h03", RawTelemetryArchiver.hospitalOf("{\"deviceId\":\"bm-1\",\"hospitalId\":\"h03\",\"hr\":80}"));
    }

    @Test
    void unknownWhenMissingOrMalicious() {
        assertEquals("unknown", RawTelemetryArchiver.hospitalOf("{\"hr\":80}"));
        assertEquals("unknown", RawTelemetryArchiver.hospitalOf(null));
        // a path-traversal attempt must never become a blob path
        assertEquals("unknown", RawTelemetryArchiver.hospitalOf("{\"hospitalId\":\"../../etc\"}"));
    }
}
