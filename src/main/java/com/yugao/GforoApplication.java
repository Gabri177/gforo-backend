package com.yugao;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.scheduling.annotation.EnableScheduling;

@EnableScheduling
@SpringBootApplication
public class GforoApplication {

    public static void main(String[] args) {
        SpringApplication.run(GforoApplication.class, args);
    }
}
