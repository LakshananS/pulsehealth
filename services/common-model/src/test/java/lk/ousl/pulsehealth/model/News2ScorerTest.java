package lk.ousl.pulsehealth.model;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class News2ScorerTest {

    private static VitalReading reading(Integer hr, Integer spo2, Integer rr, Integer sbp, Double t, String avpu) {
        return new VitalReading("bm-1", "p-1", "h01", 1L, "2026-12-04T08:15:03Z",
                hr, spo2, rr, sbp, t, avpu, false);
    }

    @Test
    void healthyAdultScoresZero() {
        News2Result r = News2Scorer.score(reading(72, 98, 16, 120, 36.8, "A"));
        assertEquals(0, r.total());
        assertEquals(Severity.NONE, r.severity());
        assertFalse(r.severity().raisesAlert());
    }

    @Test
    void designDocExampleIsHigh() {
        // hr118=2, spo2 89=3, rr24=2, sbp92=2, temp38.4=1, A=0 -> 10
        News2Result r = News2Scorer.score(reading(118, 89, 24, 92, 38.4, "A"));
        assertEquals(10, r.total());
        assertEquals(Severity.HIGH, r.severity());
        assertTrue(r.severity().raisesAlert());
    }

    @Test
    void singleRedScoreIsMediumEvenWithLowTotal() {
        // only spo2 89 scores (3): total 3, but a single 3 is a red flag
        News2Result r = News2Scorer.score(reading(72, 89, 16, 120, 36.8, "A"));
        assertEquals(3, r.total());
        assertEquals(Severity.MEDIUM, r.severity());
    }

    @Test
    void newConfusionScoresThree() {
        News2Result r = News2Scorer.score(reading(72, 98, 16, 120, 36.8, "C"));
        assertEquals(3, r.maxSingle());
        assertEquals(Severity.MEDIUM, r.severity());
    }

    @Test
    void missingParametersAreCountedNotPunished() {
        News2Result r = News2Scorer.score(reading(72, 98, 16, null, null, "A"));
        assertEquals(0, r.total());
        assertEquals(2, r.missingParams());
    }

    @Test
    void bandBoundaries() {
        assertEquals(Severity.LOW, News2Scorer.band(4, 2));
        assertEquals(Severity.MEDIUM, News2Scorer.band(5, 2));
        assertEquals(Severity.MEDIUM, News2Scorer.band(6, 2));
        assertEquals(Severity.HIGH, News2Scorer.band(7, 2));
    }

    @Test
    void parameterEdges() {
        assertEquals(3, News2Scorer.respiration(8));
        assertEquals(1, News2Scorer.respiration(9));
        assertEquals(0, News2Scorer.respiration(20));
        assertEquals(2, News2Scorer.respiration(21));
        assertEquals(3, News2Scorer.respiration(25));
        assertEquals(1, News2Scorer.pulse(50));
        assertEquals(0, News2Scorer.pulse(51));
        assertEquals(3, News2Scorer.pulse(131));
        assertEquals(3, News2Scorer.systolic(220));
        assertEquals(1, News2Scorer.temperature(36.0));
        assertEquals(0, News2Scorer.temperature(36.1));
        assertEquals(2, News2Scorer.temperature(39.1));
    }
}
