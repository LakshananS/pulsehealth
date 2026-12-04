package lk.ousl.pulsehealth.alerts.store;

import java.util.List;
import java.util.Map;

/** Durable alert records (Cosmos DB container "alerts", partition key /hospitalId). */
public interface AlertRepository {

    void save(Map<String, String> alert);

    List<Map<String, Object>> recent(String hospitalId, int max);
}
