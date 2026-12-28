package com.binancetracker.service.impl;

import com.binancetracker.client.BinanceClient;
import com.binancetracker.config.properties.BinanceProperties;
import com.binancetracker.model.Price;
import com.binancetracker.repository.PriceRepository;
import com.binancetracker.service.PriceService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Instant;

@Slf4j
@Service
@RequiredArgsConstructor
public class PriceServiceImpl implements PriceService {

    private static final int PRICE_SCALE = 5;

    private final BinanceClient binanceClient;
    private final PriceRepository priceRepository;
    private final BinanceProperties binanceProperties;

    @Transactional
    public void save(String symbol){
        binanceClient.fetchAvgPrice(symbol).ifPresent(response -> {
            if (response.price() == null
                    || response.price().compareTo(BigDecimal.ZERO) <= 0
                    || response.closeTime() == null) {
                log.warn("Ignoring invalid Binance response for {}: price={}, closeTime={}",
                        symbol, response.price(), response.closeTime());
                return;
            }

            if (priceRepository.existsBySymbolAndCloseTime(symbol, response.closeTime())) {
                log.debug("Skipping duplicate record for {} with closeTime={}", symbol, response.closeTime());
                return;
            }

            Price price = new Price(
                    null,
                    symbol,
                    response.price().setScale(PRICE_SCALE, RoundingMode.HALF_UP),
                    response.closeTime(),
                    Instant.now()
            );

            try {
                priceRepository.save(price);
                log.info("Saved price for {}: {} (closeTime={})", symbol, price.getPrice(), price.getCloseTime());
            } catch (DataIntegrityViolationException ex) {
                log.debug("Duplicate prevented by DB constraint for {} closeTime={}", symbol, response.closeTime());
            }
        });
    }

}
