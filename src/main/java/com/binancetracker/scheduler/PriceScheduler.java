package com.binancetracker.scheduler;

import com.binancetracker.config.properties.BinanceProperties;
import com.binancetracker.service.PriceService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

@Slf4j
@Component
@RequiredArgsConstructor
@ConditionalOnProperty(name = "binance.scheduler-enabled", havingValue = "true", matchIfMissing = true)
public class PriceScheduler {

    private final PriceService priceService;
    private final BinanceProperties binanceProperties;

    @Scheduled(fixedDelayString = "${binance.poll-interval:PT30S}")
    public void pollPrice() {
        String symbol = binanceProperties.symbol();
        log.debug("Polling Binance avgPrice for {}", symbol);
        priceService.save(symbol);
    }

}
