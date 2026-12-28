package com.binancetracker.service.impl;

import com.binancetracker.client.BinanceClient;
import com.binancetracker.config.properties.BinanceProperties;
import com.binancetracker.dto.AveragePriceResponse;
import com.binancetracker.dto.PriceResponse;
import com.binancetracker.exception.InvalidRequestException;
import com.binancetracker.exception.ResourceNotFoundException;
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

    public void save(String symbol){
        binanceClient.fetchAvgPrice(symbol).ifPresent(binanceAvgPriceResponse -> {
            if (binanceAvgPriceResponse.price() == null
                    || binanceAvgPriceResponse.price().compareTo(BigDecimal.ZERO) <= 0
                    || binanceAvgPriceResponse.closeTime() == null) {
                log.warn("Ignoring invalid Binance response for {}: price={}, closeTime={}",
                        symbol, binanceAvgPriceResponse.price(), binanceAvgPriceResponse.closeTime());
                return;
            }

            if (priceRepository.existsBySymbolAndCloseTime(symbol, binanceAvgPriceResponse.closeTime())) {
                log.debug("Skipping duplicate record for {} with closeTime={}", symbol, binanceAvgPriceResponse.closeTime());
                return;
            }

            Price price = new Price(
                    null,
                    symbol,
                    binanceAvgPriceResponse.price().setScale(PRICE_SCALE, RoundingMode.HALF_UP),
                    binanceAvgPriceResponse.closeTime(),
                    Instant.now()
            );

            try {
                priceRepository.save(price);
                log.info("Saved price for {}: {} (closeTime={})", symbol, price.getPrice(), price.getCloseTime());
            } catch (DataIntegrityViolationException ex) {
                log.debug("Duplicate prevented by DB constraint for {} closeTime={}", symbol, binanceAvgPriceResponse.closeTime());
            }
        });
    }

    @Transactional(readOnly = true)
    public PriceResponse getLatestPrice(String symbol){
        Price price = priceRepository.findFirstBySymbolOrderByFetchedAtDesc(symbol)
                .orElseThrow(() -> new ResourceNotFoundException("No price records found for symbol: " + symbol));
        return new PriceResponse(price.getSymbol(), price.getPrice(), price.getFetchedAt());
    }

    @Transactional(readOnly = true)
    public AveragePriceResponse getAveragePrice(String symbol, Instant from, Instant to){
        validateRange(from, to);
        BigDecimal average = priceRepository.findAveragePrice(symbol, from, to)
                .orElseThrow(() -> new ResourceNotFoundException(
                        "No price records found for " + symbol + " between " + from + " and " + to));
        return new AveragePriceResponse(average.setScale(PRICE_SCALE, RoundingMode.HALF_UP));
    }

    private void validateRange(Instant from, Instant to) {
        if (from.isAfter(to)) {
            throw new InvalidRequestException("'from' must not be after 'to'");
        }
    }
}
