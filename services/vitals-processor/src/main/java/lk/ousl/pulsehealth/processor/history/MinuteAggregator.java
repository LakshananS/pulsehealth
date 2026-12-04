package lk.ousl.pulsehealth.processor.history;

import io.micrometer.core.instrument.MeterRegistry;
import lk.ousl.pulsehealth.model.Alert;
import lk.ousl.pulsehealth.model.VitalReading;
import lk.ousl.pulsehealth.processor.HistoryRecorder;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import java.time.Clock;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentLinkedQueue;

/**
 * Turns 20 readings per patient per minute into ONE document: min/avg/max per vital.
 *
 * The cost insight from the design doc: writing every 3-second reading to Cosmos DB
 * would need about 20x more request units. Full fidelity is not lost: every raw
 * reading is archived to Blob by audit-archiver.
 *
 * record() only touches memory (microseconds), so it is safe on the alert path.
 * flush() runs on a scheduler thread and does the database I/O.
 */
@Component
public class MinuteAggregator implements HistoryRecorder {

    private static final Logger log = LoggerFactory.getLogger(MinuteAggregator.class);

    private final Map<String, Agg> open = new ConcurrentHashMap<>();
    private final ConcurrentLinkedQueue<Map<String, Object>> alertContexts = new ConcurrentLinkedQueue<>();
    private final VitalsHistoryRepository repository;
    private final MeterRegistry meters;
    private final Clock clock;

    public MinuteAggregator(VitalsHistoryRepository repository, MeterRegistry meters, Clock clock) {
        this.repository = repository;
        this.meters = meters;
        this.clock = clock;
    }

    @Override
    public void record(VitalReading r, int news2Total) {
        Instant minute = Instant.parse(r.ts()).truncatedTo(ChronoUnit.MINUTES);
        open.computeIfAbsent(r.patientRef() + "|" + minute, k -> new Agg(r.patientRef(), r.hospitalId(), minute))
                .add(r, news2Total);
    }

    @Override
    public void recordAlertContext(VitalReading r, Alert alert) {
        Map<String, Object> d = new LinkedHashMap<>();
        d.put("id", "ctx-" + alert.id());
        d.put("type", "alertContext");
        d.put("patientRef", r.patientRef());
        d.put("hospitalId", r.hospitalId());
        d.put("minute", Instant.parse(r.ts()).truncatedTo(ChronoUnit.MINUTES).toString());
        d.put("alertId", alert.id());
        d.put("severity", alert.severity().name());
        d.put("ts", r.ts());
        d.put("deviceId", r.deviceId());
        d.put("hr", r.hr());
        d.put("spo2", r.spo2());
        d.put("rr", r.rr());
        d.put("sysBp", r.sysBp());
        d.put("tempC", r.tempC());
        d.put("avpu", r.avpu());
        d.put("news2", alert.news2Total());
        alertContexts.add(d);
    }

    /** Every 20 s: write every minute that has fully ended, plus pending alert contexts. */
    @Scheduled(fixedDelayString = "${pulse.history.flush-ms:20000}")
    public void flush() {
        Instant currentMinute = clock.instant().truncatedTo(ChronoUnit.MINUTES);
        List<Map<String, Object>> docs = new ArrayList<>();
        Iterator<Map.Entry<String, Agg>> it = open.entrySet().iterator();
        while (it.hasNext()) {
            Map.Entry<String, Agg> e = it.next();
            if (e.getValue().minute.isBefore(currentMinute)) {
                docs.add(e.getValue().toDocument());
                it.remove();
            }
        }
        Map<String, Object> ctx;
        while ((ctx = alertContexts.poll()) != null) {
            docs.add(ctx);
        }
        if (docs.isEmpty()) {
            return;
        }
        try {
            repository.upsertAll(docs);
            meters.counter("history.documents.written").increment(docs.size());
        } catch (RuntimeException ex) {
            // History is not on the safety path: log, count, and move on.
            meters.counter("history.write.failures").increment();
            log.error("Writing {} history documents failed: {}", docs.size(), ex.getMessage());
        }
    }

    /** Running min / sum / max for one patient-minute. */
    static final class Agg {
        final String patientRef;
        final String hospitalId;
        final Instant minute;
        int count;
        int news2Max;
        final Stat hr = new Stat();
        final Stat spo2 = new Stat();
        final Stat rr = new Stat();
        final Stat sysBp = new Stat();
        final Stat tempC = new Stat();

        Agg(String patientRef, String hospitalId, Instant minute) {
            this.patientRef = patientRef;
            this.hospitalId = hospitalId;
            this.minute = minute;
        }

        synchronized void add(VitalReading r, int news2) {
            count++;
            news2Max = Math.max(news2Max, news2);
            hr.add(r.hr());
            spo2.add(r.spo2());
            rr.add(r.rr());
            sysBp.add(r.sysBp());
            tempC.add(r.tempC());
        }

        synchronized Map<String, Object> toDocument() {
            Map<String, Object> d = new LinkedHashMap<>();
            d.put("id", patientRef + "-" + minute.getEpochSecond());
            d.put("type", "agg1m");
            d.put("patientRef", patientRef);
            d.put("hospitalId", hospitalId);
            d.put("minute", minute.toString());
            d.put("count", count);
            d.put("news2Max", news2Max);
            hr.into(d, "hr");
            spo2.into(d, "spo2");
            rr.into(d, "rr");
            sysBp.into(d, "sysBp");
            tempC.into(d, "tempC");
            return d;
        }
    }

    static final class Stat {
        double min = Double.MAX_VALUE;
        double max = -Double.MAX_VALUE;
        double sum;
        int n;

        void add(Number v) {
            if (v == null) {
                return;
            }
            double x = v.doubleValue();
            min = Math.min(min, x);
            max = Math.max(max, x);
            sum += x;
            n++;
        }

        void into(Map<String, Object> d, String name) {
            if (n == 0) {
                return;
            }
            d.put(name + "Min", min);
            d.put(name + "Avg", Math.round(sum / n * 10) / 10.0);
            d.put(name + "Max", max);
        }
    }
}
