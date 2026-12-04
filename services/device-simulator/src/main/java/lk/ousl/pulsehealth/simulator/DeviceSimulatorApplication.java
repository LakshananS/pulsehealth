package lk.ousl.pulsehealth.simulator;

import com.azure.identity.DefaultAzureCredentialBuilder;
import com.azure.messaging.eventhubs.EventData;
import com.azure.messaging.eventhubs.EventHubClientBuilder;
import com.azure.messaging.eventhubs.EventHubProducerClient;
import com.azure.messaging.eventhubs.models.SendOptions;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.CommandLineRunner;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;

import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Random;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;

/**
 * Pretends to be N monitors sending one reading every 3 s (default 50 devices).
 *
 * To make the demo interesting it also:
 *  - every sim.anomaly-every-s seconds, makes one random patient deteriorate for 30 s
 *    (should raise a HIGH clinical alert in under a second),
 *  - every sim.dropout-every-s seconds, silences one device for 30 s
 *    (should raise SIGNAL_LOST after about 15 s).
 *
 * Every reading uses patientRef as the partition key, so one patient's readings
 * always land on the same partition, in order.
 */
@SpringBootApplication
public class DeviceSimulatorApplication implements CommandLineRunner {

    private static final Logger log = LoggerFactory.getLogger(DeviceSimulatorApplication.class);

    @Value("${sim.devices:50}") int devices;
    @Value("${sim.interval-ms:3000}") long intervalMs;
    @Value("${sim.anomaly-every-s:30}") long anomalyEverySec;
    @Value("${sim.dropout-every-s:120}") long dropoutEverySec;
    @Value("${sim.event-hub:telemetry}") String eventHub;
    @Value("${sim.connection-string:}") String connectionString;
    @Value("${sim.namespace:}") String namespace;

    private final Random random = new Random();

    public static void main(String[] args) {
        SpringApplication.run(DeviceSimulatorApplication.class, args);
    }

    @Override
    public void run(String... args) throws Exception {
        EventHubProducerClient producer = buildProducer();
        List<Device> fleet = new ArrayList<>();
        for (int i = 0; i < devices; i++) {
            fleet.add(new Device(i, random));
        }
        log.info("Simulating {} devices every {} ms into event hub '{}'", devices, intervalMs, eventHub);

        ScheduledExecutorService exec = Executors.newScheduledThreadPool(2);
        exec.scheduleAtFixedRate(() -> tick(producer, fleet), 0, intervalMs, TimeUnit.MILLISECONDS);
        exec.scheduleAtFixedRate(() -> {
            Device d = fleet.get(random.nextInt(fleet.size()));
            d.deteriorateUntil = System.currentTimeMillis() + 30_000;
            log.info(">>> Injecting deterioration: patient={} device={}", d.patientRef, d.deviceId);
        }, anomalyEverySec, anomalyEverySec, TimeUnit.SECONDS);
        exec.scheduleAtFixedRate(() -> {
            Device d = fleet.get(random.nextInt(fleet.size()));
            d.silentUntil = System.currentTimeMillis() + 30_000;
            log.info(">>> Silencing device for 30 s: device={}", d.deviceId);
        }, dropoutEverySec, dropoutEverySec, TimeUnit.SECONDS);

        new CountDownLatch(1).await(); // run until Ctrl+C
    }

    private EventHubProducerClient buildProducer() {
        EventHubClientBuilder b = new EventHubClientBuilder();
        if (!connectionString.isBlank()) {
            b.connectionString(connectionString, eventHub);           // local emulator
        } else {
            b.credential(namespace, eventHub,                          // Azure: Entra ID, no keys
                    new DefaultAzureCredentialBuilder().build());
        }
        return b.buildProducerClient();
    }

    private void tick(EventHubProducerClient producer, List<Device> fleet) {
        long now = System.currentTimeMillis();
        int sent = 0;
        for (Device d : fleet) {
            if (now < d.silentUntil) {
                continue;
            }
            try {
                producer.send(List.of(new EventData(d.nextReadingJson(now))),
                        new SendOptions().setPartitionKey(d.patientRef));
                sent++;
            } catch (RuntimeException e) {
                log.warn("Send failed for {}: {}", d.deviceId, e.getMessage());
            }
        }
        log.debug("Sent {} readings", sent);
    }

    /** One simulated monitor with a personal baseline and small random noise. */
    static final class Device {
        final String deviceId;
        final String patientRef;
        final String hospitalId;
        final Random rnd;
        final int baseHr;
        final int baseSpo2;
        final int baseRr;
        final int baseSbp;
        final double baseTemp;
        long seq;
        volatile long deteriorateUntil;
        volatile long silentUntil;

        Device(int i, Random rnd) {
            this.rnd = rnd;
            int hospital = (i % 12) + 1;
            this.hospitalId = String.format("h%02d", hospital);
            this.deviceId = String.format("bm-%02d-%03d", hospital, i);
            this.patientRef = "p-" + Integer.toHexString(("patient-" + i).hashCode() & 0xffffff);
            this.baseHr = 65 + rnd.nextInt(20);
            this.baseSpo2 = 96 + rnd.nextInt(3);
            this.baseRr = 13 + rnd.nextInt(5);
            this.baseSbp = 115 + rnd.nextInt(20);
            this.baseTemp = 36.5 + rnd.nextInt(6) / 10.0;
        }

        String nextReadingJson(long now) {
            boolean bad = now < deteriorateUntil;
            int hr = bad ? 122 + rnd.nextInt(10) : baseHr + rnd.nextInt(5) - 2;
            int spo2 = bad ? 87 + rnd.nextInt(3) : Math.min(100, baseSpo2 + rnd.nextInt(3) - 1);
            int rr = bad ? 25 + rnd.nextInt(3) : baseRr + rnd.nextInt(3) - 1;
            int sbp = bad ? 88 + rnd.nextInt(5) : baseSbp + rnd.nextInt(7) - 3;
            double temp = bad ? 38.6 : baseTemp + (rnd.nextInt(3) - 1) / 10.0;
            seq++;
            return String.format(Locale.ROOT,
                    "{\"deviceId\":\"%s\",\"patientRef\":\"%s\",\"hospitalId\":\"%s\",\"seq\":%d,"
                            + "\"ts\":\"%s\",\"hr\":%d,\"spo2\":%d,\"rr\":%d,\"sysBp\":%d,\"tempC\":%.1f,"
                            + "\"avpu\":\"A\",\"onOxygen\":false}",
                    deviceId, patientRef, hospitalId, seq, Instant.ofEpochMilli(now), hr, spo2, rr, sbp, temp);
        }
    }
}
