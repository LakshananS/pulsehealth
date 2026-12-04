package lk.ousl.pulsehealth.processor;

import lk.ousl.pulsehealth.model.VitalReading;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.messaging.Message;

import java.util.function.Consumer;

/**
 * The bridge from Event Hubs into our code.
 *
 * Spring Cloud Stream binds this bean, named "telemetry", to the binding
 * "telemetry-in-0" (see application.yml), which points at event hub "telemetry"
 * and consumer group "processor". The binder pulls events, turns the JSON into
 * a VitalReading, calls us, and checkpoints progress in Blob storage.
 *
 * Note the direction: we PULL from Event Hubs. Event Hubs never calls a REST
 * endpoint itself.
 */
@Configuration
public class TelemetryConsumerConfig {

    @Bean
    public Consumer<Message<VitalReading>> telemetry(ReadingHandler handler) {
        return message -> handler.handle(message.getPayload());
    }
}
