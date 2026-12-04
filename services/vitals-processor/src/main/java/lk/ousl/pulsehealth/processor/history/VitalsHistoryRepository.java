package lk.ousl.pulsehealth.processor.history;

import java.util.List;
import java.util.Map;

/** Warm tier: 1-minute aggregates and alert-context readings, 30-day TTL. */
public interface VitalsHistoryRepository {

    void upsertAll(List<Map<String, Object>> documents);

    List<Map<String, Object>> query(String patientRef, String fromIso, String toIso, int max);
}
