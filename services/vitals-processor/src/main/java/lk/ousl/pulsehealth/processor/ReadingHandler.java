package lk.ousl.pulsehealth.processor;

import io.micrometer.core.instrument.MeterRegistry;
import lk.ousl.pulsehealth.model.Alert;
import lk.ousl.pulsehealth.model.AlertType;
import lk.ousl.pulsehealth.model.News2Result;
import lk.ousl.pulsehealth.model.News2Scorer;
import lk.ousl.pulsehealth.model.ReadingValidator;
import lk.ousl.pulsehealth.model.Severity;
import lk.ousl.pulsehealth.model.VitalReading;
import org.springframework.stereotype.Component;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.List;

/**
 * The alert path, one reading at a time. The order of steps matters:
 *
 *   1. schema check      -> unusable message: dead-letter queue, stop
 *   2. de-duplicate      -> at-least-once delivery means repeats WILL arrive
 *   3. mark device seen  -> feeds the silence detector
 *   4. plausibility      -> sensor problem: DEVICE_CHECK alert, do not score
 *   5. score NEWS2       -> pure, in-memory, microseconds
 *   6. freshness gate    -> never alert on readings older than 60 s
 *   7. ALERT FIRST       -> Service Bus, before any slow storage work
 *   8. save hot state    -> Redis, the dashboard "now" view
 *   9. warm tier         -> in-memory aggregate; Cosmos DB write happens later, off this thread
 */
@Component
public class ReadingHandler {

    static final Duration DEDUPE_TTL = Duration.ofMinutes(10);
    static final Duration ALERT_GATE_TTL = Duration.ofMinutes(2);
    static final Duration MAX_AGE_FOR_ALERT = Duration.ofSeconds(60);

    private final HotStateStore store;
    private final AlertPublisher alerts;
    private final InvalidReadingSink invalid;
    private final HistoryRecorder history;
    private final MeterRegistry meters;
    private final Clock clock;

    public ReadingHandler(HotStateStore store, AlertPublisher alerts, InvalidReadingSink invalid,
                          HistoryRecorder history, MeterRegistry meters, Clock clock) {
        this.store = store;
        this.alerts = alerts;
        this.invalid = invalid;
        this.history = history;
        this.meters = meters;
        this.clock = clock;
    }

    public void handle(VitalReading r) {
        // 1. schema
        List<String> schema = ReadingValidator.schemaErrors(r);
        if (!schema.isEmpty()) {
            meters.counter("readings.invalid").increment();
            invalid.reject(r, schema);
            return;
        }

        // 2. de-duplicate
        if (!store.firstTime("dedupe:" + r.deviceId() + ":" + r.seq(), DEDUPE_TTL)) {
            meters.counter("readings.duplicate").increment();
            return;
        }

        // 3. seen
        store.markSeen(r.deviceId(), r.patientRef(), r.hospitalId(), clock.millis());
        store.clearSilent(r.deviceId());

        // 4. plausibility
        List<String> implausible = ReadingValidator.plausibilityErrors(r);
        if (!implausible.isEmpty()) {
            meters.counter("readings.implausible").increment();
            raiseOnce(Alert.of(AlertType.DEVICE_CHECK, Severity.MEDIUM, r, 0,
                    "Check sensor: " + String.join("; ", implausible)), null);
            return;
        }

        // 5. score
        News2Result score = News2Scorer.score(r);
        meters.counter("readings.processed").increment();

        // 6 + 7. alert first, only on fresh readings
        boolean fresh = Duration.between(Instant.parse(r.ts()), clock.instant()).compareTo(MAX_AGE_FOR_ALERT) <= 0;
        if (score.severity().raisesAlert()) {
            if (fresh) {
                raiseOnce(Alert.of(AlertType.CLINICAL, score.severity(), r, score.total(),
                        "NEWS2 " + score.total() + " (max single " + score.maxSingle() + ")"), r);
            } else {
                meters.counter("readings.stale").increment();
            }
        }

        // 8. hot state
        store.saveLatest(r, score.total(), score.severity().name());

        // 9. warm tier (memory only here)
        history.record(r, score.total());
    }

    /**
     * Raises an alert unless the same type+severity fired for this patient in the
     * last 2 minutes (alarm fatigue is a real patient-safety problem).
     * Escalation of unacknowledged alerts is alert-service's job.
     */
    private void raiseOnce(Alert a, VitalReading context) {
        String gate = "gate:" + a.patientRef() + ":" + a.type() + ":" + a.severity();
        if (store.firstTime(gate, ALERT_GATE_TTL)) {
            alerts.publish(a);
            if (context != null) {
                history.recordAlertContext(context, a);
            }
        } else {
            meters.counter("alerts.suppressed").increment();
        }
    }
}
