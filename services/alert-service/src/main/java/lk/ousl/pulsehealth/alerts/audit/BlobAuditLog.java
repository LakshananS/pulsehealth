package lk.ousl.pulsehealth.alerts.audit;

import io.micrometer.core.instrument.MeterRegistry;
import lk.ousl.pulsehealth.azure.AzureClients;
import lk.ousl.pulsehealth.azure.GzipNdjsonBlobWriter;
import lk.ousl.pulsehealth.azure.Json;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import jakarta.annotation.PreDestroy;
import java.time.Instant;
import java.time.ZoneOffset;
import java.time.format.DateTimeFormatter;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Audit events go to Blob container "audit", which has a time-based immutability
 * (WORM) policy in Azure: once written, a part file cannot be changed or deleted
 * until the retention period ends, not even by an administrator.
 *
 * Layout:  audit/{yyyy}/{MM}/{dd}/{HH}/part-....ndjson.gz   (one JSON event per line)
 */
@Component
@ConditionalOnProperty(name = "pulse.audit.enabled", havingValue = "true", matchIfMissing = true)
public class BlobAuditLog implements AuditLog {

    private static final Logger log = LoggerFactory.getLogger(BlobAuditLog.class);
    private static final DateTimeFormatter PATH = DateTimeFormatter.ofPattern("yyyy/MM/dd/HH").withZone(ZoneOffset.UTC);

    private final GzipNdjsonBlobWriter writer;
    private final MeterRegistry meters;

    public BlobAuditLog(@Value("${pulse.storage.connection-string:}") String cs,
                        @Value("${pulse.storage.account-url:}") String accountUrl,
                        @Value("${pulse.storage.audit-container:audit}") String container,
                        @Value("${pulse.storage.create-containers:false}") boolean create,
                        MeterRegistry meters) {
        this.writer = new GzipNdjsonBlobWriter(AzureClients.blobContainer(cs, accountUrl, container, create));
        this.meters = meters;
    }

    @Override
    public void record(String event, Map<String, String> alert, String actor) {
        Instant now = Instant.now();
        Map<String, Object> line = new LinkedHashMap<>();
        line.put("at", now.toString());
        line.put("event", event);
        line.put("actor", actor);
        line.put("alertId", alert.get("id"));
        line.put("type", alert.get("type"));
        line.put("severity", alert.get("severity"));
        line.put("state", alert.get("state"));
        line.put("patientRef", alert.get("patientRef"));
        line.put("hospitalId", alert.get("hospitalId"));
        line.put("deviceId", alert.get("deviceId"));
        line.put("detail", alert.get("detail"));
        writer.add(PATH.format(now), Json.object(line));
    }

    /** Small, frequent files would cost more operations; one minute is a fair trade. */
    @Scheduled(fixedDelayString = "${pulse.audit.flush-ms:60000}")
    @PreDestroy
    public void flush() {
        try {
            int n = writer.flush();
            if (n > 0) {
                meters.counter("audit.events.written").increment(n);
            }
        } catch (RuntimeException e) {
            meters.counter("audit.write.failures").increment();
            log.error("Audit flush failed, retrying next cycle: {}", e.getMessage());
        }
    }
}
