package lk.ousl.pulsehealth.processor.alerts;

import com.azure.messaging.servicebus.ServiceBusSenderClient;
import lk.ousl.pulsehealth.azure.AlertMessages;
import lk.ousl.pulsehealth.model.Alert;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;

/**
 * Publishes the alert to Service Bus topic "alerts". This is step 7, "alert first":
 * it happens before any storage work. alert-service picks it up from there.
 *
 * Why a broker and not a direct HTTP call to alert-service: if alert-service is
 * slow or redeploying, messages wait safely in the topic instead of the processor
 * blocking or losing them.
 */
@Component
@Order(1)
@ConditionalOnProperty(name = "pulse.servicebus.enabled", havingValue = "true", matchIfMissing = true)
public class ServiceBusAlertSink implements AlertSink {

    private final ServiceBusSenderClient sender;

    public ServiceBusAlertSink(@Qualifier("alertsSender") ServiceBusSenderClient sender) {
        this.sender = sender;
    }

    @Override
    public void accept(Alert alert) {
        sender.sendMessage(AlertMessages.toMessage(alert));
    }
}
