package lk.ousl.pulsehealth.alerts;

import io.micrometer.core.instrument.MeterRegistry;
import io.micrometer.core.instrument.Timer;
import lk.ousl.pulsehealth.alerts.audit.AuditLog;
import lk.ousl.pulsehealth.alerts.store.AlertRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import java.time.Instant;
import java.util.Map;
import java.util.concurrent.TimeUnit;

/**
 * Everything that happens to an alert after the processor raises it:
 *
 *   RECEIVED  -> board (Redis) + durable record (Cosmos) + audit (Blob) + live push
 *   ACKED     -> a nurse took ownership
 *   ESCALATED -> nobody acknowledged within pulse.escalate-after-ms: page the charge nurse
 *
 * Every transition is written to the immutable audit trail: the "who knew what,
 * when" record that HIPAA and clinical governance require.
 */
@Component
public class AlertWorkflow {

    private static final Logger log = LoggerFactory.getLogger(AlertWorkflow.class);

    private final AlertBoard board;
    private final SseHub hub;
    private final AlertRepository repository;
    private final AuditLog audit;
    private final MeterRegistry meters;
    private final long escalateAfterMs;

    public AlertWorkflow(AlertBoard board, SseHub hub, AlertRepository repository, AuditLog audit,
                         MeterRegistry meters, @Value("${pulse.escalate-after-ms:60000}") long escalateAfterMs) {
        this.board = board;
        this.hub = hub;
        this.repository = repository;
        this.audit = audit;
        this.meters = meters;
        this.escalateAfterMs = escalateAfterMs;
    }

    public void onAlert(Map<String, String> alert) {
        String id = alert.get("id");
        if (id == null || !board.firstDelivery(id)) {
            meters.counter("alerts.duplicate.deliveries").increment();
            return;
        }
        alert.putIfAbsent("hospitalId", "unknown");
        Map<String, String> row = board.add(alert);
        hub.publish("RECEIVED", row);

        long e2e = endToEndMs(alert.get("readingTs"));
        if (e2e >= 0) {
            Timer.builder("alert.e2e.latency")
                    .description("Device reading time to alert on the dashboard")
                    .publishPercentiles(0.95, 0.99)
                    .register(meters)
                    .record(e2e, TimeUnit.MILLISECONDS);
        }
        // Parsed by docs/kql/alert-latency.kql in Application Insights
        log.info("ALERT_DELIVERED id={} severity={} hospital={} latencyMs={}",
                id, row.get("severity"), row.get("hospitalId"), e2e);

        repository.save(row);
        audit.record("ALERT_RECEIVED", row, "system");
    }

    public Map<String, String> acknowledge(String id, String by) {
        Map<String, String> row = board.acknowledge(id, by);
        if (row.isEmpty()) {
            return row;
        }
        hub.publish("ACKED", row);
        repository.save(row);
        audit.record("ALERT_ACKED", row, by);
        meters.counter("alerts.acknowledged").increment();
        return row;
    }

    @Scheduled(fixedDelayString = "${pulse.escalation-sweep-ms:10000}")
    public void escalate() {
        for (String id : board.dueForEscalation(System.currentTimeMillis() - escalateAfterMs)) {
            Map<String, String> row = board.markEscalated(id);
            hub.publish("ESCALATED", row);
            repository.save(row);
            audit.record("ALERT_ESCALATED", row, "system");
            meters.counter("alerts.escalated").increment();
            // Production: page the charge nurse (SMS / Teams) with a key from Key Vault.
            log.warn("ESCALATION id={} severity={} patient={} hospital={} unacknowledged>{}s",
                    id, row.get("severity"), row.get("patientRef"), row.get("hospitalId"), escalateAfterMs / 1000);
        }
    }

    static long endToEndMs(String readingTs) {
        try {
            return Instant.now().toEpochMilli() - Instant.parse(readingTs).toEpochMilli();
        } catch (RuntimeException e) {
            return -1;
        }
    }
}
