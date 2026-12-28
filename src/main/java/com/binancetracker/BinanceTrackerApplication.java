package com.binancetracker;

import com.binancetracker.config.properties.BinanceProperties;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.boot.context.properties.EnableConfigurationProperties;

@SpringBootApplication
@EnableConfigurationProperties(BinanceProperties.class)
public class BinanceTrackerApplication {
    public static  void main(String[] args) {
        SpringApplication.run(BinanceTrackerApplication.class, args);
    }
}
