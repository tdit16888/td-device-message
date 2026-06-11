package org.td.message;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.scheduling.annotation.EnableScheduling;

@SpringBootApplication
@EnableScheduling
public class TdDeviceMessageApplication {

    public static void main(String[] args) {
        SpringApplication.run(TdDeviceMessageApplication.class, args);
    }

}
