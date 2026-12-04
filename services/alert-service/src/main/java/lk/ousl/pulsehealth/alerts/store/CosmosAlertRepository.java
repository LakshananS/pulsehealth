package lk.ousl.pulsehealth.alerts.store;

import com.azure.cosmos.CosmosClient;
import com.azure.cosmos.CosmosContainer;
import com.azure.cosmos.models.CosmosContainerProperties;
import com.azure.cosmos.models.CosmosItemRequestOptions;
import com.azure.cosmos.models.CosmosQueryRequestOptions;
import com.azure.cosmos.models.PartitionKey;
import com.azure.cosmos.models.SqlParameter;
import com.azure.cosmos.models.SqlQuerySpec;
import lk.ousl.pulsehealth.azure.AzureClients;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Partition key /hospitalId: the dashboard question is "alerts for my hospital",
 * so each query stays inside one partition.
 *
 * A failed write is logged, not thrown: Redis already holds the live board and
 * the Blob audit trail holds the legal record, so the dashboard keeps working.
 */
@Component
@ConditionalOnProperty(name = "pulse.cosmos.enabled", havingValue = "true", matchIfMissing = true)
public class CosmosAlertRepository implements AlertRepository, AutoCloseable {

    private static final Logger log = LoggerFactory.getLogger(CosmosAlertRepository.class);
    private final CosmosClient client;
    private final CosmosContainer container;

    public CosmosAlertRepository(
            @Value("${pulse.cosmos.endpoint}") String endpoint,
            @Value("${pulse.cosmos.key:}") String key,
            @Value("${pulse.cosmos.database:pulse}") String database,
            @Value("${pulse.cosmos.alerts-container:alerts}") String containerName,
            @Value("${pulse.cosmos.create-containers:false}") boolean create,
            @Value("${pulse.cosmos.alerts-ttl-seconds:31536000}") int ttlSeconds) {
        this.client = AzureClients.cosmos(endpoint, key);
        if (create) {
            client.createDatabaseIfNotExists(database);
            CosmosContainerProperties props = new CosmosContainerProperties(containerName, "/hospitalId");
            props.setDefaultTimeToLiveInSeconds(ttlSeconds);
            client.getDatabase(database).createContainerIfNotExists(props);
        }
        this.container = client.getDatabase(database).getContainer(containerName);
    }

    @Override
    public void save(Map<String, String> alert) {
        try {
            Map<String, Object> doc = new LinkedHashMap<>(alert);
            container.upsertItem(doc, new PartitionKey(alert.get("hospitalId")), new CosmosItemRequestOptions());
        } catch (RuntimeException e) {
            log.error("Cosmos write failed for alert {}: {}", alert.get("id"), e.getMessage());
        }
    }

    @Override
    @SuppressWarnings({"rawtypes", "unchecked"})
    public List<Map<String, Object>> recent(String hospitalId, int max) {
        SqlQuerySpec q = new SqlQuerySpec(
                "SELECT * FROM c WHERE c.hospitalId = @h ORDER BY c.detectedAt DESC",
                List.of(new SqlParameter("@h", hospitalId)));
        CosmosQueryRequestOptions opts = new CosmosQueryRequestOptions();
        opts.setPartitionKey(new PartitionKey(hospitalId));
        List<Map<String, Object>> out = new ArrayList<>();
        for (Map item : container.queryItems(q, opts, Map.class)) {
            out.add((Map<String, Object>) item);
            if (out.size() >= max) {
                break;
            }
        }
        return out;
    }

    @Override
    public void close() {
        client.close();
    }
}
