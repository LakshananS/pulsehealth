package lk.ousl.pulsehealth.model;

public enum AlertType {
    /** NEWS2 says the patient is deteriorating. */
    CLINICAL,
    /** Readings are physically implausible: probably a loose or faulty sensor. */
    DEVICE_CHECK,
    /** A device stopped sending. A silent monitor is itself a safety event. */
    SIGNAL_LOST
}
