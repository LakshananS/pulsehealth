package lk.ousl.pulsehealth.model;

/**
 * National Early Warning Score 2 (NEWS2, Royal College of Physicians, 2017), SpO2 scale 1.
 *
 * First principle: we use a published clinical score instead of inventing thresholds,
 * so every alert can be explained and defended. The bands below are for a student
 * demo only; a real deployment needs clinical sign-off.
 *
 * This class is pure (no I/O, no state), so it is fast enough for the alert path
 * and trivially unit-testable.
 */
public final class News2Scorer {

    private News2Scorer() {
    }

    public static News2Result score(VitalReading r) {
        int missing = 0;
        int[] parts = new int[7];

        if (r.rr() == null) missing++; else parts[0] = respiration(r.rr());
        if (r.spo2() == null) missing++; else parts[1] = spo2Scale1(r.spo2());
        parts[2] = Boolean.TRUE.equals(r.onOxygen()) ? 2 : 0;
        if (r.sysBp() == null) missing++; else parts[3] = systolic(r.sysBp());
        if (r.hr() == null) missing++; else parts[4] = pulse(r.hr());
        if (r.avpu() == null) missing++; else parts[5] = consciousness(r.avpu());
        if (r.tempC() == null) missing++; else parts[6] = temperature(r.tempC());

        int total = 0;
        int maxSingle = 0;
        for (int p : parts) {
            total += p;
            maxSingle = Math.max(maxSingle, p);
        }
        return new News2Result(total, maxSingle, band(total, maxSingle), missing);
    }

    static Severity band(int total, int maxSingle) {
        if (total >= 7) return Severity.HIGH;
        if (total >= 5 || maxSingle == 3) return Severity.MEDIUM;
        if (total >= 1) return Severity.LOW;
        return Severity.NONE;
    }

    static int respiration(int rr) {
        if (rr <= 8) return 3;
        if (rr <= 11) return 1;
        if (rr <= 20) return 0;
        if (rr <= 24) return 2;
        return 3;
    }

    static int spo2Scale1(int spo2) {
        if (spo2 <= 91) return 3;
        if (spo2 <= 93) return 2;
        if (spo2 <= 95) return 1;
        return 0;
    }

    static int systolic(int sbp) {
        if (sbp <= 90) return 3;
        if (sbp <= 100) return 2;
        if (sbp <= 110) return 1;
        if (sbp <= 219) return 0;
        return 3;
    }

    static int pulse(int hr) {
        if (hr <= 40) return 3;
        if (hr <= 50) return 1;
        if (hr <= 90) return 0;
        if (hr <= 110) return 1;
        if (hr <= 130) return 2;
        return 3;
    }

    static int consciousness(String avpu) {
        return "A".equalsIgnoreCase(avpu) ? 0 : 3;
    }

    static int temperature(double t) {
        if (t <= 35.0) return 3;
        if (t <= 36.0) return 1;
        if (t <= 38.0) return 0;
        if (t <= 39.0) return 1;
        return 2;
    }
}
