package com.binancetracker.config.properties;

import org.springframework.boot.context.properties.ConfigurationProperties;

import java.math.BigDecimal;
import java.time.Duration;

@ConfigurationProperties(prefix = "binance")
public record BinanceProperties(
        String baseUrl,
        String symbol,
        Duration pollInterval,
        Duration connectTimeout,
        Duration readTimeout,
        boolean schedulerEnabled,
        BigDecimal trendThreshold
) {
}
