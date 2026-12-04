package lk.ousl.pulsehealth.model;

/**
 * Clinical risk bands from NEWS2.
 * NONE and LOW never raise an alert; MEDIUM and HIGH do.
 */
public enum Severity {
    NONE,    // aggregate 0
    LOW,     // aggregate 1-4
    MEDIUM,  // aggregate 5-6, or any single parameter scoring 3
    HIGH;    // aggregate 7 or more

    public boolean raisesAlert() {
        return this == MEDIUM || this == HIGH;
    }
}
