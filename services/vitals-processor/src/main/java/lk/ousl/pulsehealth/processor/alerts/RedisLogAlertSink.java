package lk.ousl.pulsehealth.processor.alerts;

import io.micrometer.core.instrument.MeterRegistry;
import io.micrometer.core.instrument.Timer;
import lk.ousl.pulsehealth.model.Alert;
import lk.ousl.pulsehealth.processor.HotStateStore;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;

import java.util.concurrent.TimeUnit;

/**
 * Keeps alerts in Redis (for GET /api/alerts/recent), writes one structured log
 * line, and records detection latency.
 *
 * The log line format matters: in Azure, Application Insights collects it into
 * the `traces` table, and the SLO query parses `latencyMs=` from it
 * (see docs/kql/alert-latency.kql). Only the pseudonymous patientRef, never PHI.
 */
@Component
@Order(2)
public class RedisLogAlertSink implements AlertSink {

    private static final Logger log = LoggerFactory.getLogger(RedisLogAlertSink.class);

    private final HotStateStore store;
    private final MeterRegistry meters;

    public RedisLogAlertSink(HotStateStore store, MeterRegistry meters) {
        this.store = store;
        this.meters = meters;
    }

    @Override
    public void accept(Alert a) {
        store.recordAlert(a);
        meters.counter("alerts.raised", "type", a.type().name(), "severity", a.severity().name()).increment();
        if (a.latencyMs() >= 0) {
            Timer.builder("alert.detect.latency")
                    .description("Device reading time to alert raised")
                    .publishPercentiles(0.95, 0.99)
                    .register(meters)
                    .record(a.latencyMs(), TimeUnit.MILLISECONDS);
        }
        log.warn("ALERT type={} severity={} patient={} device={} hospital={} news2={} latencyMs={} detail=\"{}\"",
                a.type(), a.severity(), a.patientRef(), a.deviceId(), a.hospitalId(), a.news2Total(),
                a.latencyMs(), a.detail());
    }
}
