package lk.ousl.pulsehealth.alerts.audit;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;

import java.util.Map;

/** Used when pulse.audit.enabled=false. */
@Component
@ConditionalOnProperty(name = "pulse.audit.enabled", havingValue = "false")
public class LoggingAuditLog implements AuditLog {

    private static final Logger log = LoggerFactory.getLogger(LoggingAuditLog.class);

    @Override
    public void record(String event, Map<String, String> alert, String actor) {
        log.info("AUDIT event={} alert={} actor={}", event, alert.get("id"), actor);
    }
}
