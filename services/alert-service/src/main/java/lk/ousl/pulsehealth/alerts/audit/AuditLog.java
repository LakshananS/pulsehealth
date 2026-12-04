package lk.ousl.pulsehealth.alerts.audit;

import java.util.Map;

/** The 7-year, write-once record of who knew what, and when. */
public interface AuditLog {
    void record(String event, Map<String, String> alert, String actor);
}
