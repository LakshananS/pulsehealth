package lk.ousl.pulsehealth.processor;

import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import lk.ousl.pulsehealth.model.Alert;
import lk.ousl.pulsehealth.model.AlertType;
import lk.ousl.pulsehealth.model.Severity;
import lk.ousl.pulsehealth.model.VitalReading;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Tests the alert path with an in-memory store: no Docker, no Redis, runs in milliseconds. */
class ReadingHandlerTest {

    static final Instant NOW = Instant.parse("2026-12-04T08:15:05Z");

    FakeStore store;
    List<Alert> published;
    ReadingHandler handler;

    @BeforeEach
    void setUp() {
        store = new FakeStore();
        published = new ArrayList<>();
        rejected = new ArrayList<>();
        contexts = new ArrayList<>();
        HistoryRecorder history = new HistoryRecorder() {
            @Override
            public void record(VitalReading reading, int news2Total) {
                recorded++;
            }

            @Override
            public void recordAlertContext(VitalReading reading, Alert alert) {
                contexts.add(alert);
            }
        };
        handler = new ReadingHandler(store, published::add, (r, reasons) -> rejected.add(reasons),
                history, new SimpleMeterRegistry(), Clock.fixed(NOW, ZoneOffset.UTC));
    }

    List<List<String>> rejected;
    List<Alert> contexts;
    int recorded;

    static VitalReading reading(long seq, String ts, int hr, int spo2) {
        return new VitalReading("bm-1", "p-1", "h01", seq, ts, hr, spo2, 24, 92, 38.4, "A", false);
    }

    @Test
    void deterioratingPatientRaisesHighClinicalAlert() {
        handler.handle(reading(1, "2026-12-04T08:15:04Z", 118, 89));
        assertEquals(1, published.size());
        assertEquals(AlertType.CLINICAL, published.get(0).type());
        assertEquals(Severity.HIGH, published.get(0).severity());
        assertEquals("10", store.latest("p-1").get("news2"));
        assertEquals(1, recorded);          // warm tier fed
        assertEquals(1, contexts.size());   // triggering reading kept for review
    }

    @Test
    void duplicateDeliveryIsIgnored() {
        handler.handle(reading(1, "2026-12-04T08:15:04Z", 118, 89));
        handler.handle(reading(1, "2026-12-04T08:15:04Z", 118, 89));
        assertEquals(1, published.size());
    }

    @Test
    void sameAlertIsNotRepeatedWithinGateWindow() {
        handler.handle(reading(1, "2026-12-04T08:15:01Z", 118, 89));
        handler.handle(reading(2, "2026-12-04T08:15:04Z", 120, 88));
        assertEquals(1, published.size());
    }

    @Test
    void staleReadingIsStoredButNeverAlerted() {
        handler.handle(reading(1, "2026-12-04T08:10:00Z", 118, 89));
        assertTrue(published.isEmpty());
        assertFalse(store.latest("p-1").isEmpty());
    }

    @Test
    void implausibleValueRaisesDeviceCheckNotClinical() {
        handler.handle(reading(1, "2026-12-04T08:15:04Z", 0, 97));
        assertEquals(1, published.size());
        assertEquals(AlertType.DEVICE_CHECK, published.get(0).type());
    }

    @Test
    void malformedReadingIsDropped() {
        handler.handle(new VitalReading(null, "p-1", "h01", 1L, "bad", 80, 97, 16, 120, 36.8, "A", false));
        assertTrue(published.isEmpty());
        assertTrue(store.latest("p-1").isEmpty());
        assertEquals(1, rejected.size());   // sent to the dead-letter queue
    }

    /** Minimal in-memory HotStateStore; ignores TTLs because the clock is frozen. */
    static class FakeStore implements HotStateStore {
        final Set<String> keys = new HashSet<>();
        final Map<String, Map<String, String>> latest = new HashMap<>();
        final Map<String, Long> seen = new HashMap<>();
        final Map<String, String> devicePatient = new HashMap<>();
        final Set<String> silent = new HashSet<>();

        public boolean firstTime(String key, Duration ttl) { return keys.add(key); }

        public void saveLatest(VitalReading r, int news2Total, String severity) {
            latest.put(r.patientRef(), Map.of("news2", Integer.toString(news2Total), "severity", severity));
        }

        public Map<String, String> latest(String patientRef) { return latest.getOrDefault(patientRef, Map.of()); }

        public void markSeen(String deviceId, String patientRef, String hospitalId, long epochMillis) {
            seen.put(deviceId, epochMillis);
            devicePatient.put(deviceId, patientRef);
        }

        public Set<String> devicesSilentSince(long cutoff) {
            Set<String> out = new HashSet<>();
            seen.forEach((d, t) -> { if (t <= cutoff) out.add(d); });
            return out;
        }

        public String patientOf(String deviceId) { return devicePatient.get(deviceId); }

        public String hospitalOf(String deviceId) { return "h01"; }

        public boolean flagSilent(String deviceId) { return silent.add(deviceId); }

        public void clearSilent(String deviceId) { silent.remove(deviceId); }

        public void recordAlert(Alert alert) { }

        public List<Map<String, String>> recentAlerts(int max) { return List.of(); }
    }
}
