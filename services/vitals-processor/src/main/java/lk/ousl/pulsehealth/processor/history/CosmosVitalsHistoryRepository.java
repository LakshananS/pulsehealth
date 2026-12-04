package lk.ousl.pulsehealth.processor.history;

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
import java.util.List;
import java.util.Map;

/**
 * Cosmos DB for NoSQL, container "vitals", partition key /patientRef.
 *
 * Partition key choice, from first principles: every dashboard query is "one
 * patient, a time window", so partitioning by patient makes each query hit a
 * single partition (cheap, fast), and writes spread evenly across thousands of
 * patients (no hot partition).
 */
@Component
@ConditionalOnProperty(name = "pulse.cosmos.enabled", havingValue = "true", matchIfMissing = true)
public class CosmosVitalsHistoryRepository implements VitalsHistoryRepository, AutoCloseable {

    private static final Logger log = LoggerFactory.getLogger(CosmosVitalsHistoryRepository.class);

    private final CosmosClient client;
    private final CosmosContainer container;

    public CosmosVitalsHistoryRepository(
            @Value("${pulse.cosmos.endpoint}") String endpoint,
            @Value("${pulse.cosmos.key:}") String key,
            @Value("${pulse.cosmos.database:pulse}") String database,
            @Value("${pulse.cosmos.vitals-container:vitals}") String containerName,
            @Value("${pulse.cosmos.create-containers:false}") boolean create,
            @Value("${pulse.cosmos.vitals-ttl-seconds:2592000}") int ttlSeconds) {
        this.client = AzureClients.cosmos(endpoint, key);
        if (create) {
            // Local emulator only. In Azure, OpenTofu creates database + containers
            // (the managed identity has data-plane rights only, by design).
            client.createDatabaseIfNotExists(database);
            CosmosContainerProperties props = new CosmosContainerProperties(containerName, "/patientRef");
            props.setDefaultTimeToLiveInSeconds(ttlSeconds);
            client.getDatabase(database).createContainerIfNotExists(props);
        }
        this.container = client.getDatabase(database).getContainer(containerName);
        log.info("Cosmos history repository ready: {}/{}", database, containerName);
    }

    @Override
    public void upsertAll(List<Map<String, Object>> documents) {
        for (Map<String, Object> d : documents) {
            container.upsertItem(d, new PartitionKey((String) d.get("patientRef")), new CosmosItemRequestOptions());
        }
    }

    @Override
    @SuppressWarnings({"rawtypes", "unchecked"})
    public List<Map<String, Object>> query(String patientRef, String fromIso, String toIso, int max) {
        SqlQuerySpec q = new SqlQuerySpec(
                "SELECT * FROM c WHERE c.patientRef = @p AND c.minute >= @from AND c.minute <= @to ORDER BY c.minute DESC",
                List.of(new SqlParameter("@p", patientRef),
                        new SqlParameter("@from", fromIso),
                        new SqlParameter("@to", toIso)));
        CosmosQueryRequestOptions opts = new CosmosQueryRequestOptions();
        opts.setPartitionKey(new PartitionKey(patientRef));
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
