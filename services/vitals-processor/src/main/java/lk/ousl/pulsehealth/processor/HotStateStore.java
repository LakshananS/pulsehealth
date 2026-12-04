package lk.ousl.pulsehealth.processor;

import lk.ousl.pulsehealth.model.Alert;
import lk.ousl.pulsehealth.model.VitalReading;

import java.time.Duration;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Everything the alert path needs to remember, behind an interface.
 *
 * Why an interface: the real implementation is Redis, but unit tests use an
 * in-memory fake, so the alert logic can be tested in milliseconds without Docker.
 */
public interface HotStateStore {

    /** Returns true the first time a key is seen within ttl, false for repeats. */
    boolean firstTime(String key, Duration ttl);

    void saveLatest(VitalReading r, int news2Total, String severity);

    Map<String, String> latest(String patientRef);

    void markSeen(String deviceId, String patientRef, String hospitalId, long epochMillis);

    /** Devices whose last reading is older than cutoffEpochMillis. */
    Set<String> devicesSilentSince(long cutoffEpochMillis);

    String patientOf(String deviceId);

    String hospitalOf(String deviceId);

    /** Remembers that we already raised SIGNAL_LOST for this device; true if newly flagged. */
    boolean flagSilent(String deviceId);

    void clearSilent(String deviceId);

    void recordAlert(Alert alert);

    List<Map<String, String>> recentAlerts(int max);
}
