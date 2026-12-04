package lk.ousl.pulsehealth.processor;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.scheduling.annotation.EnableScheduling;

@SpringBootApplication
@EnableScheduling // for the silence detector sweep
public class VitalsProcessorApplication {

    public static void main(String[] args) {
        SpringApplication.run(VitalsProcessorApplication.class, args);
    }
}
