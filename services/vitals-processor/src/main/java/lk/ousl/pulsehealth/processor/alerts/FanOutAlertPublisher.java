package lk.ousl.pulsehealth.processor.alerts;

import lk.ousl.pulsehealth.model.Alert;
import lk.ousl.pulsehealth.processor.AlertPublisher;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

import java.util.List;

/**
 * Sends each alert to every sink, in order: Service Bus first (the safety-critical
 * hand-off to alert-service), then the local Redis log and metrics.
 *
 * A failing sink is logged and the others still run; a Service Bus failure is
 * rethrown afterwards so the event is retried instead of silently dropped.
 */
@Component
public class FanOutAlertPublisher implements AlertPublisher {

    private static final Logger log = LoggerFactory.getLogger(FanOutAlertPublisher.class);

    private final List<AlertSink> sinks; // Spring injects them sorted by @Order

    public FanOutAlertPublisher(List<AlertSink> sinks) {
        this.sinks = sinks;
    }

    @Override
    public void publish(Alert alert) {
        RuntimeException critical = null;
        for (AlertSink sink : sinks) {
            try {
                sink.accept(alert);
            } catch (RuntimeException e) {
                log.error("Alert sink {} failed for alert {}: {}", sink.getClass().getSimpleName(), alert.id(), e.getMessage());
                if (sink instanceof ServiceBusAlertSink) {
                    critical = e;
                }
            }
        }
        if (critical != null) {
            throw critical;
        }
    }
}
