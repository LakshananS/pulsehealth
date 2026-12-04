package lk.ousl.pulsehealth.archiver;

import com.azure.messaging.eventhubs.EventProcessorClient;
import com.azure.messaging.eventhubs.EventProcessorClientBuilder;
import com.azure.messaging.eventhubs.checkpointstore.blob.BlobCheckpointStore;
import com.azure.messaging.eventhubs.models.EventContext;
import com.azure.storage.blob.BlobContainerAsyncClient;
import com.azure.storage.blob.BlobServiceClientBuilder;
import io.micrometer.core.instrument.MeterRegistry;
import lk.ousl.pulsehealth.azure.AzureClients;
import lk.ousl.pulsehealth.azure.GzipNdjsonBlobWriter;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.event.EventListener;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import jakarta.annotation.PreDestroy;
import java.time.Instant;
import java.time.ZoneOffset;
import java.time.format.DateTimeFormatter;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Archives EVERY raw reading, unchanged, to Blob container "telemetry-raw":
 *
 *   telemetry-raw/{hospitalId}/{yyyy}/{MM}/{dd}/{HH}/part-....ndjson.gz
 *
 * It reads the same event hub as vitals-processor but through its own consumer
 * group ("archiver"), so it has its own position in the stream and can never slow
 * down or be slowed down by the alert path.
 *
 * The key correctness rule: checkpoint ONLY AFTER the batch is safely in Blob.
 * If we checkpointed first and then crashed, those readings would be lost for
 * good. This way a crash means replaying a few minutes, never a gap.
 * That's why this service uses the SDK's EventProcessorClient directly: we need
 * to control exactly when the checkpoint happens.
 */
@Component
public class RawTelemetryArchiver {

    private static final Logger log = LoggerFactory.getLogger(RawTelemetryArchiver.class);
    private static final Pattern HOSPITAL = Pattern.compile("\"hospitalId\"\\s*:\\s*\"([A-Za-z0-9_-]{1,32})\"");
    private static final DateTimeFormatter PATH = DateTimeFormatter.ofPattern("yyyy/MM/dd/HH").withZone(ZoneOffset.UTC);

    private final EventProcessorClient processor;
    private final GzipNdjsonBlobWriter writer;
    private final MeterRegistry meters;
    /** Last event seen per partition since the previous flush: what we checkpoint after a flush. */
    private final Map<String, EventContext> lastPerPartition = new ConcurrentHashMap<>();

    public RawTelemetryArchiver(
            @Value("${pulse.eventhubs.connection-string:}") String ehConnection,
            @Value("${pulse.eventhubs.namespace:}") String ehNamespace,
            @Value("${pulse.eventhubs.event-hub:telemetry}") String eventHub,
            @Value("${pulse.eventhubs.consumer-group:archiver}") String consumerGroup,
            @Value("${pulse.storage.connection-string:}") String storageConnection,
            @Value("${pulse.storage.account-url:}") String accountUrl,
            @Value("${pulse.storage.raw-container:telemetry-raw}") String rawContainer,
            @Value("${pulse.storage.checkpoint-container:archiver-checkpoints}") String checkpointContainer,
            @Value("${pulse.storage.create-containers:false}") boolean create,
            MeterRegistry meters) {
        this.meters = meters;
        this.writer = new GzipNdjsonBlobWriter(
                AzureClients.blobContainer(storageConnection, accountUrl, rawContainer, create));

        // Checkpoints live in their own container, separate from the archive itself
        AzureClients.blobContainer(storageConnection, accountUrl, checkpointContainer, create);
        BlobServiceClientBuilder sb = new BlobServiceClientBuilder();
        if (AzureClients.hasText(storageConnection)) {
            sb.connectionString(storageConnection);
        } else {
            sb.endpoint(accountUrl).credential(AzureClients.credential());
        }
        BlobContainerAsyncClient checkpoints = sb.buildAsyncClient().getBlobContainerAsyncClient(checkpointContainer);

        EventProcessorClientBuilder b = new EventProcessorClientBuilder()
                .consumerGroup(consumerGroup)
                .checkpointStore(new BlobCheckpointStore(checkpoints))
                .processEvent(this::onEvent)
                .processError(err -> log.error("Event Hubs error on partition {}: {}",
                        err.getPartitionContext().getPartitionId(), err.getThrowable().getMessage()));
        if (AzureClients.hasText(ehConnection)) {
            b.connectionString(ehConnection, eventHub);
        } else {
            b.credential(ehNamespace, eventHub, AzureClients.credential());
        }
        this.processor = b.buildEventProcessorClient();
    }

    @EventListener(ApplicationReadyEvent.class)
    public void start() {
        processor.start();
        log.info("Archiver started");
    }

    void onEvent(EventContext ctx) {
        String body = ctx.getEventData().getBodyAsString();
        Instant enqueued = ctx.getEventData().getEnqueuedTime();
        String key = hospitalOf(body) + "/" + PATH.format(enqueued == null ? Instant.now() : enqueued);
        writer.add(key, body);
        lastPerPartition.put(ctx.getPartitionContext().getPartitionId(), ctx);
        meters.counter("archiver.readings.buffered").increment();
    }

    /** Flush to Blob, THEN checkpoint. Interval: pulse.archiver.flush-ms (5 min in Azure, 30 s locally). */
    @Scheduled(fixedDelayString = "${pulse.archiver.flush-ms:300000}")
    public synchronized void flushAndCheckpoint() {
        Map<String, EventContext> toCheckpoint = Map.copyOf(lastPerPartition);
        try {
            int n = writer.flush();
            if (n == 0) {
                return;
            }
            for (EventContext ctx : toCheckpoint.values()) {
                ctx.updateCheckpoint();
                lastPerPartition.remove(ctx.getPartitionContext().getPartitionId(), ctx);
            }
            meters.counter("archiver.readings.archived").increment(n);
            log.info("Archived {} readings, checkpointed {} partition(s)", n, toCheckpoint.size());
        } catch (RuntimeException e) {
            // No checkpoint: on restart these readings are replayed, never lost
            meters.counter("archiver.flush.failures").increment();
            log.error("Archive flush failed, will retry: {}", e.getMessage());
        }
    }

    @PreDestroy
    public void stop() {
        processor.stop();
        flushAndCheckpoint();
    }

    static String hospitalOf(String json) {
        Matcher m = HOSPITAL.matcher(json == null ? "" : json);
        return m.find() ? m.group(1) : "unknown";
    }
}
