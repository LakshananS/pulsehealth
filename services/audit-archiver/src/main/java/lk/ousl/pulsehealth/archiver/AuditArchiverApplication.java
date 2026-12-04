package lk.ousl.pulsehealth.archiver;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.scheduling.annotation.EnableScheduling;

@SpringBootApplication
@EnableScheduling
public class AuditArchiverApplication {

    public static void main(String[] args) {
        SpringApplication.run(AuditArchiverApplication.class, args);
    }
}
