package com.stockanalysis;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.scheduling.annotation.EnableScheduling;

@SpringBootApplication
@EnableScheduling
public class StockIngestionServiceApplication {
    public static void main(String[] args) {
        SpringApplication.run(StockIngestionServiceApplication.class, args);
    }
}
