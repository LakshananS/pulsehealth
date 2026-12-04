package lk.ousl.pulsehealth.azure;

import com.azure.messaging.servicebus.ServiceBusMessage;
import lk.ousl.pulsehealth.model.Alert;

import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Alert <-> Service Bus message.
 *
 * Fields go into application properties (typed key/values that Service Bus can
 * also filter on, e.g. a subscription for HIGH only). The body carries the same
 * data as JSON for humans and for tools like Service Bus Explorer.
 */
public final class AlertMessages {

    private AlertMessages() {
    }

    public static Map<String, Object> fields(Alert a) {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("id", a.id());
        m.put("type", a.type().name());
        m.put("severity", a.severity().name());
        m.put("patientRef", a.patientRef());
        m.put("deviceId", a.deviceId());
        m.put("hospitalId", a.hospitalId());
        m.put("news2", a.news2Total());
        m.put("detail", a.detail());
        m.put("readingTs", a.readingTs());
        m.put("detectedAt", a.detectedAt());
        m.put("latencyMs", a.latencyMs());
        return m;
    }

    public static ServiceBusMessage toMessage(Alert a) {
        Map<String, Object> f = fields(a);
        ServiceBusMessage msg = new ServiceBusMessage(Json.object(f));
        msg.setMessageId(a.id());            // enables duplicate detection on the topic
        msg.setContentType("application/json");
        msg.setSubject(a.type() + "/" + a.severity());
        f.forEach((k, v) -> {
            if (v != null) {
                msg.getApplicationProperties().put(k, v);
            }
        });
        return msg;
    }

    /** Back to a flat string map on the receiving side. */
    public static Map<String, String> fromProperties(Map<String, Object> props) {
        Map<String, String> m = new LinkedHashMap<>();
        props.forEach((k, v) -> m.put(k, v == null ? null : v.toString()));
        return m;
    }
}
