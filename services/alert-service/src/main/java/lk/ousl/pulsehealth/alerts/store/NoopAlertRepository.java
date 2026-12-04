package lk.ousl.pulsehealth.alerts.store;

import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;

import java.util.List;
import java.util.Map;

@Component
@ConditionalOnProperty(name = "pulse.cosmos.enabled", havingValue = "false")
public class NoopAlertRepository implements AlertRepository {

    @Override
    public void save(Map<String, String> alert) {
    }

    @Override
    public List<Map<String, Object>> recent(String hospitalId, int max) {
        return List.of();
    }
}
