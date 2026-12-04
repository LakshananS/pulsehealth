package lk.ousl.pulsehealth.alerts;

import com.azure.messaging.servicebus.ServiceBusProcessorClient;
import lk.ousl.pulsehealth.azure.AlertMessages;
import lk.ousl.pulsehealth.azure.AzureClients;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Component;

import jakarta.annotation.PreDestroy;

/**
 * Pulls alerts from Service Bus topic "alerts", subscription "dashboard".
 *
 * Delivery semantics: the message is completed only after onAlert() returns.
 * If we crash or throw first, Service Bus redelivers it; after max-delivery-count
 * attempts (set in OpenTofu) it moves to the subscription's dead-letter queue,
 * where an Azure Monitor alert fires. Nothing disappears silently.
 */
@Component
@ConditionalOnProperty(name = "pulse.servicebus.enabled", havingValue = "true", matchIfMissing = true)
public class AlertIngestor {

    private static final Logger log = LoggerFactory.getLogger(AlertIngestor.class);
    private final ServiceBusProcessorClient processor;

    public AlertIngestor(AlertWorkflow workflow,
                         @Value("${pulse.servicebus.connection-string:}") String cs,
                         @Value("${pulse.servicebus.namespace:}") String ns,
                         @Value("${pulse.servicebus.alerts-topic:alerts}") String topic,
                         @Value("${pulse.servicebus.subscription:dashboard}") String subscription) {
        this.processor = AzureClients.subscriptionProcessor(cs, ns, topic, subscription,
                ctx -> workflow.onAlert(AlertMessages.fromProperties(ctx.getMessage().getApplicationProperties())),
                err -> log.error("Service Bus error ({}): {}", err.getErrorSource(), err.getException().getMessage()));
    }

    @EventListener(ApplicationReadyEvent.class)
    public void start() {
        processor.start();
        log.info("Listening for alerts on Service Bus");
    }

    @PreDestroy
    public void stop() {
        processor.close();
    }
}
