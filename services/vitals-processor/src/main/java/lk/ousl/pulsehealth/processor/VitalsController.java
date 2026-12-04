package lk.ousl.pulsehealth.processor;

import lk.ousl.pulsehealth.processor.history.VitalsHistoryRepository;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Map;

/**
 * The REST side of the service: read-only clinical views.
 *   /latest  -> hot tier (Redis), milliseconds
 *   /vitals  -> warm tier (Cosmos DB), 1-minute aggregates for the last 30 days
 */
@RestController
@RequestMapping("/api")
public class VitalsController {

    private final HotStateStore store;
    private final VitalsHistoryRepository history;

    public VitalsController(HotStateStore store, VitalsHistoryRepository history) {
        this.store = store;
        this.history = history;
    }

    @GetMapping("/patients/{patientRef}/vitals/latest")
    public ResponseEntity<Map<String, String>> latest(@PathVariable String patientRef) {
        Map<String, String> v = store.latest(patientRef);
        return v.isEmpty() ? ResponseEntity.notFound().build() : ResponseEntity.ok(v);
    }

    /** Example: /api/patients/p-3fa2c1/vitals?from=2026-12-04T08:00:00Z&to=2026-12-04T09:00:00Z */
    @GetMapping("/patients/{patientRef}/vitals")
    public List<Map<String, Object>> history(@PathVariable String patientRef,
                                             @RequestParam(required = false) String from,
                                             @RequestParam(required = false) String to,
                                             @RequestParam(defaultValue = "120") int max) {
        Instant end = to == null ? Instant.now() : Instant.parse(to);
        Instant start = from == null ? end.minus(Duration.ofHours(1)) : Instant.parse(from);
        return history.query(patientRef, start.toString(), end.toString(), Math.min(Math.max(max, 1), 1440));
    }

    @GetMapping("/alerts/recent")
    public List<Map<String, String>> recentAlerts(@RequestParam(defaultValue = "20") int max) {
        return store.recentAlerts(Math.min(Math.max(max, 1), 200));
    }
}
