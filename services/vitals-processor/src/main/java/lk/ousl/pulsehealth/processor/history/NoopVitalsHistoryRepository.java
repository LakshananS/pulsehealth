package lk.ousl.pulsehealth.processor.history;

import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;

import java.util.List;
import java.util.Map;

/** Used when pulse.cosmos.enabled=false (phase 1 / 2 mode). */
@Component
@ConditionalOnProperty(name = "pulse.cosmos.enabled", havingValue = "false")
public class NoopVitalsHistoryRepository implements VitalsHistoryRepository {

    @Override
    public void upsertAll(List<Map<String, Object>> documents) {
    }

    @Override
    public List<Map<String, Object>> query(String patientRef, String fromIso, String toIso, int max) {
        return List.of();
    }
}
