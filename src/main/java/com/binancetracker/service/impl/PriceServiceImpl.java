package com.binancetracker.service.impl;

import com.binancetracker.client.BinanceClient;
import com.binancetracker.config.properties.BinanceProperties;
import com.binancetracker.dto.AveragePriceResponse;
import com.binancetracker.dto.PriceResponse;
import com.binancetracker.dto.PriceResponsePaged;
import com.binancetracker.dto.TrendResponse;
import com.binancetracker.exception.InvalidRequestException;
import com.binancetracker.exception.ResourceNotFoundException;
import com.binancetracker.model.Price;
import com.binancetracker.model.Trend;
import com.binancetracker.repository.PriceRepository;
import com.binancetracker.service.PriceService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;

@Slf4j
@Service
@RequiredArgsConstructor
public class PriceServiceImpl implements PriceService {

    private static final int PRICE_SCALE = 5;

    private final BinanceClient binanceClient;
    private final PriceRepository priceRepository;
    private final BinanceProperties binanceProperties;

    @Override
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

    @Override
    @Transactional(readOnly = true)
    public PriceResponse getLatestPrice(String symbol){
        Price price = priceRepository.findFirstBySymbolOrderByFetchedAtDesc(symbol)
                .orElseThrow(() -> new ResourceNotFoundException("No price records found for symbol: " + symbol));
        return toPriceResponse(price);
    }

    @Override
    @Transactional(readOnly = true)
    public AveragePriceResponse getAveragePrice(String symbol, Instant from, Instant to){
        validateRange(from, to);
        BigDecimal average = priceRepository.findAveragePrice(symbol, from, to)
                .orElseThrow(() -> new ResourceNotFoundException(
                        "No price records found for " + symbol + " between " + from + " and " + to));
        return new AveragePriceResponse(average.setScale(PRICE_SCALE, RoundingMode.HALF_UP));
    }

    @Override
    @Transactional(readOnly = true)
    public PriceResponsePaged getAll(String symbol, Instant from, Instant to, int page, int size){
        validateRange(from, to);
        if (page < 0 || size < 1 || size > 100) {
            throw new InvalidRequestException("Pagination parameters invalid: page must be >= 0 and size between 1 and 100");
        }
        Page<Price> result = priceRepository.findBySymbolAndFetchedAtBetweenOrderByFetchedAtDesc(
                symbol, from, to, PageRequest.of(page, size));

        List<PriceResponse> items = result.getContent().stream()
                .map(this::toPriceResponse)
                .toList();

        return new PriceResponsePaged(
                items,
                result.getNumber(),
                result.getSize(),
                result.getTotalElements(),
                result.hasNext()
        );
    }

    @Override
    @Transactional(readOnly = true)
    public TrendResponse getTrend(String symbol, Instant from, Instant to){
        validateRange(from, to);
        Price first = priceRepository.findFirstBySymbolAndFetchedAtBetweenOrderByFetchedAtAsc(symbol, from, to)
                .orElseThrow(() -> new ResourceNotFoundException(
                        "No price records found for " + symbol + " between " + from + " and " + to));
        Price last = priceRepository.findFirstBySymbolAndFetchedAtBetweenOrderByFetchedAtDesc(symbol, from, to)
                .orElse(first);

        Trend trend = calculateTrend(first.getPrice(), last.getPrice(), binanceProperties.trendThreshold());

        return new TrendResponse(
                symbol,
                from.atZone(ZoneOffset.UTC).toLocalDate(),
                to.atZone(ZoneOffset.UTC).toLocalDate(),
                trend.name()
        );
    }



    private void validateRange(Instant from, Instant to) {
        if (from.isAfter(to)) {
            throw new InvalidRequestException("'from' must not be after 'to'");
        }
    }

    private PriceResponse toPriceResponse(Price price) {
        return new PriceResponse(price.getSymbol(), price.getPrice(), price.getFetchedAt());
    }

    private Trend calculateTrend(BigDecimal startPrice, BigDecimal endPrice, BigDecimal threshold) {
        if (startPrice.compareTo(BigDecimal.ZERO) == 0) {
            return Trend.FLAT;
        }
        BigDecimal changeRatio = endPrice.subtract(startPrice)
                .divide(startPrice, 8, RoundingMode.HALF_UP);

        if (changeRatio.compareTo(threshold) > 0) {
            return Trend.UPWARD;
        } else if (changeRatio.compareTo(threshold.negate()) < 0) {
            return Trend.DOWNWARD;
        }
        return Trend.FLAT;
    }

}
