package lk.ousl.pulsehealth.processor.config;

import com.azure.messaging.servicebus.ServiceBusMessage;
import com.azure.messaging.servicebus.ServiceBusSenderClient;
import lk.ousl.pulsehealth.azure.AzureClients;
import lk.ousl.pulsehealth.azure.Json;
import lk.ousl.pulsehealth.processor.InvalidReadingSink;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Service Bus clients for the processor:
 *   topic "alerts"            -> alert-service
 *   queue "telemetry-invalid" -> dead letters for humans to inspect
 *
 * Set pulse.servicebus.enabled=false to run without Service Bus (phase 1 mode).
 */
@Configuration
public class ServiceBusConfig {

    private static final Logger log = LoggerFactory.getLogger(ServiceBusConfig.class);

    @Bean(destroyMethod = "close")
    @ConditionalOnProperty(name = "pulse.servicebus.enabled", havingValue = "true", matchIfMissing = true)
    public ServiceBusSenderClient alertsSender(
            @Value("${pulse.servicebus.connection-string:}") String cs,
            @Value("${pulse.servicebus.namespace:}") String ns,
            @Value("${pulse.servicebus.alerts-topic:alerts}") String topic) {
        return AzureClients.topicSender(cs, ns, topic);
    }

    @Bean(destroyMethod = "close")
    @ConditionalOnProperty(name = "pulse.servicebus.enabled", havingValue = "true", matchIfMissing = true)
    public ServiceBusSenderClient invalidSender(
            @Value("${pulse.servicebus.connection-string:}") String cs,
            @Value("${pulse.servicebus.namespace:}") String ns,
            @Value("${pulse.servicebus.invalid-queue:telemetry-invalid}") String queue) {
        return AzureClients.queueSender(cs, ns, queue);
    }

    @Bean
    @ConditionalOnProperty(name = "pulse.servicebus.enabled", havingValue = "true", matchIfMissing = true)
    public InvalidReadingSink serviceBusInvalidReadingSink(@Qualifier("invalidSender") ServiceBusSenderClient sender) {
        return (reading, reasons) -> {
            Map<String, Object> body = new LinkedHashMap<>();
            body.put("reasons", String.join("; ", reasons));
            body.put("deviceId", reading == null ? null : reading.deviceId());
            body.put("seq", reading == null ? null : reading.seq());
            body.put("raw", String.valueOf(reading));
            ServiceBusMessage m = new ServiceBusMessage(Json.object(body));
            m.setContentType("application/json");
            m.getApplicationProperties().put("reasons", String.join("; ", reasons));
            sender.sendMessage(m);
        };
    }

    @Bean
    @ConditionalOnProperty(name = "pulse.servicebus.enabled", havingValue = "false")
    public InvalidReadingSink loggingInvalidReadingSink() {
        return (reading, reasons) -> log.warn("Dead-letter reading device={} reasons={}",
                reading == null ? null : reading.deviceId(), reasons);
    }
}
